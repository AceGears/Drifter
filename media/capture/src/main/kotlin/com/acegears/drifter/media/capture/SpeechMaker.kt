package com.acegears.drifter.media.capture

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.acegears.drifter.core.common.RawVoice
import com.acegears.drifter.core.common.SpeechAudio
import com.acegears.drifter.core.common.SpeechChunk
import com.acegears.drifter.core.common.SpeechSettings
import com.acegears.drifter.core.common.SpeechText
import com.acegears.drifter.core.common.SpeechVoices
import com.acegears.drifter.core.common.VoiceOffer
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.WavInfo
import com.acegears.drifter.media.export.RecordingSaver
import com.acegears.drifter.media.export.SavedRecording
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class SpeechStatus { STARTING, READY, UNAVAILABLE }

data class SpeechState(
    val status: SpeechStatus = SpeechStatus.STARTING,
    /** The name of the phone's speech engine, for example "Speech Recognition and Synthesis from Google". */
    val engineLabel: String = "",
    val offer: VoiceOffer = VoiceOffer(emptyList(), 0, 0),
    /** The voice the engine itself would use, when it is one that is offered. */
    val engineDefaultVoice: String? = null,
    val speaking: Boolean = false,
    /** A sound file is being made. */
    val making: Boolean = false,
    /** How far the file is, 0–100. */
    val progress: Int = 0,
    val saved: SavedRecording? = null,
    val error: String? = null,
)

/**
 * Turns text into speech with the speech engine installed on the phone (Android's
 * TextToSpeech), to listen to or to save as a sound file. Drifter has no voices of its own
 * and uses no network: only voices the engine can make on the phone are offered. A voice
 * that needs the engine's servers is never used, so the text never leaves the phone.
 */
