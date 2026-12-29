package com.acegears.drifter.feature.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.media.export.RecordingSaver
import com.acegears.drifter.media.export.SavedRecording
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CameraStatus { STARTING, READY, RECORDING, PAUSED, SAVING, UNAVAILABLE }

/** A recording size the camera in use supports. [key] is kept across restarts; [label] is shown. */
data class CameraQuality(val key: String, val label: String)

data class CameraUi(
    val status: CameraStatus = CameraStatus.STARTING,
    val front: Boolean = false,
    /** The phone has both a front and a rear camera. */
    val canSwitch: Boolean = false,
    val qualities: List<CameraQuality> = emptyList(),
    val quality: String = "FHD",
    val withSound: Boolean = true,
    val torchAvailable: Boolean = false,
    val torchOn: Boolean = false,
    /** 0 is the widest view, 1 the closest. */
    val zoom: Float = 0f,
    val maxZoomRatio: Float = 1f,
    /** Steps of exposure the camera offers either side of normal; both 0 when it offers none. */
    val exposureMin: Int = 0,
    val exposureMax: Int = 0,
    val exposure: Int = 0,
    val elapsedMs: Long = 0,
    val saved: SavedRecording? = null,
    val error: String? = null,
)

/**
 * The video recorder: CameraX's preview and recorder bound to the screen's lifecycle, so the
 * camera is in use only while the screen shows. A recording is written to private storage
 * and moved to Movies/Drifter when it ends; if Drifter goes to the background the recording
 * is ended and saved.
 */
