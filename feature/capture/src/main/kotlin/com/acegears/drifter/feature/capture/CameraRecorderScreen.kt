package com.acegears.drifter.feature.capture

import android.Manifest
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.export.SavedRecording
import java.util.Locale

private val SIDE_PANEL_WIDTH = 360.dp

/**
 * The video recorder: the camera's picture with record, pause, camera switch, zoom, light
 * and exposure. The camera permission is asked for when this screen opens and the camera is
 * in use only while it shows. [onPlay] and [onEdit] open a saved recording in the video
 * player and the Video Editor.
 */
@Composable
fun CameraRecorderScreen(
    onClose: () -> Unit,
    onPlay: (SavedRecording) -> Unit,
    onEdit: (SavedRecording) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: CameraRecorderViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    var granted by remember { mutableStateOf(viewModel.hasCameraPermission()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var soundDenied by rememberSaveable { mutableStateOf(false) }
    var finder by remember { mutableStateOf<PreviewView?>(null) }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = viewModel.hasCameraPermission() }

    val start = { viewModel.record(view.display?.rotation ?: Surface.ROTATION_0) }
    // Asked for when Record is pressed with sound on. Recording goes ahead either way: without
    // the permission the video is made without sound, and the screen says so.
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        soundDenied = !allowed
        start()
    }

    // The camera follows the finder: shown while there is one and the permission is held.
    DisposableEffect(granted, finder, owner) {
        val target = finder
        if (granted && target != null) viewModel.attach(owner, target.surfaceProvider)
        onDispose { viewModel.detach() }
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val recording = ui.status == CameraStatus.RECORDING || ui.status == CameraStatus.PAUSED

    MaterialSurface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text(if (recording) "${if (ui.status == CameraStatus.PAUSED) "Paused" else "Recording"} ${TimeFormat.duration(ui.elapsedMs)}" else "Video recorder") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            if (!granted) {
                MessagePanel(
                    icon = DrifterIcons.ModeVideo,
                    title = "Drifter needs the camera",
                    body = "Allow the camera to record video. It is used only while this screen is open, and what you record " +
                        "stays on the phone. If Android no longer asks, allow the camera for Drifter in its settings.",
                    actions = { Button(onClick = { cameraPermission.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") } },
                )
            } else {
                val picture: @Composable (Modifier) -> Unit = { pictureModifier ->
                    Box(modifier = pictureModifier.background(Color.Black), contentAlignment = Alignment.Center) {
                        AndroidView(
                            factory = { viewContext ->
                                PreviewView(viewContext).also {
                                    // The whole picture that is recorded, with bars rather than cut edges.
                                    it.scaleType = PreviewView.ScaleType.FIT_CENTER
                                    finder = it
                                }
                            },
                            onRelease = { finder = null },
                            modifier = Modifier.fillMaxSize(),
                        )
                        // Above the picture, which does not pass touches on: tap to focus there.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .semantics { contentDescription = "Camera picture. Tap a place to focus on it." }
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        finder?.let { target -> viewModel.focus(target.meteringPointFactory.createPoint(offset.x, offset.y)) }
                                    }
                                },
                        )
                        if (ui.status == CameraStatus.UNAVAILABLE || ui.status == CameraStatus.STARTING) {
                            Text(
                                text = if (ui.status == CameraStatus.STARTING) "Starting the camera…" else ui.error ?: "The camera cannot be used.",
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(Spacing.lg),
                            )
                        }
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { controlsModifier ->
                    Column(
                        modifier = controlsModifier.verticalScroll(rememberScrollState()).padding(Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Controls(
                            ui = ui,
                            viewModel = viewModel,
                            soundDenied = soundDenied,
                            onRecord = {
                                viewModel.clearResult()
                                if (ui.withSound && !viewModel.hasMicrophonePermission()) {
                                    microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    start()
                                }
                            },
                            onPlay = onPlay,
                            onEdit = onEdit,
                        )
                    }
                }
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // A phone on its side: the controls beside the picture rather than below it.
                    val sideBySide = maxWidth > maxHeight
                    if (sideBySide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            picture(Modifier.weight(1f).fillMaxHeight())
                            controls(Modifier.width(SIDE_PANEL_WIDTH).fillMaxHeight())
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            picture(Modifier.weight(1f).fillMaxWidth())
                            controls(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(
    ui: CameraUi,
    viewModel: CameraRecorderViewModel,
    soundDenied: Boolean,
    onRecord: () -> Unit,
    onPlay: (SavedRecording) -> Unit,
    onEdit: (SavedRecording) -> Unit,
) {
    val recording = ui.status == CameraStatus.RECORDING || ui.status == CameraStatus.PAUSED
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        when (ui.status) {
            CameraStatus.READY -> Button(onClick = onRecord) { Text("Record") }
            CameraStatus.RECORDING -> {
                FilledTonalButton(onClick = viewModel::pause) { Text("Pause") }
                Button(onClick = viewModel::stop) { Text("Stop and save") }
            }
            CameraStatus.PAUSED -> {
                FilledTonalButton(onClick = viewModel::resume) { Text("Resume") }
                Button(onClick = viewModel::stop) { Text("Stop and save") }
            }
            CameraStatus.SAVING -> Text("Saving the recording…")
            CameraStatus.STARTING, CameraStatus.UNAVAILABLE -> Unit
        }
        if (ui.canSwitch && !recording && ui.status != CameraStatus.SAVING) {
            FilledTonalButton(onClick = { viewModel.useFront(!ui.front) }) { Text(if (ui.front) "Rear camera" else "Front camera") }
        }
        if (ui.torchAvailable && ui.status != CameraStatus.UNAVAILABLE) {
            FilledTonalButton(onClick = { viewModel.setTorch(!ui.torchOn) }) { Text(if (ui.torchOn) "Light off" else "Light on") }
        }
    }
    if (ui.status != CameraStatus.UNAVAILABLE) ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    if (soundDenied && ui.withSound) {
        Text(
            "The microphone was not allowed, so videos are recorded without sound.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val saved = ui.saved
    if (saved != null && !recording) {
        SavedPanel(saved, listOf("Play" to { onPlay(saved) }, "Edit in the Video Editor" to { onEdit(saved) }))
    }
    if (ui.status == CameraStatus.UNAVAILABLE || ui.status == CameraStatus.STARTING) return

    if (ui.maxZoomRatio > 1f) {
        LabelledSlider(
            label = "Zoom",
            valueText = String.format(Locale.ROOT, "%.1f×", 1f + ui.zoom * (ui.maxZoomRatio - 1f)),
            value = ui.zoom,
            range = 0f..1f,
            onChange = viewModel::setZoom,
        )
    }
    if (ui.exposureMax > ui.exposureMin) {
        LabelledSlider(
            label = "Brightness",
            valueText = when {
                ui.exposure > 0 -> "brighter (+${ui.exposure})"
                ui.exposure < 0 -> "darker (${ui.exposure})"
                else -> "normal"
            },
            value = ui.exposure.toFloat(),
            range = ui.exposureMin.toFloat()..ui.exposureMax.toFloat(),
            onChange = { viewModel.setExposure(Math.round(it)) },
            steps = (ui.exposureMax - ui.exposureMin - 1).coerceAtLeast(0),
        )
    }
    if (!recording && ui.status != CameraStatus.SAVING) {
        if (ui.qualities.size > 1) {
            OptionTitle("Picture size")
            ChipChoice(
                options = ui.qualities,
                selected = ui.qualities.firstOrNull { it.key == ui.quality } ?: ui.qualities.first(),
                label = { it.label },
                onSelect = { viewModel.setQuality(it.key) },
            )
        }
        SwitchRow("Record sound", ui.withSound, viewModel::setSound)
    }
}
