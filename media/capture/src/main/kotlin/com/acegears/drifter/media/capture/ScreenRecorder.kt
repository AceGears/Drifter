package com.acegears.drifter.media.capture

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.acegears.drifter.core.common.RecordingClock
import com.acegears.drifter.media.export.RecordingSaver
import com.acegears.drifter.media.export.SavedRecording
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What to record. The picture size is worked out by the screen that starts the recording. */
data class ScreenRecorderSettings(
    val width: Int,
    val height: Int,
    val densityDpi: Int,
    val frameRate: Int,
    val bitrate: Int,
    val withMicrophone: Boolean,
    /** Seconds to count down before recording begins; 0 starts at once. */
    val countdownSeconds: Int,
)

enum class ScreenStatus { IDLE, STARTING, COUNTDOWN, RECORDING, PAUSED, SAVING }

data class ScreenRecorderState(
    val status: ScreenStatus = ScreenStatus.IDLE,
    /** Seconds left before recording begins. */
    val countdown: Int = 0,
    val elapsedMs: Long = 0,
    val saved: SavedRecording? = null,
    val error: String? = null,
)

/**
 * Records the screen to an MP4 in Movies/Drifter, optionally with the microphone. Android's
 * own consent dialog is shown before every recording, and the capture runs in
 * [ScreenRecorderService] with a notification that can stop it. Windows that apps mark as
 * protected are recorded as black by Android itself. Nothing recorded leaves the phone.
 *
 * Call from the main thread.
 */
