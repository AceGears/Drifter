package com.acegears.drifter.media.export

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Environment
import androidx.core.content.ContextCompat
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioRenderer
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.WavInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

data class RecorderSettings(
    val sampleRate: Int = 44_100,
    val stereo: Boolean = false,
    /** Save as M4A (AAC) instead of WAV. The recording itself is always made as WAV first. */
    val asM4a: Boolean = false,
    val bitrateKbps: Int = 128,
    val noiseSuppression: Boolean = false,
)

enum class RecorderStatus { IDLE, RECORDING, PAUSED, SAVING }

/** A finished recording. [uri] is where it was saved; [inLibrary] says whether the music library lists it. */
data class SavedRecording(val uri: String, val name: String, val location: String, val durationMs: Long, val inLibrary: Boolean)

data class RecorderState(
    val status: RecorderStatus = RecorderStatus.IDLE,
    val elapsedMs: Long = 0,
    /** Loudness of the newest moment, 0 to 1. */
    val level: Float = 0f,
    /** Recent loudness values, oldest first, for the moving outline. */
    val history: List<Float> = emptyList(),
    /** True when stereo was asked for but the microphone only gave mono. */
    val fellBackToMono: Boolean = false,
    val error: String? = null,
    val saved: SavedRecording? = null,
)

/**
 * Records from the microphone into a WAV file in the app's private storage, written as it
 * goes so that a crash or a dead battery loses at most the last fraction of a second. When
 * stopped, the recording is saved to Music/Drifter (as WAV, or encoded to M4A) and the
 * private copy removed. Leftovers from an interrupted recording are finished and saved the
 * next time the app starts.
 */
