package com.acegears.drifter.feature.capture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.CapturePlan
import com.acegears.drifter.core.common.ExportQuality
import com.acegears.drifter.core.common.FrameSize
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.capture.ScreenRecorder
import com.acegears.drifter.media.capture.ScreenRecorderSettings
import com.acegears.drifter.media.capture.ScreenRecorderState
import com.acegears.drifter.media.capture.ScreenStatus
import com.acegears.drifter.media.export.SavedRecording
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class ScreenRecorderViewModel @Inject constructor(private val recorder: ScreenRecorder) : ViewModel() {
    val state: StateFlow<ScreenRecorderState> = recorder.state

    /** Video recordings cut short by the app being killed, found unplayable and removed at start. */
    val lost: StateFlow<Int> = recorder.lost

    fun hasMicrophonePermission(): Boolean = recorder.hasMicrophonePermission()

    fun consentIntent(): Intent = recorder.consentIntent()

    fun start(resultCode: Int, consent: Intent, settings: ScreenRecorderSettings) = recorder.start(resultCode, consent, settings)

    fun pause() = recorder.pause()

    fun resume() = recorder.resume()

    fun stop() = recorder.stop()

    fun clearResult() = recorder.clearResult()
}

private val COUNTDOWNS = listOf(0, 3, 5)

/**
 * The screen recorder: choose size, smoothness, quality and sound, then Start. Android asks
 * for consent in its own dialog every time. The recording carries on when Drifter is left
 * and is stopped here or from its notification. [onPlay] and [onEdit] open a saved recording
 * in the video player and the Video Editor.
 */
