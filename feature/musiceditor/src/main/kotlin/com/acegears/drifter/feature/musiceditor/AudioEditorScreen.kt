package com.acegears.drifter.feature.musiceditor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val MIN_WINDOW_FRAMES = 512L

/** Minutes, seconds and tenths: fine enough to place a cut by. */
private fun timecode(frames: Long, sampleRate: Int): String {
    val tenths = if (sampleRate <= 0) 0 else frames * 10 / sampleRate
    return "${TimeFormat.duration(tenths * 100)}.${tenths % 10}"
}

/**
 * The Music Editor's workspace: the waveform, a selection, preview playback and the editing
 * tools. Everything done here changes the project only; the sound file is never written.
 */
@Composable
fun AudioEditorScreen(onClose: () -> Unit, onExportStarted: () -> Unit, onMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val viewModel: AudioEditorViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val position by viewModel.position.collectAsStateWithLifecycle()
    val currentOnMessage by rememberUpdatedState(onMessage)
    val currentOnClose by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    // Before Android 10 an app cannot add to the Music folder by itself, so the user picks the place.
    var pending by remember { mutableStateOf<Triple<String, AudioFormat, Int>?>(null) }
    val finishExport: (android.net.Uri?) -> Unit = { destination ->
        val request = pending
        pending = null
        if (request != null && (destination != null || viewModel.canExportToMusicFolder)) {
            scope.launch { if (viewModel.export(request.first, request.second, request.third, destination)) onExportStarted() }
        }
    }
    val saveM4a = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.M4A.mimeType)) { finishExport(it) }
    val saveWav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.WAV.mimeType)) { finishExport(it) }
    var volumeDialog by remember { mutableStateOf(false) }
    var silenceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.messages.collect { currentOnMessage(it) } }
    // Leaving stops the preview and writes any save still waiting.
    DisposableEffect(Unit) { onDispose { viewModel.close() } }
    // Nothing to edit, for example after Android restarted the app.
    LaunchedEffect(ui.project, ui.loading, ui.problem) {
        if (ui.project == null && !ui.loading && ui.problem == null) currentOnClose()
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text(ui.project?.name ?: "Music Editor", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    TextButton(onClick = viewModel::undo, enabled = ui.canUndo) { Text("Undo") }
                    TextButton(onClick = viewModel::redo, enabled = ui.canRedo) { Text("Redo") }
                    TextButton(onClick = { exporting = true }, enabled = ui.edit != null) { Text("Export") }
                },
            )
            val edit = ui.edit
            val peaks = ui.peaks
            when {
                ui.loading -> Column(modifier = Modifier.fillMaxSize().padding(Spacing.xl), verticalArrangement = Arrangement.Center) {
                    Text("Opening the sound for editing", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "It is decoded once into working storage. The original file is not changed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Spacing.sm),
                    )
                    LinearProgressIndicator(progress = { ui.loadProgress }, modifier = Modifier.fillMaxWidth())
                }
                edit == null || peaks == null -> MessagePanel(
                    icon = DrifterIcons.ModeMusicEdit,
                    title = "This sound cannot be edited",
                    body = ui.problem ?: "Nothing is open.",
                )
                else -> Workspace(
                    viewModel = viewModel,
                    ui = ui,
                    edit = edit,
                    isPlaying = isPlaying,
                    position = position,
                    onVolume = { volumeDialog = true },
                    onInsertSilence = { silenceDialog = true },
                )
            }
        }
    }

    val project = ui.project
    if (exporting && project != null) {
        ExportDialog(
            suggestedName = FileNames.sanitize(project.name),
            estimate = { format, bitrate -> ExportPlan.estimateBytes(project.copy(audio = project.audio.copy(format = format, bitrateKbps = bitrate))) },
            toMusicFolder = viewModel.canExportToMusicFolder,
            onDismiss = { exporting = false },
            onExport = { name, format, bitrate ->
                exporting = false
                pending = Triple(name, format, bitrate)
                when {
                    viewModel.canExportToMusicFolder -> finishExport(null)
                    format == AudioFormat.WAV -> saveWav.launch("$name.${format.extension}")
                    else -> saveM4a.launch("$name.${format.extension}")
                }
            },
        )
    }
    if (volumeDialog) {
        AmountDialog(
            title = if (ui.hasSelection) "Volume of the selection" else "Volume of everything",
            range = -24f..24f,
            initial = 0f,
            label = { value -> if (value == 0f) "No change" else "%+.1f dB".format(Locale.US, value) },
            onDismiss = { volumeDialog = false },
            onConfirm = { value ->
                volumeDialog = false
                viewModel.changeVolume(value)
            },
        )
    }
    if (silenceDialog) {
        AmountDialog(
            title = "Insert silence at the playhead",
            range = 0.1f..10f,
            initial = 1f,
            label = { value -> "%.1f seconds".format(Locale.US, value) },
            onDismiss = { silenceDialog = false },
            onConfirm = { value ->
                silenceDialog = false
                viewModel.insertSilence(value)
            },
        )
    }
}