@Singleton
class VoiceRecorder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val output: MediaOutput,
    private val encoder: AudioEditExporter,
) {
    private val directory = File(context.filesDir, "recordings")
    private var worker: Thread? = null
    private var file: File? = null
    private var settings = RecorderSettings()
    private var channels = 1

    @Volatile private var stopRequested = false
    @Volatile private var paused = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    private val _recovered = MutableStateFlow(0)

    /** How many interrupted recordings were finished and saved when the app started. */
    val recovered: StateFlow<Int> = _recovered.asStateFlow()

    /** Call once when the app starts. */
    fun recoverAfterRestart() {
        scope.launch { _recovered.value = recoverInterrupted() }
    }

    val noiseSuppressionAvailable: Boolean get() = NoiseSuppressor.isAvailable()

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Starts recording. Needs the microphone permission, and must be called while Drifter is on screen. */
    fun start(settings: RecorderSettings) {
        if (_state.value.status != RecorderStatus.IDLE) return
        if (!hasPermission()) {
            _state.value = RecorderState(error = "Drifter needs the microphone permission to record.")
            return
        }
        this.settings = settings
        stopRequested = false
        paused = false
        _state.value = RecorderState(status = RecorderStatus.RECORDING)
        // The service keeps the microphone available when Drifter is not on screen.
        ContextCompat.startForegroundService(context, Intent(context, RecorderService::class.java))
        worker = thread(name = "drifter-recorder") { record(settings) }
    }

    fun pause() {
        if (_state.value.status == RecorderStatus.RECORDING) {
            paused = true
            _state.update { it.copy(status = RecorderStatus.PAUSED, level = 0f) }
        }
    }

    fun resume() {
        // After a failure the recording thread is gone: what exists can be saved or discarded, not continued.
        if (worker?.isAlive != true) return
        if (_state.value.status == RecorderStatus.PAUSED) {
            paused = false
            _state.update { it.copy(status = RecorderStatus.RECORDING) }
        }
    }

    /** Stops and saves. The result is also put in [state]. */
    suspend fun stop(): SavedRecording? {
        val status = _state.value.status
        if (status != RecorderStatus.RECORDING && status != RecorderStatus.PAUSED) return null
        _state.update { it.copy(status = RecorderStatus.SAVING, level = 0f) }
        val recorded = withContext(Dispatchers.IO) {
            stopRequested = true
            worker?.join()
            worker = null
            file
        }
        file = null
        val saved = if (recorded == null) null else save(recorded, settings, defaultName())
        _state.update { old ->
            RecorderState(
                saved = saved,
                error = if (saved == null) old.error ?: "The recording could not be saved." else null,
                fellBackToMono = old.fellBackToMono,
            )
        }
        return saved
    }

    /** Stops and throws the recording away. */
    suspend fun discard() {
        val status = _state.value.status
        if (status != RecorderStatus.RECORDING && status != RecorderStatus.PAUSED) return
        withContext(Dispatchers.IO) {
            stopRequested = true
            worker?.join()
            worker = null
            file?.delete()
        }
        file = null
        _state.value = RecorderState()
    }

    fun clearResult() {
        if (_state.value.status == RecorderStatus.IDLE) _state.value = RecorderState()
    }

    /** Finishes recordings that were cut short (the app was killed, the phone died) and saves them. */
    private suspend fun recoverInterrupted(): Int = withContext(Dispatchers.IO) {
        if (_state.value.status != RecorderStatus.IDLE) return@withContext 0
        var recovered = 0
        for (leftover in directory.listFiles().orEmpty()) {
            if (leftover == file) continue
            if (leftover.length() <= Wav.HEADER_BYTES) {
                leftover.delete()
                continue
            }
            val name = "Recovered recording " + stamp(leftover.lastModified())
            if (save(leftover, RecorderSettings(), name) != null) recovered++
        }
        recovered
    }

    @SuppressLint("MissingPermission") // Checked in start(); this runs only after that.
    private fun record(settings: RecorderSettings) {
        var record: AudioRecord? = null
        var suppressor: NoiseSuppressor? = null
        var target: RandomAccessFile? = null
        try {
            var stereo = settings.stereo
            var minBuffer = AudioRecord.getMinBufferSize(settings.sampleRate, mask(stereo), AudioFormat.ENCODING_PCM_16BIT)
            if (minBuffer <= 0 && stereo) {
                stereo = false
                minBuffer = AudioRecord.getMinBufferSize(settings.sampleRate, mask(false), AudioFormat.ENCODING_PCM_16BIT)
                _state.update { it.copy(fellBackToMono = true) }
            }
            if (minBuffer <= 0) throw IllegalStateException("unsupported format")
            channels = if (stereo) 2 else 1
            record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                settings.sampleRate,
                mask(stereo),
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, settings.sampleRate / 5 * channels * 2),
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("microphone unavailable")
            if (settings.noiseSuppression && NoiseSuppressor.isAvailable()) {
                suppressor = NoiseSuppressor.create(record.audioSessionId)?.also { it.enabled = true }
            }
            directory.mkdirs()
            val recording = File(directory, "recording-${System.currentTimeMillis()}.wav")
            file = recording
            target = RandomAccessFile(recording, "rw")
            // A header that already says what the sound is, so a file cut short can be repaired from its length.
            target.write(Wav.header(settings.sampleRate, channels, 0))
            val block = ShortArray(settings.sampleRate / 20 * channels)
            val bytes = ByteArray(block.size * 2)
            var frames = 0L
            var recordingNow = false
            while (!stopRequested) {
                if (paused) {
                    if (recordingNow) {
                        record.stop()
                        recordingNow = false
                    }
                    Thread.sleep(PAUSE_POLL_MS)
                    continue
                }
                if (!recordingNow) {
                    record.startRecording()
                    recordingNow = true
                }
                val got = record.read(block, 0, block.size)
                if (got < 0) throw IOException("microphone read failed ($got)")
                if (got == 0) continue
                var peak = 0
                for (i in 0 until got) {
                    val value = block[i].toInt()
                    if (abs(value) > peak) peak = abs(value)
                    bytes[i * 2] = value.toByte()
                    bytes[i * 2 + 1] = (value shr 8).toByte()
                }
                target.write(bytes, 0, got * 2)
                frames += got / channels
                val level = peak / 32768f
                _state.update {
                    it.copy(elapsedMs = frames * 1000 / settings.sampleRate, level = level, history = (it.history + level).takeLast(HISTORY))
                }
            }
            if (recordingNow) record.stop()
            target.seek(0)
            target.write(Wav.header(settings.sampleRate, channels, frames * channels * 2))
        } catch (_: IOException) {
            _state.update { it.copy(error = "Recording stopped: the sound could not be written. What was recorded so far is kept.") }
        } catch (_: IllegalStateException) {
            _state.update { it.copy(error = "The microphone could not be used with these settings, or another app is using it.") }
        } catch (_: IllegalArgumentException) {
            _state.update { it.copy(error = "This phone's microphone does not support that sample rate.") }
        } catch (_: InterruptedException) {
            // Asked to end while paused.
        } finally {
            // Ended by a failure, not by Stop: show it as paused, with what was recorded still there to save.
            if (!stopRequested) _state.update { it.copy(status = RecorderStatus.PAUSED, level = 0f) }
            try {
                suppressor?.release()
                record?.release()
                target?.close()
            } catch (_: IOException) {
                // The file is closed as far as it can be.
            }
        }
    }

    /** Puts a finished WAV from private storage where the user can find it, converting it first if asked. */
    private suspend fun save(recorded: File, settings: RecorderSettings, name: String): SavedRecording? {
        val info = withContext(Dispatchers.IO) { repair(recorded) } ?: return null
        val frames = info.dataBytes / (info.channels * 2)
        val durationMs = frames * 1000 / info.sampleRate
        var toPublish = recorded
        var extension = "wav"
        var mimeType = "audio/x-wav"
        if (settings.asM4a) {
            val encoded = File(directory.parentFile, "recording-encode.tmp")
            val ok = withContext(Dispatchers.Default) {
                try {
                    FilePcmSource(recorded, info.channels, frames, Wav.HEADER_BYTES.toLong()).use { source ->
                        val renderer = AudioRenderer(AudioEditor.initial(info.sampleRate, info.channels, frames), source)
                        encoder.writeM4a(renderer, info.sampleRate, info.channels, settings.bitrateKbps * 1000, encoded) {}
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    false
                } catch (_: IllegalStateException) {
                    // The phone's AAC encoder failed.
                    false
                } catch (_: IllegalArgumentException) {
                    false
                }
            }
            // If this phone cannot encode it, the WAV is saved instead: the recording matters more than its format.
            if (ok) {
                toPublish = encoded
                extension = "m4a"
                mimeType = "audio/mp4"
            } else {
                encoded.delete()
            }
        }
        val fileName = "${FileNames.sanitize(name)}.$extension"
        val result = if (output.hasDefaultLocation) {
            when (val published = output.publish(toPublish, fileName, isVideo = false, mimeType = mimeType, destination = null)) {
                is PublishResult.Saved -> SavedRecording(published.uri, published.name, output.defaultFolder(isVideo = false), durationMs, inLibrary = true)
                is PublishResult.Failed -> null
            }
        } else {
            // Before Android 10 an app cannot add to Music without a storage permission; the
            // recording goes to Drifter's own folder on shared storage, which file managers show.
            withContext(Dispatchers.IO) {
                val folder = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                val taken = folder?.list().orEmpty().toSet()
                val destination = folder?.let { File(it, FileNames.unique(FileNames.sanitize(name), extension, taken)) }
                try {
                    if (destination == null) {
                        null
                    } else {
                        toPublish.copyTo(destination)
                        SavedRecording(android.net.Uri.fromFile(destination).toString(), destination.name, destination.parent.orEmpty(), durationMs, inLibrary = false)
                    }
                } catch (_: IOException) {
                    null
                }
            }
        }
        withContext(Dispatchers.IO) {
            if (toPublish != recorded) toPublish.delete()
            // The private copy goes only once the recording is safely somewhere else.
            if (result != null) recorded.delete()
        }
        return result
    }

    /** Makes a recording's header agree with its real length (it does not, if recording was cut short). */
    private fun repair(recorded: File): WavInfo? {
        try {
            RandomAccessFile(recorded, "rw").use { access ->
                val header = ByteArray(Wav.HEADER_BYTES)
                access.readFully(header)
                val info = Wav.parse(header) ?: return null
                val frameBytes = info.channels * 2
                val data = (access.length() - Wav.HEADER_BYTES) / frameBytes * frameBytes
                if (data <= 0) return null
                if (data != info.dataBytes) {
                    access.seek(0)
                    access.write(Wav.header(info.sampleRate, info.channels, data))
                }
                return info.copy(dataBytes = data)
            }
        } catch (_: IOException) {
            return null
        }
    }

    private fun mask(stereo: Boolean): Int = if (stereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO

    private fun defaultName(): String = "Recording " + stamp(System.currentTimeMillis())

    private fun stamp(timeMs: Long): String = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date(timeMs))

    private companion object {
        const val HISTORY = 120
        const val PAUSE_POLL_MS = 50L
    }
}