@Singleton
class ScreenRecorder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val saver: RecordingSaver,
) {
    private class Request(val resultCode: Int, val consent: Intent, val settings: ScreenRecorderSettings)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var request: Request? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var clock: RecordingClock? = null
    private var job: Job? = null

    /** Why recording could not begin after the countdown; reported once everything is released. */
    private var startFailure: String? = null

    private val _state = MutableStateFlow(ScreenRecorderState())
    val state: StateFlow<ScreenRecorderState> = _state.asStateFlow()

    private val _lost = MutableStateFlow(0)

    /** How many video recordings cut short by the app being killed were found, unplayable, and removed at start. */
    val lost: StateFlow<Int> = _lost.asStateFlow()

    /** Call once when the app starts. */
    fun recoverAfterRestart() {
        scope.launch { _lost.value = saver.clearLeftovers() }
    }

    fun hasMicrophonePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The intent that shows Android's consent dialog; its result goes to [start]. */
    fun consentIntent(): Intent = context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent()

    /** Begins a recording once the user has agreed in Android's dialog. [consent] is that dialog's result. */
    fun start(resultCode: Int, consent: Intent, settings: ScreenRecorderSettings) {
        if (_state.value.status != ScreenStatus.IDLE) return
        // Without the permission the recording is made without sound rather than not at all.
        val effective = if (settings.withMicrophone && !hasMicrophonePermission()) settings.copy(withMicrophone = false) else settings
        request = Request(resultCode, consent, effective)
        _state.value = ScreenRecorderState(status = ScreenStatus.STARTING)
        try {
            ContextCompat.startForegroundService(context, Intent(context, ScreenRecorderService::class.java))
        } catch (_: IllegalStateException) {
            // Refused: Drifter is not on screen.
            abandon("The recording could not be started. Open Drifter and try again.")
        } catch (_: SecurityException) {
            abandon("Android did not allow the recording to start.")
        }
    }

    /** Whether the recording about to begin uses the microphone; the service must say so when it starts. */
    internal fun wantsMicrophone(): Boolean = request?.settings?.withMicrophone == true

    /** Called by the service if it could not become a foreground service. */
    internal fun abandon(message: String) {
        request = null
        _state.value = ScreenRecorderState(error = message)
    }

    /** Called by the service once it is in the foreground, which Android requires before the screen may be captured. */
    internal fun begin(): Boolean {
        val wanted = request
        request = null
        if (wanted == null) {
            _state.value = ScreenRecorderState()
            return false
        }
        val settings = wanted.settings
        val granted = try {
            context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(wanted.resultCode, wanted.consent)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        if (granted == null) {
            abandon("Android did not allow the screen to be recorded.")
            return false
        }
        val target = saver.newCaptureFile("screen")
        val media = newRecorder()
        var virtual: VirtualDisplay? = null
        val problem = try {
            configure(media, settings, target)
            media.prepare()
            granted.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            virtual = granted.createVirtualDisplay(
                "Drifter screen recording",
                settings.width,
                settings.height,
                settings.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                media.surface,
                null,
                null,
            )
            if (virtual == null) "Android did not provide the screen's picture." else null
        } catch (_: IOException) {
            "The recording file could not be created. Check that there is free storage."
        } catch (_: SecurityException) {
            "Android did not allow the screen to be recorded."
        } catch (_: RuntimeException) {
            // MediaRecorder reports settings its encoder cannot do this way.
            "This phone's video encoder refused these settings. Try a smaller size, or 30 frames a second."
        }
        if (problem != null) {
            release(media, virtual, granted)
            target.delete()
            abandon(problem)
            return false
        }
        projection = granted
        display = virtual
        recorder = media
        file = target
        job = scope.launch { countDownAndRecord(media, settings) }
        return true
    }

    fun pause() {
        if (_state.value.status != ScreenStatus.RECORDING) return
        try {
            recorder?.pause()
        } catch (_: IllegalStateException) {
            return
        }
        clock = clock?.pause(SystemClock.elapsedRealtime())
        _state.update { it.copy(status = ScreenStatus.PAUSED) }
    }

    fun resume() {
        if (_state.value.status != ScreenStatus.PAUSED) return
        try {
            recorder?.resume()
        } catch (_: IllegalStateException) {
            return
        }
        clock = clock?.resume(SystemClock.elapsedRealtime())
        _state.update { it.copy(status = ScreenStatus.RECORDING) }
    }

    /** Stops and saves. Stopping during the countdown records nothing. The result is put in [state]. */
    fun stop() {
        val status = _state.value.status
        if (status == ScreenStatus.IDLE || status == ScreenStatus.SAVING) return
        job?.cancel()
        job = null
        val wasRecording = status == ScreenStatus.RECORDING || status == ScreenStatus.PAUSED
        val durationMs = clock?.elapsed(SystemClock.elapsedRealtime()) ?: 0
        val media = recorder
        val virtual = display
        val granted = projection
        val recorded = file
        recorder = null
        display = null
        projection = null
        file = null
        clock = null
        request = null
        val failure = startFailure
        startFailure = null
        _state.update { it.copy(status = ScreenStatus.SAVING, countdown = 0) }
        scope.launch {
            val complete = withContext(Dispatchers.IO) {
                var ok = wasRecording
                if (wasRecording) {
                    try {
                        media?.stop()
                    } catch (_: RuntimeException) {
                        // Thrown when stop comes before any picture was written; the file is then unusable.
                        ok = false
                    }
                }
                ok
            }
            release(media, virtual, granted)
            val saved = if (complete && recorded != null) saver.saveVideo(recorded, saver.stampedName("Screen"), durationMs) else null
            if (saved == null) withContext(Dispatchers.IO) { recorded?.delete() }
            _state.value = ScreenRecorderState(
                saved = saved,
                error = when {
                    failure != null -> failure
                    saved != null || !wasRecording -> null
                    !complete -> "Nothing was recorded."
                    else -> "The recording was made but could not be saved. Check that there is free storage."
                },
            )
        }
    }

    fun clearResult() {
        if (_state.value.status == ScreenStatus.IDLE) _state.value = ScreenRecorderState()
    }

    private suspend fun countDownAndRecord(media: MediaRecorder, settings: ScreenRecorderSettings) {
        for (left in settings.countdownSeconds downTo 1) {
            _state.update { it.copy(status = ScreenStatus.COUNTDOWN, countdown = left) }
            delay(1_000)
        }
        val started = try {
            media.start()
            true
        } catch (_: RuntimeException) {
            false
        }
        if (!started) {
            startFailure = "The recording could not be started. Another app may be using the encoder or the microphone."
            stop()
            return
        }
        val running = RecordingClock(SystemClock.elapsedRealtime())
        clock = running
        _state.update { it.copy(status = ScreenStatus.RECORDING, countdown = 0, elapsedMs = 0) }
        while (true) {
            delay(TICK_MS)
            val now = clock ?: return
            _state.update { it.copy(elapsedMs = now.elapsed(SystemClock.elapsedRealtime())) }
        }
    }

    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    private fun configure(media: MediaRecorder, settings: ScreenRecorderSettings, target: File) {
        // MediaRecorder insists on this order: sources, container, encoders, file.
        if (settings.withMicrophone) media.setAudioSource(MediaRecorder.AudioSource.MIC)
        media.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        media.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        media.setVideoSize(settings.width, settings.height)
        media.setVideoFrameRate(settings.frameRate)
        media.setVideoEncodingBitRate(settings.bitrate)
        if (settings.withMicrophone) {
            media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            media.setAudioEncodingBitRate(AUDIO_BITRATE)
            media.setAudioSamplingRate(AUDIO_SAMPLE_RATE)
            media.setAudioChannels(1)
        }
        media.setOutputFile(target)
    }

    private fun release(media: MediaRecorder?, virtual: VirtualDisplay?, granted: MediaProjection?) {
        try {
            media?.reset()
            media?.release()
        } catch (_: RuntimeException) {
            // Nothing to do: the recorder is being thrown away.
        }
        virtual?.release()
        // Unregistered first, so that stopping it here is not taken for the user ending the capture.
        granted?.unregisterCallback(projectionCallback)
        granted?.stop()
    }

    /** The user, or Android (when the screen locks, on recent versions), ended the capture from outside Drifter. */
    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stop()
        }
    }

    private companion object {
        const val TICK_MS = 500L
        const val AUDIO_BITRATE = 128_000
        const val AUDIO_SAMPLE_RATE = 44_100
    }
}
