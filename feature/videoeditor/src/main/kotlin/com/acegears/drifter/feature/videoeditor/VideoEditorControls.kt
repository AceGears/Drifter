package com.acegears.drifter.feature.videoeditor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.common.CanvasShape
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipLook
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.Timeline
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.RangeSlider
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.export.PreviewState
import java.util.Locale

/** Timeline scales on offer, in dp for one second of video. */
private val ZOOM_STEPS = listOf(2, 4, 8, 16, 32, 64, 128)
private const val DEFAULT_ZOOM = 2

/** Which of the selected clip's tools is open below the timeline; one at a time. */
enum class ClipPanel { NONE, TRIM, SOUND, SPEED, PICTURE, TRANSITION, TEXT }

/** Everything below the picture: transport, the timeline and the tools for the selected clip. */
@Composable
internal fun EditorControls(
    ui: VideoEditorUi,
    project: Project,
    preview: PreviewState,
    viewModel: VideoEditorViewModel,
    panel: ClipPanel,
    onPanel: (ClipPanel) -> Unit,
    onAddFromLibrary: () -> Unit,
    onAddFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    var zoom by rememberSaveable { mutableIntStateOf(DEFAULT_ZOOM) }
    val pxPerSecond = with(LocalDensity.current) { ZOOM_STEPS[zoom.coerceIn(0, ZOOM_STEPS.lastIndex)].dp.toPx() }
    val selected = project.clips.firstOrNull { it.id == ui.selectedClipId }

    Column(modifier = modifier.padding(bottom = Spacing.sm)) {
        Transport(project = project, positionMs = positionMs, isPlaying = preview.isPlaying, onToggle = viewModel::togglePlay, onSeek = viewModel::seek)
        FrameStepRow(positionMs = positionMs, enabled = project.clips.isNotEmpty(), onStep = viewModel::stepFrame)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { zoom-- }, enabled = zoom > 0) { Text("Zoom out") }
            TextButton(onClick = { zoom++ }, enabled = zoom < ZOOM_STEPS.lastIndex) { Text("Zoom in") }
            Box(modifier = Modifier.weight(1f))
            ShapeChoice(shape = project.video.shape, onShape = viewModel::setShape)
        }

        TimelineStrip(
            project = project,
            positionMs = positionMs,
            selectedClipId = ui.selectedClipId,
            missingSources = ui.missingSources,
            pxPerSecond = pxPerSecond,
            still = viewModel::still,
            onTap = { clipId, timelineMs ->
                viewModel.select(clipId)
                viewModel.seek(timelineMs)
            },
        )

        if (ui.missingSources.isNotEmpty()) {
            Note(
                "The file of a clip outlined in red can no longer be found; it may have been moved, renamed or deleted. " +
                    "Select the clip and choose Replace file, or remove it. The project cannot be exported until then.",
                error = true,
            )
        }
        if (ui.recovered) {
            Note("The last save of this project was damaged, so the save before it was opened. Check that the clips are as you left them.", error = true)
        }

        val close = { onPanel(ClipPanel.NONE) }
        when (if (selected == null) ClipPanel.NONE else panel) {
            ClipPanel.TRIM -> TrimPanel(
                clip = selected!!,
                onTrim = { from, to, showEnd -> viewModel.trim(selected.id, from, to, showEnd) },
                onDone = close,
            )
            ClipPanel.SOUND -> SoundPanel(
                clip = selected!!,
                onVolume = { viewModel.setVolume(selected.id, it) },
                onFades = { fadeIn, fadeOut -> viewModel.setFades(selected.id, fadeIn, fadeOut) },
                onDone = close,
            )
            ClipPanel.SPEED -> SpeedPanel(clip = selected!!, onSpeed = { viewModel.setSpeed(selected.id, it) }, onDone = close)
            ClipPanel.PICTURE -> PicturePanel(
                clip = selected!!,
                onTurn = { viewModel.turn(selected.id, it) },
                onFlip = { viewModel.flip(selected.id, it) },
                onCrop = { viewModel.setCrop(selected.id, it) },
                onReset = { viewModel.resetLook(selected.id) },
                onDone = close,
            )
            ClipPanel.TRANSITION -> TransitionPanel(
                clip = selected!!,
                isLast = project.clips.lastOrNull()?.id == selected.id,
                onTransition = { kind, lengthMs -> viewModel.setTransition(selected.id, kind, lengthMs) },
                onDone = close,
            )
            ClipPanel.TEXT -> TextPanel(
                clip = selected!!,
                onAdd = { words -> viewModel.addText(selected.id, words) },
                onChange = { textId, change -> viewModel.changeText(selected.id, textId, change) },
                onRemove = { textId -> viewModel.removeText(selected.id, textId) },
                onDone = close,
            )
            ClipPanel.NONE -> ClipTools(
                selected = selected,
                missing = selected != null && selected.sourceUri in ui.missingSources,
                adding = ui.adding,
                viewModel = viewModel,
                onPanel = onPanel,
                onAddFromLibrary = onAddFromLibrary,
                onAddFiles = onAddFiles,
            )
        }
        // Below whichever tools are open: which clip they act on and what has been done to it,
        // in words, because the picture alone does not say that a clip is quieter or faster.
        if (selected == null) {
            Note("Tap a clip to select it. Split cuts the clip under the playhead in two.", error = false)
        } else {
            val size = if (selected.width > 0 && selected.height > 0) " · ${selected.width} × ${selected.height}" else ""
            val changes = ClipLook.summary(selected).let { if (it.isEmpty()) "" else " · $it" }
            Note("${selected.sourceName.ifEmpty { "Unnamed video" }} · ${precise(selected.startMs)} to ${precise(selected.endMs)}$size$changes", error = false)
        }
    }
}