@HiltViewModel
class CameraRecorderViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val saver: RecordingSaver,
) : ViewModel() {

    private var provider: ProcessCameraProvider? = null
    private var loading = false
    private var owner: LifecycleOwner? = null
    private var surface: Preview.SurfaceProvider? = null
    private var camera: Camera? = null
    private var capture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private val _ui = MutableStateFlow(CameraUi())
    val ui: StateFlow<CameraUi> = _ui.asStateFlow()

    fun hasCameraPermission(): Boolean = granted(Manifest.permission.CAMERA)

    fun hasMicrophonePermission(): Boolean = granted(Manifest.permission.RECORD_AUDIO)

    /** Shows the camera in [surface] for as long as [owner] is started. Call once the camera permission is held. */
    fun attach(owner: LifecycleOwner, surface: Preview.SurfaceProvider) {
        this.owner = owner
        this.surface = surface
        bind()
    }

    /** Lets the camera go. A recording in progress is ended and saved. */
    fun detach() {
        recording?.stop()
        provider?.unbindAll()
        owner = null
        surface = null
        camera = null
        capture = null
        if (recording == null) _ui.update { it.copy(status = CameraStatus.STARTING, torchOn = false) }
    }

    fun useFront(front: Boolean) {
        if (recording != null || _ui.value.front == front) return
        _ui.update { it.copy(front = front) }
        bind()
    }

    fun setQuality(key: String) {
        if (recording != null || _ui.value.quality == key) return
        _ui.update { it.copy(quality = key) }
        bind()
    }

    fun setSound(on: Boolean) {
        if (recording == null) _ui.update { it.copy(withSound = on) }
    }

    fun setTorch(on: Boolean) {
        val control = camera?.cameraControl ?: return
        control.enableTorch(on)
        _ui.update { it.copy(torchOn = on) }
    }

    fun setZoom(linear: Float) {
        val control = camera?.cameraControl ?: return
        val value = linear.coerceIn(0f, 1f)
        control.setLinearZoom(value)
        _ui.update { it.copy(zoom = value) }
    }

    fun setExposure(index: Int) {
        val control = camera?.cameraControl ?: return
        val value = index.coerceIn(_ui.value.exposureMin, _ui.value.exposureMax)
        control.setExposureCompensationIndex(value)
        _ui.update { it.copy(exposure = value) }
    }

    /** Focuses and sets the exposure for the place that was tapped. */
    fun focus(point: MeteringPoint) {
        camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
    }

    /** Starts recording. [rotation] is the screen's rotation now, so the video comes out upright. */
    @SuppressLint("MissingPermission") // Sound is switched on only when the microphone permission is held.
    fun record(rotation: Int) {
        val use = capture ?: return
        if (_ui.value.status != CameraStatus.READY || recording != null) return
        val file = saver.newCaptureFile("camera")
        try {
            use.setTargetRotation(rotation)
            var pending = use.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
            if (_ui.value.withSound && hasMicrophonePermission()) pending = pending.withAudioEnabled()
            _ui.update { it.copy(status = CameraStatus.RECORDING, elapsedMs = 0, saved = null, error = null) }
            recording = pending.start(ContextCompat.getMainExecutor(context)) { event -> onEvent(event, file) }
        } catch (_: IllegalStateException) {
            // The recorder is still finishing the previous recording.
            file.delete()
            _ui.update { it.copy(status = CameraStatus.READY, error = "The camera is not ready yet. Try again in a moment.") }
        }
    }

    fun pause() {
        if (_ui.value.status == CameraStatus.RECORDING) recording?.pause()
    }

    fun resume() {
        if (_ui.value.status == CameraStatus.PAUSED) recording?.resume()
    }

    fun stop() {
        recording?.stop()
    }

    fun clearResult() {
        _ui.update { it.copy(saved = null, error = null) }
    }

    override fun onCleared() {
        detach()
    }

    private fun granted(permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun bind() {
        val lifecycle = owner ?: return
        val target = surface ?: return
        if (recording != null) return
        val cameras = provider
        if (cameras == null) {
            load()
            return
        }
        val front = _ui.value.front
        val wanted = QUALITIES.firstOrNull { it.first.key == _ui.value.quality }?.second ?: Quality.FHD
        try {
            cameras.unbindAll()
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(wanted, FallbackStrategy.lowerQualityOrHigherThan(wanted)))
                .build()
            val video = VideoCapture.withOutput(recorder)
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(target)
            val bound = cameras.bindToLifecycle(
                lifecycle,
                if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                video,
            )
            camera = bound
            capture = video
            val info = bound.cameraInfo
            val supported = Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
            val exposure = info.exposureState
            val offered = QUALITIES.filter { (_, quality) -> quality in supported }.map { (shown, _) -> shown }
            // Where this camera cannot do the size asked for, the recorder takes the next
            // smaller one, or failing that the next larger; the screen shows the one in use.
            val wantedAt = QUALITIES.indexOfFirst { it.second == wanted }
            val inUse = offered.firstOrNull { shown -> QUALITIES.indexOfFirst { it.first == shown } >= wantedAt } ?: offered.lastOrNull()
            _ui.update {
                it.copy(
                    status = CameraStatus.READY,
                    canSwitch = has(cameras, CameraSelector.DEFAULT_FRONT_CAMERA) && has(cameras, CameraSelector.DEFAULT_BACK_CAMERA),
                    qualities = offered,
                    quality = inUse?.key ?: it.quality,
                    torchAvailable = info.hasFlashUnit(),
                    torchOn = false,
                    zoom = 0f,
                    maxZoomRatio = info.zoomState.value?.maxZoomRatio ?: 1f,
                    exposureMin = if (exposure.isExposureCompensationSupported) exposure.exposureCompensationRange.lower else 0,
                    exposureMax = if (exposure.isExposureCompensationSupported) exposure.exposureCompensationRange.upper else 0,
                    exposure = 0,
                    error = null,
                )
            }
        } catch (_: IllegalArgumentException) {
            // This phone has no such camera, or it cannot show a preview and record at once.
            unavailable(if (front) "This phone's front camera cannot be used for recording." else "This phone's camera cannot be used for recording.")
        } catch (_: IllegalStateException) {
            unavailable("The camera could not be started. Another app may be using it.")
        }
    }

    private fun load() {
        if (loading) return
        loading = true
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                loading = false
                try {
                    provider = future.get()
                    bind()
                } catch (_: ExecutionException) {
                    unavailable("This phone's cameras could not be opened.")
                } catch (_: InterruptedException) {
                    unavailable("This phone's cameras could not be opened.")
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun has(cameras: ProcessCameraProvider, selector: CameraSelector): Boolean = try {
        cameras.hasCamera(selector)
    } catch (_: CameraInfoUnavailableException) {
        false
    }

    private fun unavailable(message: String) {
        camera = null
        capture = null
        _ui.update { it.copy(status = CameraStatus.UNAVAILABLE, error = message) }
    }

    private fun onEvent(event: VideoRecordEvent, file: File) {
        when (event) {
            is VideoRecordEvent.Start, is VideoRecordEvent.Resume -> _ui.update { it.copy(status = CameraStatus.RECORDING) }
            is VideoRecordEvent.Pause -> _ui.update { it.copy(status = CameraStatus.PAUSED) }
            is VideoRecordEvent.Status -> _ui.update { it.copy(elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000) }
            is VideoRecordEvent.Finalize -> finish(event, file)
        }
    }

    private fun finish(event: VideoRecordEvent.Finalize, file: File) {
        recording = null
        val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000
        // These ends still leave a complete, playable file behind.
        val usable = when (event.error) {
            VideoRecordEvent.Finalize.ERROR_NONE,
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE,
            VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
            -> true
            else -> false
        }
        val ranOutOfSpace = event.error == VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE
        _ui.update { it.copy(status = CameraStatus.SAVING) }
        // The screen was reopened while this recording was still ending: show the camera again.
        if (owner != null && camera == null) bind()
        viewModelScope.launch {
            val saved = if (usable && file.length() > 0) saver.saveVideo(file, saver.stampedName("Video"), durationMs) else null
            if (saved == null) withContext(Dispatchers.IO) { file.delete() }
            _ui.update {
                it.copy(
                    // Still showing the camera if the screen is; otherwise it starts again when reopened.
                    status = if (camera != null) CameraStatus.READY else CameraStatus.STARTING,
                    saved = saved,
                    error = when {
                        saved != null && ranOutOfSpace -> "Recording stopped because storage ran out. What was recorded is saved."
                        saved != null -> null
                        usable -> "The recording was made but could not be saved. Check that there is free storage."
                        else -> "Nothing was recorded: the camera or the encoder failed."
                    },
                )
            }
        }
    }

    private companion object {
        /** Largest first; the labels are the usual names for these sizes. */
        val QUALITIES = listOf(
            CameraQuality("UHD", "4K") to Quality.UHD,
            CameraQuality("FHD", "1080p") to Quality.FHD,
            CameraQuality("HD", "720p") to Quality.HD,
            CameraQuality("SD", "480p") to Quality.SD,
        )
    }
}
