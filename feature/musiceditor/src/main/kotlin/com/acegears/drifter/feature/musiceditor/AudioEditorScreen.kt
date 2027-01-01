package com.acegears.drifter.feature.musiceditor

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.EditTone
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.SoundSpeed
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.UnderTrack
import com.acegears.drifter.core.common.UnderTracks
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.RangeSlider
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.dsp.EffectSettings
import java.util.Locale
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
    val currentOnExportStarted by rememberUpdatedState(onExportStarted)
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    // Before Android 10 an app cannot add to the Music folder by itself, so the user picks the place.
    var pending by remember { mutableStateOf<ExportChoice?>(null) }
    val finishExport: (android.net.Uri?) -> Unit = { destination ->
        val request = pending
        pending = null
        if (request != null && (destination != null || viewModel.canExportToMusicFolder)) {
            viewModel.export(request.name, request.format, request.bitrateKbps, request.tags, destination) { currentOnExportStarted() }
        }
    }
    val saveM4a = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.M4A.mimeType)) { finishExport(it) }
    val saveWav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.WAV.mimeType)) { finishExport(it) }
    val saveMp3 = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.MP3.mimeType)) { finishExport(it) }
    val saveFlac = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AudioFormat.FLAC.mimeType)) { finishExport(it) }
    // Joining another sound: chosen from the library's list, shown in the editor's place, or as a file.
    val home: MusicEditorHomeViewModel = viewModel()
    var picking by remember { mutableStateOf(Picking.NOTHING) }
    val shown = remember { ShownPart() }
    val addFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.addSource(uri.toString(), home.adopt(uri)) }
    }
    val underFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.addUnder(uri.toString(), home.adopt(uri)) }
    }
    // A file the project was made from that has gone, been moved or changed: chosen again as a file.
    val relinkFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.relink(uri.toString(), home.adopt(uri)) }
    }
    // A cover picture for the exported files: chosen as a file, read once, never changed.
    val coverFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.setCover(uri.toString())
    }
    val cover by viewModel.cover.collectAsStateWithLifecycle()
    BackHandler(enabled = picking != Picking.NOTHING) { picking = Picking.NOTHING }
    var underLevelDialog by remember { mutableStateOf(false) }
    var volumeDialog by remember { mutableStateOf(false) }
    var silenceDialog by remember { mutableStateOf(false) }
    var tempoDialog by remember { mutableStateOf(false) }
    var pitchDialog by remember { mutableStateOf(false) }
    var toneDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.messages.collect { currentOnMessage(it) } }
    // Leaving stops the preview and writes any save still waiting.
    DisposableEffect(Unit) { onDispose { viewModel.close() } }
    // Nothing to edit, for example after Android restarted the app.
    LaunchedEffect(ui.project, ui.loading, ui.problem) {
        if (ui.project == null && !ui.loading && ui.problem == null) currentOnClose()
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        if (picking != Picking.NOTHING) {
            LibraryPicker(
                viewModel = home,
                onBack = { picking = Picking.NOTHING },
                onPick = { track ->
                    val name = track.fileName.ifEmpty { track.title }
                    if (picking == Picking.TO_JOIN) viewModel.addSource(track.uri, name) else viewModel.addUnder(track.uri, name)
                    picking = Picking.NOTHING
                },
                modifier = Modifier.navigationBarsPadding(),
            )
            return@Surface
        }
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
                edit == null || peaks == null -> {
                    val missing = ui.missing
                    MessagePanel(
                        icon = DrifterIcons.ModeMusicEdit,
                        title = if (missing == null) "This sound cannot be edited" else "A sound of this project cannot be used",
                        body = if (missing == null) {
                            ui.problem ?: "Nothing is open."
                        } else {
                            // The file is only read; the project keeps its cuts and takes the file chosen if it is the same sound.
                            "${ui.problem.orEmpty()}\n\nThe project was made from ${AudioSources.wanted(missing)}. If that file " +
                                "has been moved or renamed, choose it again: the project keeps its edits. The file is not changed."
                        },
                        actions = {
                            if (missing != null) Button(onClick = { relinkFile.launch(arrayOf("audio/*")) }) { Text("Choose the file again") }
                        },
                    )
                }
                else -> Workspace(
                    viewModel = viewModel,
                    ui = ui,
                    edit = edit,
                    isPlaying = isPlaying,
                    position = position,
                    shown = shown,
                    onVolume = { volumeDialog = true },
                    onInsertSilence = { silenceDialog = true },
                    onTempo = { tempoDialog = true },
                    onPitch = { pitchDialog = true },
                    onTone = { toneDialog = true },
                    onAddFromLibrary = { picking = Picking.TO_JOIN },
                    onAddFile = { addFile.launch(arrayOf("audio/*")) },
                    onUnderFromLibrary = { picking = Picking.TO_PUT_UNDER },
                    onUnderFile = { underFile.launch(arrayOf("audio/*")) },
                    onUnderLevel = { underLevelDialog = true },
                )
            }
        }
    }

    val project = ui.project
    if (exporting && project != null) {
        ExportDialog(
            suggestedName = FileNames.sanitize(project.name),
            estimate = { format, bitrate -> ExportPlan.estimateBytes(project.copy(audio = project.audio.copy(format = format, bitrateKbps = bitrate))) },
            refusal = { format -> ExportPlan.audioRefusal(project.copy(audio = project.audio.copy(format = format))) },
            // The title offered is the one kept from the last export, or else the project's name.
            details = if (project.audio.tags.isEmpty) SoundTags(title = project.name) else project.audio.tags,
            cover = cover,
            onChooseCover = { coverFile.launch(arrayOf("image/*")) },
            onRemoveCover = viewModel::removeCover,
            toMusicFolder = viewModel.canExportToMusicFolder,
            onDismiss = { exporting = false },
            onExport = { choice ->
                exporting = false
                pending = choice
                val name = choice.name
                val format = choice.format
                when {
                    viewModel.canExportToMusicFolder -> finishExport(null)
                    format == AudioFormat.WAV -> saveWav.launch("$name.${format.extension}")
                    format == AudioFormat.FLAC -> saveFlac.launch("$name.${format.extension}")
                    format == AudioFormat.MP3 -> saveMp3.launch("$name.${format.extension}")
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
    val current = ui.edit?.speed ?: SoundSpeed.PLAIN
    if (tempoDialog) {
        AmountDialog(
            title = "Tempo of the whole sound",
            range = SoundSpeed.MIN_TEMPO..SoundSpeed.MAX_TEMPO,
            initial = current.tempo,
            label = { value -> if (value == 1f) "As recorded" else "%.1f times as fast, at the same pitch".format(Locale.US, value) },
            onDismiss = { tempoDialog = false },
            onConfirm = { value ->
                tempoDialog = false
                viewModel.setTempo(value)
            },
        )
    }
    if (pitchDialog) {
        AmountDialog(
            title = "Pitch of the whole sound",
            range = -SoundSpeed.MAX_SEMITONES..SoundSpeed.MAX_SEMITONES,
            initial = current.semitones,
            label = { value -> if (value == 0f) "As recorded" else "%+.1f semitones, at the same tempo".format(Locale.US, value) },
            onDismiss = { pitchDialog = false },
            onConfirm = { value ->
                pitchDialog = false
                viewModel.setPitch(value)
            },
        )
    }
    val under = ui.edit?.under
    if (underLevelDialog && under != null) {
        AmountDialog(
            title = "Level of the sound under this one",
            range = 0f..UnderTrack.MAX_LEVEL * 100,
            initial = under.level * 100,
            label = { value -> "%.0f %%".format(Locale.US, value) },
            onDismiss = { underLevelDialog = false },
            onConfirm = { value ->
                underLevelDialog = false
                viewModel.changeUnder { it.copy(level = value / 100f) }
            },
        )
    }
    if (toneDialog) {
        ToneDialog(
            initial = ui.edit?.tone ?: EffectSettings(),
            onDismiss = { toneDialog = false },
            onConfirm = { tone ->
                toneDialog = false
                viewModel.setTone(tone)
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

/**
 * The part of the sound the waveform shows. Held above the workspace, so that it is still
 * there after the library's list was shown in the workspace's place.
 */
private class ShownPart {
    var start by mutableLongStateOf(0L)
    var frames by mutableLongStateOf(0L)
    var all by mutableStateOf(true)
}

@Composable
private fun Workspace(
    viewModel: AudioEditorViewModel,
    ui: AudioEditorUi,
    edit: AudioEdit,
    isPlaying: Boolean,
    position: Long,
    shown: ShownPart,
    onVolume: () -> Unit,
    onInsertSilence: () -> Unit,
    onTempo: () -> Unit,
    onPitch: () -> Unit,
    onTone: () -> Unit,
    onAddFromLibrary: () -> Unit,
    onAddFile: () -> Unit,
    onUnderFromLibrary: () -> Unit,
    onUnderFile: () -> Unit,
    onUnderLevel: () -> Unit,
) {
    val peaks = ui.peaks ?: return
    val total = edit.frames.coerceAtLeast(1)
    // The window on screen. It is kept inside the sound as the sound changes length.
    val frames = (if (shown.all) total else shown.frames).coerceIn(minOf(MIN_WINDOW_FRAMES, total), total)
    val start = shown.start.coerceIn(0, total - frames)
    val setWindow: (Long, Long) -> Unit = { newStart, newFrames ->
        val clamped = newFrames.coerceIn(minOf(MIN_WINDOW_FRAMES, total), total)
        shown.frames = clamped
        shown.start = newStart.coerceIn(0, total - clamped)
        shown.all = clamped == total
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
                    if (pan != 0L) setWindow(shown.start + pan, frames)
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
        // While the sound plays, the playhead is moved once, when the slider is let go: moving it
        // at every step of a drag would start the sound again at every step.
        var dragged by remember { mutableStateOf<Float?>(null) }
        val playheadAt = dragged?.toLong() ?: position
        Slider(
            value = playheadAt.toFloat().coerceIn(0f, total.toFloat()),
            onValueChange = { if (isPlaying) dragged = it else viewModel.seek(it.toLong()) },
            onValueChangeFinished = {
                dragged?.let { viewModel.seek(it.toLong()) }
                dragged = null
            },
            valueRange = 0f..total.toFloat(),
            modifier = Modifier.padding(horizontal = Spacing.lg).semantics {
                contentDescription = "Playhead"
                stateDescription = timecode(playheadAt, edit.sampleRate)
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
        PreviewLevel(viewModel)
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
            FilterChip(
                selected = edit.smoothCuts,
                onClick = { viewModel.setSmoothCuts(!edit.smoothCuts) },
                label = { Text(if (edit.smoothCuts) "Smooth cuts on" else "Smooth cuts off") },
            )
        }
        MarkerTools(viewModel = viewModel, edit = edit, position = position, refusal = ui.markerRefusal)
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
        ToolTitle("Tempo and pitch of the whole sound")
        ToolRow {
            Tool("Tempo", true, onTempo)
            Tool("Pitch", true, onPitch)
            Tool("As recorded", !edit.speed.isPlain, viewModel::resetSpeed)
        }
        if (!edit.speed.isPlain) {
            // Said in words, with the length it gives: the waveform above stays the sound's own.
            Text(
                speedInWords(edit),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }
        ToolTitle("Tone of the whole sound")
        ToolRow {
            Tool("Equalizer", true, onTone)
            Tool("Flat", edit.tone.enabled) { viewModel.setTone(EffectSettings()) }
        }
        EditTone.inWords(edit.tone)?.let { words ->
            Text(words, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Spacing.lg))
        }
        ToolTitle("Join another sound to the end")
        ToolRow {
            Tool("From your library", ui.busy == null, onAddFromLibrary)
            Tool("A sound file", ui.busy == null, onAddFile)
        }
        ui.project?.let { AudioSources.inWords(AudioSources.of(it), edit.sampleRate, edit.channels) }?.let { words ->
            Text(words, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Spacing.lg))
        }
        ToolTitle("A second sound under this one")
        val under = edit.under
        ToolRow {
            Tool("Under: from your library", ui.busy == null, onUnderFromLibrary)
            Tool("Under: a sound file", ui.busy == null, onUnderFile)
            if (under != null) {
                Tool("Level", true, onUnderLevel)
                Tool("Start at playhead", true) { viewModel.changeUnder { it.copy(startFrame = position) } }
                FilterChip(
                    selected = under.repeats,
                    onClick = { viewModel.changeUnder { it.copy(repeats = !it.repeats) } },
                    label = { Text(if (under.repeats) "Repeat on" else "Repeat off") },
                )
                FilterChip(
                    selected = under.fades,
                    onClick = { viewModel.changeUnder { it.copy(fades = !it.fades) } },
                    label = { Text(if (under.fades) "Fade ends on" else "Fade ends off") },
                )
                Tool("Remove", true, viewModel::removeUnder)
            }
        }
        UnderTracks.inWords(under, edit.sampleRate, edit.channels)?.let { words ->
            Text(words, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Spacing.lg))
        }
        Text(
            "Edits are saved automatically and never change the original file. Export makes a new file.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(Spacing.lg),
        )
    }
}

/** What the library's list, shown in the editor's place, is choosing a sound for. */
private enum class Picking { NOTHING, TO_JOIN, TO_PUT_UNDER }

/** "Plays 1.5 times as fast and 2 semitones higher: 0:20.0 long." */
private fun speedInWords(edit: AudioEdit): String {
    val speed = edit.speed
    val parts = ArrayList<String>()
    if (speed.tempo != 1f) parts += "%.1f times as fast".format(Locale.US, speed.tempo)
    if (speed.semitones > 0f) parts += "%.1f semitones higher".format(Locale.US, speed.semitones)
    if (speed.semitones < 0f) parts += "%.1f semitones lower".format(Locale.US, -speed.semitones)
    val tenths = (edit.outputDurationMs + 50) / 100
    return "Plays ${parts.joinToString(" and ")}: ${TimeFormat.duration(tenths * 100)}.${tenths % 10} long."
}

@Composable
internal fun ToolTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md),
    )
}

/** A row of tools that scrolls sideways when it does not fit. */
@Composable
internal fun ToolRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun Tool(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled) { Text(label, maxLines = 1) }
}