@Composable
private fun Transport(project: Project, positionMs: Long, isPlaying: Boolean, onToggle: () -> Unit, onSeek: (Long) -> Unit) {
    val total = project.durationMs
    // While the thumb is held it follows the finger, not the player catching up behind it.
    var held by remember { mutableStateOf<Float?>(null) }
    val shown = held ?: positionMs.toFloat()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrifterIconButton(
            icon = if (isPlaying) DrifterIcons.Pause else DrifterIcons.Play,
            description = if (isPlaying) "Pause" else "Play",
            onClick = onToggle,
            enabled = project.clips.isNotEmpty(),
        )
        Slider(
            value = shown.coerceIn(0f, total.toFloat().coerceAtLeast(1f)),
            onValueChange = { value ->
                // Near a join between clips the thumb settles on the join.
                val snapped = Timeline.snap(project, value.toLong(), (total / 100).coerceIn(50, 500))
                held = snapped.toFloat()
                onSeek(snapped)
            },
            onValueChangeFinished = { held = null },
            valueRange = 0f..total.toFloat().coerceAtLeast(1f),
            enabled = project.clips.isNotEmpty(),
            modifier = Modifier.weight(1f).semantics {
                contentDescription = "Position in the project"
                stateDescription = "${TimeFormat.duration(shown.toLong())} of ${TimeFormat.duration(total)}"
            },
        )
        Text(
            text = "${TimeFormat.duration(shown.toLong())} / ${TimeFormat.duration(total)}",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = Spacing.sm),
        )
    }
}