@Composable
private fun Workspace(
    viewModel: AudioEditorViewModel,
    ui: AudioEditorUi,
    edit: AudioEdit,
    isPlaying: Boolean,
    position: Long,
    onVolume: () -> Unit,
    onInsertSilence: () -> Unit,
) {
    val peaks = ui.peaks ?: return
    val total = edit.frames.coerceAtLeast(1)
    // The window on screen. It is kept inside the sound as the sound changes length.
    var windowStart by remember { mutableLongStateOf(0L) }
    var windowFrames by remember { mutableLongStateOf(total) }
    var showsAll by remember { mutableStateOf(true) }
    LaunchedEffect(total) {
        windowFrames = if (showsAll) total else windowFrames.coerceIn(minOf(MIN_WINDOW_FRAMES, total), total)
        windowStart = windowStart.coerceIn(0, total - windowFrames)
    }
    val frames = windowFrames.coerceIn(1, total)
    val start = windowStart.coerceIn(0, total - frames)
    val setWindow: (Long, Long) -> Unit = { newStart, newFrames ->
        val clamped = newFrames.coerceIn(minOf(MIN_WINDOW_FRAMES, total), total)
        windowFrames = clamped
        windowStart = newStart.coerceIn(0, total - clamped)
        showsAll = clamped == total
    }
    val zoomBy: (Float, Long) -> Unit = { factor, anchor ->
        val newFrames = (frames / factor).toLong()
        // Keep the frame under the fingers (or the middle) where it is on screen.
        val share = (anchor - start).toFloat() / frames
        setWindow(anchor - (newFrames.coerceIn(minOf(MIN_WINDOW_FRAMES, total), total) * share).toLong(), newFrames)
    }
    // Keep the playhead in view while playing.
    LaunchedEffect(position, isPlaying) {
        if (isPlaying && (position < start || position > start + frames)) setWindow(position - frames / 10, frames)
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        WaveformView(
            edit = edit,
            peaks = peaks,
            window = WaveformWindow(start, frames),
            selectionStart = ui.selectionStart,
            selectionEnd = ui.selectionEnd,
            playhead = position,
            handlers = WaveformHandlers(
                onTap = viewModel::seek,
                onSelect = viewModel::select,
                onTransform = { zoom, anchor, pan ->
                    if (zoom != 1f) zoomBy(zoom, anchor)
                    if (pan != 0L) setWindow(windowStart + pan, windowFrames)
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .padding(horizontal = Spacing.sm)
                .semantics {
                    contentDescription = "Waveform. Use the sliders below to move the playhead and the selection."
                },
        )
        if (frames < total) {
            Slider(
                value = start.toFloat(),
                onValueChange = { setWindow(it.toLong(), frames) },
                valueRange = 0f..(total - frames).toFloat(),
                modifier = Modifier.padding(horizontal = Spacing.lg).semantics { contentDescription = "Scroll the waveform" },
            )
        }
        Row(modifier = Modifier.padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${timecode(position, edit.sampleRate)} / ${timecode(total, edit.sampleRate)}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { zoomBy(0.5f, start + frames / 2) }, enabled = frames < total) { Text("Zoom out") }
            TextButton(onClick = { zoomBy(2f, start + frames / 2) }, enabled = frames > MIN_WINDOW_FRAMES) { Text("Zoom in") }
        }
        Slider(
            value = position.toFloat().coerceIn(0f, total.toFloat()),
            onValueChange = { viewModel.seek(it.toLong()) },
            valueRange = 0f..total.toFloat(),
            modifier = Modifier.padding(horizontal = Spacing.lg).semantics {
                contentDescription = "Playhead"
                stateDescription = timecode(position, edit.sampleRate)
            },
        )
        val selectionText = if (ui.hasSelection) {
            "Selected ${timecode(ui.selectionStart, edit.sampleRate)} to ${timecode(ui.selectionEnd, edit.sampleRate)} " +
                "(${timecode(ui.selectionEnd - ui.selectionStart, edit.sampleRate)})"
        } else {
            "Nothing selected. Drag on the waveform, or use this slider."
        }
        Text(selectionText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Spacing.lg))
        RangeSlider(
            value = ui.selectionStart.toFloat()..ui.selectionEnd.toFloat().coerceAtLeast(ui.selectionStart.toFloat()),
            onValueChange = { viewModel.select(it.start.toLong(), it.endInclusive.toLong()) },
            valueRange = 0f..total.toFloat(),
            modifier = Modifier.padding(horizontal = Spacing.lg).semantics {
                contentDescription = "Selection"
                stateDescription = selectionText
            },
        )
        ToolRow {
            FilledTonalButton(onClick = viewModel::togglePlay) { Text(if (isPlaying) "Pause" else if (ui.hasSelection) "Play selection" else "Play") }
            FilterChip(selected = ui.loop, onClick = { viewModel.setLoop(!ui.loop) }, label = { Text(if (ui.loop) "Loop on" else "Loop off") })
            OutlinedButton(onClick = viewModel::selectAll) { Text("Select all") }
            OutlinedButton(onClick = viewModel::clearSelection, enabled = ui.hasSelection) { Text("Select none") }
        }
        ui.busy?.let { Text("$it…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Spacing.lg)) }

        ToolTitle("Cut and arrange")
        ToolRow {
            Tool("Trim to selection", ui.hasSelection, viewModel::trimToSelection)
            Tool("Cut out", ui.hasSelection, viewModel::cutSelection)
            Tool("Silence", ui.hasSelection, viewModel::silenceSelection)
            Tool("Duplicate", ui.hasSelection, viewModel::duplicateSelection)
            Tool("Copy", ui.hasSelection, viewModel::copySelection)
            Tool("Paste at playhead", ui.clipboardFrames > 0, viewModel::paste)
            Tool("Insert silence", true, onInsertSilence)
        }
        ToolTitle(if (ui.hasSelection) "Loudness and direction of the selection" else "Loudness and direction of everything")
        ToolRow {
            Tool("Louder", true) { viewModel.changeVolume(3f) }
            Tool("Quieter", true) { viewModel.changeVolume(-3f) }
            Tool("Volume", true, onVolume)
            Tool("Normalize", ui.busy == null, viewModel::normalize)
            Tool("Fade in", true, viewModel::fadeIn)
            Tool("Fade out", true, viewModel::fadeOut)
            Tool("Reverse", true, viewModel::reverse)
        }
        Text(
            "Edits are saved automatically and never change the original file. Export makes a new file.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(Spacing.lg),
        )
    }
}

@Composable
private fun ToolTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md),
    )
}

