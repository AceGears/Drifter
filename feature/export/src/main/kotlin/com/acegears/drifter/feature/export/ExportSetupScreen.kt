package com.acegears.drifter.feature.export

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.CanvasShape
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.ExportQuality
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoCodec
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.RangeSlider
import com.acegears.drifter.core.designsystem.Spacing
import kotlinx.coroutines.launch

/**
 * Sets up and starts one export from a video: the part to use, video or sound only, size,
 * codec, quality, name and where to save. Changes are saved automatically as a project, so
 * the screen can be left and the work continued later from the exports list.
 */
@Composable
fun ExportSetupScreen(onClose: () -> Unit, onExportStarted: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: ExportSetupViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saveElsewhere by rememberSaveable { mutableStateOf(false) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }

    // Nothing to set up, for example after Android restarted the app: there is nothing to show.
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(ui.project, ui.problem, ui.loading) {
        if (ui.project == null && ui.problem == null && !ui.loading) currentOnClose()
    }

    // Leaving the screen writes any save that was still waiting.
    DisposableEffect(Unit) { onDispose { viewModel.flush() } }

    val project = ui.project
    val audioOnly = project?.output == ExportOutput.AUDIO_ONLY
    val extension = if (audioOnly) "m4a" else "mp4"

    val start: (android.net.Uri?) -> Unit = { destination ->
        scope.launch { if (viewModel.export(destination)) onExportStarted() }
    }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (audioOnly) "audio/mp4" else "video/mp4"),
    ) { uri -> if (uri != null) start(uri) }
    val begin = {
        if (saveElsewhere || !ui.hasDefaultLocation) createDocument.launch("${ui.fileName}.$extension") else start(null)
    }
    // Asked once, when the first export is started, and the export goes ahead either way:
    // without the permission it still runs, only without a visible progress notification.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    val relink = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.relink(uri)
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Export") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    TextButton(onClick = viewModel::undo, enabled = ui.canUndo) { Text("Undo") }
                    TextButton(onClick = viewModel::redo, enabled = ui.canRedo) { Text("Redo") }
                },
            )
            val clip = project?.clips?.firstOrNull()
            if (project == null || clip == null) {
                MessagePanel(
                    icon = DrifterIcons.ModeVideoEdit,
                    title = if (ui.problem != null) "This project cannot be opened" else "Opening…",
                    body = ui.problem ?: "Reading the project.",
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = Spacing.lg),
                ) {
                    val single = project.clips.size == 1
                    SourceSection(project = project, ui = ui, onRelink = { relink.launch(arrayOf("video/*")) })
                    if (single) {
                        Section("Use this part")
                        TrimControl(clip = clip, onTrim = { from, to -> viewModel.edit { ProjectEditor.trimClip(it, clip.id, from, to) } })
                    }

                    Section("Export as")
                    ChoiceRow("Video with its sound", !audioOnly) { viewModel.edit { it.copy(output = ExportOutput.VIDEO) } }
                    ChoiceRow("Sound only (M4A)", audioOnly) { viewModel.edit { it.copy(output = ExportOutput.AUDIO_ONLY) } }

                    if (!audioOnly) VideoSettings(project = project, h265Available = ui.h265Available, onEdit = viewModel::edit)
                    if (audioOnly || project.video.includeAudio) {
                        ChipRow(
                            title = "Sound quality",
                            options = ExportPlan.AUDIO_BITRATES_KBPS,
                            selected = project.audio.bitrateKbps,
                            label = { "$it kbit/s" },
                            onSelect = { picked -> viewModel.edit { it.copy(audio = it.audio.copy(bitrateKbps = picked)) } },
                        )
                    }

                    Section("Save as")
                    OutlinedTextField(
                        value = ui.fileName,
                        onValueChange = viewModel::setFileName,
                        label = { Text("File name") },
                        suffix = { Text(".$extension") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                    )
                    if (ui.hasDefaultLocation) {
                        val folder = if (audioOnly) ui.defaultFolder.replaceBefore('/', "Music") else ui.defaultFolder
                        ChoiceRow("In $folder on this phone", !saveElsewhere) { saveElsewhere = false }
                        ChoiceRow("Choose a place when exporting", saveElsewhere) { saveElsewhere = true }
                    } else {
                        Note("You will be asked where to save the file.")
                    }
                    Note(
                        "About ${VideoLabels.size(ExportPlan.estimateBytes(project))} for ${TimeFormat.duration(project.durationMs)}. " +
                            "A rough figure: the real size depends on the picture. " +
                            "A new file is always made; the original is never changed, and nothing is added to the picture.",
                    )
                    // The field keeps what is typed (spaces included); the project gets the tidied name.
                    var nameText by remember(project.id) { mutableStateOf(project.name) }
                    LaunchedEffect(project.name) { if (nameText.trim() != project.name) nameText = project.name }
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { typed ->
                            nameText = typed.take(80)
                            viewModel.rename(nameText)
                        },
                        label = { Text("Project name") },
                        supportingText = { Text("Saved automatically. Continue it later from Exports and projects.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    )
                }
                Button(
                    onClick = {
                        val needsAsking = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        if (needsAsking) {
                            askedForNotifications = true
                            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            begin()
                        }
                    },
                    enabled = project.isExportable && !ui.sourceMissing && ui.fileName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                ) { Text("Export") }
            }
        }
    }
}