@Composable
private fun ShapeChoice(shape: CanvasShape, onShape: (CanvasShape) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(if (shape == CanvasShape.ORIGINAL) "Shape: first clip's" else "Shape: ${shape.label}") },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CanvasShape.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(if (option == shape) "${option.label} (chosen)" else option.label) },
                    onClick = {
                        open = false
                        onShape(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun ClipTools(
    selected: Clip?,
    missing: Boolean,
    adding: Boolean,
    viewModel: VideoEditorViewModel,
    onPanel: (ClipPanel) -> Unit,
    onAddFromLibrary: () -> Unit,
    onAddFiles: () -> Unit,
) {
    var addMenu by remember { mutableStateOf(false) }
    val replace = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && selected != null) viewModel.replaceSource(selected.id, uri)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box {
            FilledTonalButton(onClick = { addMenu = true }, enabled = !adding) { Text(if (adding) "Adding…" else "Add clips") }
            DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                DropdownMenuItem(
                    text = { Text("From your videos") },
                    onClick = {
                        addMenu = false
                        onAddFromLibrary()
                    },
                )
                DropdownMenuItem(
                    text = { Text("From files") },
                    onClick = {
                        addMenu = false
                        onAddFiles()
                    },
                )
            }
        }
        if (selected != null) {
            if (missing) FilledTonalButton(onClick = { replace.launch(arrayOf("video/*")) }) { Text("Replace file") }
            TextButton(onClick = viewModel::splitAtPlayhead, enabled = !missing) { Text("Split") }
            TextButton(onClick = { onPanel(ClipPanel.TRIM) }, enabled = !missing) { Text("Trim") }
            TextButton(onClick = { onPanel(ClipPanel.SPEED) }) { Text("Speed") }
            TextButton(onClick = { onPanel(ClipPanel.SOUND) }) { Text("Sound") }
            TextButton(onClick = { onPanel(ClipPanel.PICTURE) }) { Text("Picture") }
            TextButton(onClick = { onPanel(ClipPanel.TRANSITION) }) { Text("Transition") }
            TextButton(onClick = { onPanel(ClipPanel.TEXT) }) { Text("Text") }
            TextButton(onClick = { viewModel.toggleMute(selected.id) }) { Text(if (selected.muted) "Unmute" else "Mute") }
            TextButton(onClick = { viewModel.duplicate(selected.id) }) { Text("Duplicate") }
            TextButton(onClick = { viewModel.move(selected.id, -1) }) { Text("Move earlier") }
            TextButton(onClick = { viewModel.move(selected.id, 1) }) { Text("Move later") }
            TextButton(onClick = { viewModel.remove(selected.id) }) { Text("Remove") }
        }
    }
}

/** The part of its source a clip uses: a two-thumb slider, with buttons for exact steps. */
@Composable
private fun TrimPanel(clip: Clip, onTrim: (Long, Long, Boolean) -> Unit, onDone: () -> Unit) {
    val source = clip.sourceDurationMs.coerceAtLeast(1).toFloat()
    // While a thumb is held the slider follows the finger; the edit is made once, on release.
    var dragging by remember(clip.id, clip.startMs, clip.endMs) { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    val shown = dragging ?: (clip.startMs.toFloat()..clip.endMs.toFloat())
    val from = shown.start.toLong()
    val to = shown.endInclusive.toLong()
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        RangeSlider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { range ->
                    // The preview then shows whichever edge was moved.
                    val endMoved = range.endInclusive.toLong() != clip.endMs && range.start.toLong() == clip.startMs
                    onTrim(range.start.toLong(), range.endInclusive.toLong(), endMoved)
                }
                dragging = null
            },
            valueRange = 0f..source,
            modifier = Modifier.semantics {
                contentDescription = "Part of the video this clip uses"
                stateDescription = "From ${precise(from)} to ${precise(to)}"
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text("Start ${precise(from)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = Spacing.sm))
            Nudge("−1 s") { onTrim(clip.startMs - 1000, clip.endMs, false) }
            Nudge("−0.1 s") { onTrim(clip.startMs - 100, clip.endMs, false) }
            Nudge("+0.1 s") { onTrim(clip.startMs + 100, clip.endMs, false) }
            Nudge("+1 s") { onTrim(clip.startMs + 1000, clip.endMs, false) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text("End ${precise(to)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = Spacing.sm))
            Nudge("−1 s") { onTrim(clip.startMs, clip.endMs - 1000, true) }
            Nudge("−0.1 s") { onTrim(clip.startMs, clip.endMs - 100, true) }
            Nudge("+0.1 s") { onTrim(clip.startMs, clip.endMs + 100, true) }
            Nudge("+1 s") { onTrim(clip.startMs, clip.endMs + 1000, true) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Length ${precise(to - from)} of ${precise(clip.sourceDurationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = onDone) { Text("Done") }
        }
    }
}

@Composable
private fun Nudge(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label) }
}

@Composable
internal fun Note(text: String, error: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
}

/** A time with tenths of a second, for trimming: 1:05.3. */
internal fun precise(ms: Long): String {
    val tenths = (ms.coerceAtLeast(0) + 50) / 100
    val minutes = tenths / 600
    val seconds = (tenths / 10) % 60
    return String.format(Locale.ROOT, "%d:%02d.%d", minutes, seconds, tenths % 10)
}