@Singleton
class SpeechMaker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val saver: RecordingSaver,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val counter = AtomicInteger()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile private var engine: TextToSpeech? = null
    @Volatile private var voices: Map<String, Voice> = emptyMap()
    @Volatile private var speakingRun: String? = null

    private val _state = MutableStateFlow(SpeechState())
    val state: StateFlow<SpeechState> = _state.asStateFlow()

    /** Connects to the phone's speech engine. Call from the main thread; [state] says when it is ready. */
    fun open() {
        if (engine != null) return
        _state.value = SpeechState()
        engine = TextToSpeech(context) { status ->
            // On failure this can be called before the constructor has returned.
            if (status != TextToSpeech.SUCCESS) {
                _state.value = SpeechState(status = SpeechStatus.UNAVAILABLE)
            } else {
                engine?.let(::prepare)
            }
        }
    }

    /** Stops anything being said and lets the engine go. */
    fun close() {
        speakingRun = null
        val tts = engine ?: return
        engine = null
        voices = emptyMap()
        tts.stop()
        tts.shutdown()
        _state.update { SpeechState(saved = it.saved) }
    }

    /** Says [text] aloud now. */
    fun speak(text: String, voiceId: String?, settings: SpeechSettings) {
        val tts = engine ?: return
        val current = _state.value
        if (current.status != SpeechStatus.READY || current.making) return
        val clean = settings.sanitized()
        val chunks = SpeechText.chunks(text, chunkLimit(), clean.paragraphPauseMs)
        if (chunks.isEmpty()) return
        speakingRun = null
        tts.stop()
        if (!use(tts, voiceId, clean)) {
            _state.update { it.copy(speaking = false, error = "This voice could not be selected. Choose another.") }
            return
        }
        val run = "say-${counter.incrementAndGet()}"
        speakingRun = run
        _state.update { it.copy(speaking = true, error = null) }
        chunks.forEachIndexed { index, chunk ->
            // The last piece carries the id that says the whole text has been spoken.
            val id = if (index == chunks.lastIndex) "$run-end" else "$run-$index"
            tts.speak(chunk.text, TextToSpeech.QUEUE_ADD, params(clean), id)
            if (chunk.pauseAfterMs > 0) tts.playSilentUtterance(chunk.pauseAfterMs, TextToSpeech.QUEUE_ADD, "$run-$index-pause")
        }
    }

    fun stopSpeaking() {
        speakingRun = null
        engine?.stop()
        _state.update { it.copy(speaking = false) }
    }

    fun clearResult() {
        _state.update { it.copy(saved = null, error = null) }
    }

    /**
     * Makes a sound file of [text] and saves it to Music/Drifter, as WAV or M4A. The engine
     * writes each piece of text to a working file; the pieces and the pauses between
     * paragraphs are then joined. Cancelling the calling coroutine stops it.
     */
    suspend fun make(text: String, voiceId: String?, settings: SpeechSettings, name: String, asM4a: Boolean): SavedRecording? {
        val tts = engine ?: return null
        val current = _state.value
        if (current.status != SpeechStatus.READY || current.making) return null
        val clean = settings.sanitized()
        val chunks = SpeechText.chunks(text, chunkLimit(), clean.paragraphPauseMs)
        if (chunks.isEmpty()) return null
        stopSpeaking()
        _state.update { it.copy(making = true, progress = 0, saved = null, error = null) }
        val folder = File(context.cacheDir, "tts")
        val run = "make-${counter.incrementAndGet()}"
        var problem: String? = null
        var saved: SavedRecording? = null
        try {
            if (!use(tts, voiceId, clean)) {
                problem = "This voice could not be selected. Choose another."
            } else {
                val combined = withContext(Dispatchers.IO) {
                    folder.deleteRecursively()
                    folder.mkdirs()
                    File(folder, "speech.wav")
                }
                val parts = ArrayList<File>()
                for ((index, chunk) in chunks.withIndex()) {
                    val part = File(folder, "part-$index.wav")
                    val id = "$run-$index"
                    val done = CompletableDeferred<Boolean>()
                    waiting[id] = done
                    val queued = tts.synthesizeToFile(chunk.text, params(clean), part, id) == TextToSpeech.SUCCESS
                    val made = queued && withTimeoutOrNull(PIECE_TIMEOUT_MS) { done.await() } == true
                    waiting.remove(id)
                    if (!made) {
                        problem = "The speech engine could not turn this text into sound."
                        break
                    }
                    parts += part
                    // The last tenth is joining and saving.
                    _state.update { it.copy(progress = (index + 1) * 90 / chunks.size) }
                }
                if (problem == null) {
                    val info = withContext(Dispatchers.IO) { join(parts, chunks, combined, clean.volume) }
                    if (info == null) {
                        problem = "The speech engine produced sound in a form Drifter cannot join (it must be 16-bit)."
                    } else {
                        saved = saver.saveSound(combined, info, name, asM4a, M4A_KBPS)
                        if (saved == null) problem = "The sound was made but could not be saved."
                    }
                }
            }
        } finally {
            // Reached by cancellation too: stop the engine and remove the working files.
            waiting.keys.filter { it.startsWith(run) }.forEach { waiting.remove(it) }
            if (saved == null) tts.stop()
            withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
            _state.update { it.copy(making = false, progress = 0, saved = saved, error = problem) }
        }
        return saved
    }

    private fun prepare(tts: TextToSpeech) {
        tts.setOnUtteranceProgressListener(listener)
        scope.launch {
            // Asking the engine for its voices crosses to another process and can be slow.
            var raw = emptyList<RawVoice>()
            var byName = emptyMap<String, Voice>()
            var default: String? = null
            var label = ""
            try {
                val all = tts.voices.orEmpty().toList()
                byName = all.associateBy { it.name }
                raw = all.map { voice ->
                    RawVoice(
                        name = voice.name,
                        localeTag = voice.locale.toLanguageTag(),
                        language = voice.locale.displayName,
                        needsNetwork = voice.isNetworkConnectionRequired,
                        notInstalled = voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true,
                    )
                }
                default = tts.defaultVoice?.name
                val packageName = tts.defaultEngine.orEmpty()
                label = tts.engines.orEmpty().firstOrNull { it.name == packageName }?.label ?: packageName
            } catch (_: RuntimeException) {
                // Some engines fail when asked for their voices; none can then be offered.
            }
            if (engine !== tts) return@launch
            voices = byName
            val offer = SpeechVoices.offer(raw)
            _state.update {
                it.copy(
                    status = SpeechStatus.READY,
                    engineLabel = label,
                    offer = offer,
                    engineDefaultVoice = default?.takeIf { name -> offer.voices.any { voice -> voice.id == name } },
                )
            }
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) = finished(utteranceId, ok = true)

        // Android still requires this older form to be implemented.
        @Suppress("OVERRIDE_DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId, ok = false)

        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId, ok = false)

        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId, ok = false)
    }

    /** Called by the engine, on one of its own threads, when a piece has been said or written. */
    private fun finished(utteranceId: String?, ok: Boolean) {
        val id = utteranceId ?: return
        waiting.remove(id)?.complete(ok)
        // Only the text being said now counts; news of an earlier one that was cut off is late.
        val run = speakingRun ?: return
        if (id == "$run-end" || (!ok && id.startsWith("$run-"))) {
            speakingRun = null
            _state.update { it.copy(speaking = false) }
        }
    }

    private fun use(tts: TextToSpeech, voiceId: String?, settings: SpeechSettings): Boolean {
        val voice = voiceId?.let { voices[it] } ?: return false
        if (tts.setVoice(voice) != TextToSpeech.SUCCESS) return false
        tts.setSpeechRate(settings.rate)
        tts.setPitch(settings.pitch)
        return true
    }

    private fun params(settings: SpeechSettings): Bundle =
        Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.volume) }

    /** Shorter than the engine's limit, so that a long text is made piece by piece and progress can be shown. */
    private fun chunkLimit(): Int = TextToSpeech.getMaxSpeechInputLength().coerceIn(200, MAX_PIECE_CHARS)

    /**
     * Joins the engine's WAV files into [target] with silence after the pieces that end a
     * paragraph. Null when a piece is not plain 16-bit sound, the pieces differ in format,
     * or nothing was produced. Engines apply loudness only when speaking aloud, so [volume]
     * is applied to the samples here.
     */
    private fun join(parts: List<File>, chunks: List<SpeechChunk>, target: File, volume: Float): WavInfo? = try {
        RandomAccessFile(target, "rw").use { out ->
            var format: WavInfo? = null
            var total = 0L
            out.setLength(0)
            out.write(ByteArray(Wav.HEADER_BYTES))
            val buffer = ByteArray(1 shl 16)
            for ((index, part) in parts.withIndex()) {
                val info = FileInputStream(part).use { input -> copySound(input, out, buffer, volume) } ?: return null
                val first = format
                if (first == null) {
                    format = info
                } else if (first.sampleRate != info.sampleRate || first.channels != info.channels) {
                    return null
                }
                var silence = SpeechAudio.silenceBytes(chunks[index].pauseAfterMs, info.sampleRate, info.channels)
                total += info.dataBytes + silence
                buffer.fill(0)
                while (silence > 0) {
                    val step = minOf(silence, buffer.size.toLong()).toInt()
                    out.write(buffer, 0, step)
                    silence -= step
                }
            }
            val known = format ?: return null
            val frameBytes = known.channels * 2
            val whole = total / frameBytes * frameBytes
            if (whole <= 0) return null
            out.setLength(Wav.HEADER_BYTES + whole)
            out.seek(0)
            out.write(Wav.header(known.sampleRate, known.channels, whole))
            WavInfo(known.sampleRate, known.channels, whole)
        }
    } catch (_: IOException) {
        null
    }

    /**
     * Appends the samples of one WAV file to [out]. Returns its format with the number of
     * bytes copied (the file's own length field is not trusted), or null if it is not 16-bit.
     */
    private fun copySound(input: FileInputStream, out: RandomAccessFile, buffer: ByteArray, volume: Float): WavInfo? {
        val header = ByteArray(Wav.HEADER_BYTES)
        if (readBlock(input, header) < header.size) return null
        val format = Wav.parse(header) ?: return null
        var copied = 0L
        while (true) {
            // Whole blocks, so that the two bytes of a sample are never split between reads.
            val got = readBlock(input, buffer)
            if (got <= 0) break
            if (volume < 1f) quieten(buffer, got, volume)
            out.write(buffer, 0, got)
            copied += got
            if (got < buffer.size) break
        }
        return format.copy(dataBytes = copied)
    }

    /** Fills [buffer] from [input] as far as the file goes; returns how many bytes were read. */
    private fun readBlock(input: FileInputStream, buffer: ByteArray): Int {
        var read = 0
        while (read < buffer.size) {
            val got = input.read(buffer, read, buffer.size - read)
            if (got < 0) break
            read += got
        }
        return read
    }

    /** Multiplies the 16-bit little-endian samples in the first [length] bytes of [buffer] by [volume]. */
    private fun quieten(buffer: ByteArray, length: Int, volume: Float) {
        var at = 0
        while (at + 1 < length) {
            val sample = (buffer[at].toInt() and 0xFF) or (buffer[at + 1].toInt() shl 8)
            val scaled = (sample * volume).toInt()
            buffer[at] = scaled.toByte()
            buffer[at + 1] = (scaled shr 8).toByte()
            at += 2
        }
    }

    private companion object {
        const val MAX_PIECE_CHARS = 1_500
        const val PIECE_TIMEOUT_MS = 180_000L
        const val M4A_KBPS = 128
    }
}