@Composable
private fun SourceSection(project: Project, ui: ExportSetupUi, onRelink: () -> Unit) {
    val clip = project.clips.singleOrNull()
    Section("From")
    Column(modifier = Modifier.padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = if (clip != null) clip.sourceName.ifEmpty { "Unnamed video" } else "${project.clips.size} clips joined in order",
            style = MaterialTheme.typography.bodyLarge,
        )
        val details = if (clip != null) {
            listOfNotNull(
                TimeFormat.duration(clip.sourceDurationMs),
                if (clip.width > 0 && clip.height > 0) "${clip.width} × ${clip.height}" else null,
            ).joinToString(" · ")
        } else {
            "${TimeFormat.duration(project.durationMs)} in all. The clips are arranged in the Video Editor."
        }
        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ui.recovered) {
            Text(
                "The last save of this project was damaged, so the save before it was opened. Check the settings below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (ui.sourceMissing && clip != null) {
            Text(
                "This video can no longer be found. It may have been moved, renamed or deleted. " +
                    "The project is intact: choose the file again to continue.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            FilledTonalButton(onClick = onRelink) { Text("Choose the file again") }
        } else if (ui.sourceMissing) {
            Text(
                "The video of at least one clip can no longer be found. Open the project in the Video Editor " +
                    "to replace or remove that clip; it cannot be exported until then.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The part of the source to keep: a two-thumb slider, with one-second buttons for fine steps. */
@Composable
private fun TrimControl(clip: Clip, onTrim: (Long, Long) -> Unit) {
    val source = clip.sourceDurationMs.coerceAtLeast(1).toFloat()
    // While a thumb is held the slider follows the finger; the edit is made once, on release.
    var dragging by remember(clip.startMs, clip.endMs) { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    val shown = dragging ?: (clip.startMs.toFloat()..clip.endMs.toFloat())
    val from = shown.start.toLong()
    val to = shown.endInclusive.toLong()
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        RangeSlider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onTrim(it.start.toLong(), it.endInclusive.toLong()) }
                dragging = null
            },
            valueRange = 0f..source,
            modifier = Modifier.semantics {
                contentDescription = "Part of the video to use"
                stateDescription = "From ${TimeFormat.duration(from)} to ${TimeFormat.duration(to)}"
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("From ${TimeFormat.duration(from)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onTrim(clip.startMs - 1000, clip.endMs) }) { Text("−1 s") }
            TextButton(onClick = { onTrim(clip.startMs + 1000, clip.endMs) }) { Text("+1 s") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("To ${TimeFormat.duration(to)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onTrim(clip.startMs, clip.endMs - 1000) }) { Text("−1 s") }
            TextButton(onClick = { onTrim(clip.startMs, clip.endMs + 1000) }) { Text("+1 s") }
        }
        Text(
            "Length ${TimeFormat.duration(to - from)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VideoSettings(project: Project, h265Available: Boolean, onEdit: ((Project) -> Project) -> Unit) {
    val several = project.clips.size > 1
    ChipRow(
        title = "Picture shape",
        options = CanvasShape.entries,
        selected = project.video.shape,
        label = { if (it == CanvasShape.ORIGINAL && !several) "Same as the video" else it.label },
        onSelect = { picked -> onEdit { it.copy(video = it.video.copy(shape = picked)) } },
    )
    val canvas = ExportPlan.canvas(project)
    if (canvas != null) {
        Note(
            "${canvas.width} × ${canvas.height}. A clip of another shape is fitted inside whole, with black bars beside or above it; " +
                "nothing is cropped or stretched." + if (several) " Very bright (HDR) video is brought to the standard range." else "",
        )
    }
    val sizes = ExportPlan.shortSides(project)
    if (sizes.size > 1) {
        ChipRow(
            title = "Picture size",
            options = sizes,
            selected = project.video.shortSide.takeIf { it in sizes } ?: 0,
            label = { if (it == 0 && several) "As large as the largest clip" else ExportPlan.shortSideLabel(it) },
            onSelect = { picked -> onEdit { it.copy(video = it.video.copy(shortSide = picked)) } },
        )
    }
    ChipRow(
        title = "Format",
        options = if (h265Available) VideoCodec.entries else listOf(VideoCodec.H264),
        selected = if (h265Available) project.video.codec else VideoCodec.H264,
        label = { it.label },
        onSelect = { picked -> onEdit { it.copy(video = it.video.copy(codec = picked)) } },
    )
    ChipRow(
        title = "Quality",
        options = ExportQuality.entries,
        selected = project.video.quality,
        label = { it.label },
        onSelect = { picked -> onEdit { it.copy(video = it.video.copy(quality = picked)) } },
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = project.video.includeAudio,
                role = Role.Switch,
                onValueChange = { on -> onEdit { it.copy(video = it.video.copy(includeAudio = on)) } },
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Keep the sound", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = project.video.includeAudio, onCheckedChange = null)
    }
}

@Composable
private fun Section(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.sm),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = Spacing.touchTarget)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun <T> ChipRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.padding(vertical = Spacing.xs)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = Spacing.lg))
        LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(options) { option ->
                FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
            }
        }
    }
}