@Composable
fun ScreenRecorderScreen(
    onClose: () -> Unit,
    onPlay: (SavedRecording) -> Unit,
    onEdit: (SavedRecording) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ScreenRecorderViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lost by viewModel.lost.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val screen = remember(view) { screenOf(view) }

    var shortSide by rememberSaveable { mutableIntStateOf(CapturePlan.defaultScreenShortSide(screen.size.width, screen.size.height)) }
    var frameRate by rememberSaveable { mutableIntStateOf(30) }
    var quality by rememberSaveable { mutableStateOf(ExportQuality.MEDIUM) }
    var microphone by rememberSaveable { mutableStateOf(false) }
    var countdown by rememberSaveable { mutableIntStateOf(3) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            // Measured again now: the phone may have been turned since this screen opened.
            val now = screenOf(view)
            val size = CapturePlan.screenSize(now.size.width, now.size.height, shortSide)
            viewModel.start(
                result.resultCode,
                data,
                ScreenRecorderSettings(
                    width = size.width,
                    height = size.height,
                    densityDpi = now.densityDpi,
                    frameRate = frameRate,
                    bitrate = CapturePlan.screenBitrate(size.width, size.height, frameRate, quality),
                    withMicrophone = microphone,
                    countdownSeconds = countdown,
                ),
            )
        } else {
            note = "Nothing is being recorded: recording the screen was not allowed in Android's dialog."
        }
    }
    val askConsent = {
        note = null
        viewModel.clearResult()
        consent.launch(viewModel.consentIntent())
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            askConsent()
        } else {
            note = "Drifter cannot record the microphone without its permission. Switch microphone sound off, or allow the " +
                "microphone for Drifter in Android's settings if it no longer asks."
        }
    }
    val afterNotifications = {
        if (microphone && !viewModel.hasMicrophonePermission()) microphonePermission.launch(Manifest.permission.RECORD_AUDIO) else askConsent()
    }
    // Asked once, and the recording goes ahead either way: without the permission the Stop
    // notification is not shown and the recording is stopped from this screen.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { afterNotifications() }
    val begin = {
        val needsAsking = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsking) {
            askedForNotifications = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            afterNotifications()
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Screen recorder") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (state.status == ScreenStatus.COUNTDOWN) state.countdown.toString() else TimeFormat.duration(state.elapsedMs),
                    style = MaterialTheme.typography.displayMedium,
                )
                Text(
                    text = when (state.status) {
                        ScreenStatus.IDLE -> "Ready"
                        ScreenStatus.STARTING -> "Starting"
                        ScreenStatus.COUNTDOWN -> "Recording starts in"
                        ScreenStatus.RECORDING -> "Recording"
                        ScreenStatus.PAUSED -> "Paused"
                        ScreenStatus.SAVING -> "Saving"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state.status == ScreenStatus.RECORDING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                (state.error ?: note)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    when (state.status) {
                        ScreenStatus.IDLE -> Button(onClick = begin) { Text("Start recording") }
                        ScreenStatus.STARTING -> Text("Starting…")
                        ScreenStatus.COUNTDOWN -> FilledTonalButton(onClick = viewModel::stop) { Text("Cancel") }
                        ScreenStatus.RECORDING -> {
                            FilledTonalButton(onClick = viewModel::pause) { Text("Pause") }
                            Button(onClick = viewModel::stop) { Text("Stop and save") }
                        }
                        ScreenStatus.PAUSED -> {
                            FilledTonalButton(onClick = viewModel::resume) { Text("Resume") }
                            Button(onClick = viewModel::stop) { Text("Stop and save") }
                        }
                        ScreenStatus.SAVING -> Text("Saving the recording…")
                    }
                }

                if (state.status != ScreenStatus.IDLE) {
                    Text(
                        "The recording carries on when you leave Drifter. Stop it here or from its notification.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                val saved = state.saved
                if (saved != null && state.status == ScreenStatus.IDLE) {
                    SavedPanel(saved, listOf("Play" to { onPlay(saved) }, "Edit in the Video Editor" to { onEdit(saved) }))
                }

                if (state.status == ScreenStatus.IDLE) {
                    Options(
                        screen = screen.size,
                        refreshRate = screen.refreshRate,
                        shortSide = shortSide,
                        frameRate = frameRate,
                        quality = quality,
                        microphone = microphone,
                        countdown = countdown,
                        onShortSide = { shortSide = it },
                        onFrameRate = { frameRate = it },
                        onQuality = { quality = it },
                        onMicrophone = { microphone = it },
                        onCountdown = { countdown = it },
                    )
                    if (lost > 0) {
                        Text(
                            if (lost == 1) {
                                "A video recording that was cut short when Drifter was closed could not be finished and was removed."
                            } else {
                                "$lost video recordings that were cut short when Drifter was closed could not be finished and were removed."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Options(
    screen: FrameSize,
    refreshRate: Float,
    shortSide: Int,
    frameRate: Int,
    quality: ExportQuality,
    microphone: Boolean,
    countdown: Int,
    onShortSide: (Int) -> Unit,
    onFrameRate: (Int) -> Unit,
    onQuality: (ExportQuality) -> Unit,
    onMicrophone: (Boolean) -> Unit,
    onCountdown: (Int) -> Unit,
) {
    val sizes = CapturePlan.screenShortSides(screen.width, screen.height)
    val rates = CapturePlan.frameRates(refreshRate)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        OptionTitle("Picture size")
        ChipChoice(
            options = sizes,
            selected = shortSide.takeIf { it in sizes } ?: 0,
            label = { side ->
                val size = CapturePlan.screenSize(screen.width, screen.height, side)
                if (side == 0) "Screen (${size.width} × ${size.height})" else "${side}p"
            },
            onSelect = onShortSide,
        )
        OptionTitle("Smoothness")
        ChipChoice(options = rates, selected = frameRate.takeIf { it in rates } ?: 30, label = { "$it frames a second" }, onSelect = onFrameRate)
        OptionTitle("Quality")
        ChipChoice(options = ExportQuality.entries, selected = quality, label = { it.label }, onSelect = onQuality)
        OptionTitle("Countdown")
        ChipChoice(options = COUNTDOWNS, selected = countdown, label = { if (it == 0) "None" else "$it seconds" }, onSelect = onCountdown)
        SwitchRow("Record the microphone", microphone, onMicrophone)
        Text(
            "Only the microphone can be recorded: sound played by other apps is not captured. Screens that apps protect " +
                "(banking, some video) are recorded as black by Android. The recording keeps the shape the screen had when it " +
                "started, and nothing recorded leaves the phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private class ScreenInfo(val size: FrameSize, val densityDpi: Int, val refreshRate: Float)

/** The whole screen as it is now: its size in pixels (system bars included), density and refresh rate. */
private fun screenOf(view: View): ScreenInfo {
    val metrics = DisplayMetrics()
    val display = view.display
    if (display == null) {
        val fallback = view.resources.displayMetrics
        return ScreenInfo(FrameSize(fallback.widthPixels, fallback.heightPixels), fallback.densityDpi, 60f)
    }
    // Deprecated in favour of window metrics, which describe a window; this is the one call
    // that gives the full size of the screen being mirrored on every supported version.
    @Suppress("DEPRECATION")
    display.getRealMetrics(metrics)
    return ScreenInfo(FrameSize(metrics.widthPixels, metrics.heightPixels), metrics.densityDpi, display.refreshRate)
}