/** A row of tools that scrolls sideways when it does not fit. */
@Composable
private fun ToolRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Tool(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled) { Text(label, maxLines = 1) }
}

/** Asks for one number with a slider, such as a volume change in decibels. */
@Composable
private fun AmountDialog(
    title: String,
    range: ClosedFloatingPointRange<Float>,
    initial: Float,
    label: (Float) -> String,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var value by remember { mutableFloatStateOf(initial) }
    // Tenths, so the number shown is the number applied.
    val shown = (value * 10).roundToInt() / 10f
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(label(shown), style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = range,
                    modifier = Modifier.semantics {
                        contentDescription = title
                        stateDescription = label(shown)
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(shown) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ExportDialog(
    suggestedName: String,
    estimate: (AudioFormat, Int) -> Long,
    toMusicFolder: Boolean,
    onDismiss: () -> Unit,
    onExport: (String, AudioFormat, Int) -> Unit,
) {
    var name by remember { mutableStateOf(suggestedName) }
    var format by remember { mutableStateOf(AudioFormat.M4A) }
    var bitrate by remember { mutableStateOf(192) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export the edited sound") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text("File name") },
                    suffix = { Text(".${format.extension}") },
                    singleLine = true,
                )
                AudioFormat.entries.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(selected = option == format, role = Role.RadioButton) { format = option },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        RadioButton(selected = option == format, onClick = null)
                        Text(option.label)
                    }
                }
                if (format == AudioFormat.M4A) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ExportPlan.AUDIO_BITRATES_KBPS.forEach { option ->
                            FilterChip(selected = option == bitrate, onClick = { bitrate = option }, label = { Text("$option kbit/s") })
                        }
                    }
                }
                val size = estimate(format, bitrate)
                Text(
                    text = "About ${VideoLabels.size(size)}. " +
                        if (toMusicFolder) "Saved as a new file in Music/Drifter." else "You will be asked where to save the new file.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onExport(name, format, bitrate) }, enabled = name.isNotBlank()) { Text("Export") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
