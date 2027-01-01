package com.acegears.drifter.feature.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.ExportEta
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.ProjectPicture
import com.acegears.drifter.core.common.ProjectPictures
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.ProjectThumbnail
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.TextPromptDialog
import com.acegears.drifter.media.export.ExportJob
import com.acegears.drifter.media.export.ExportProgress
import com.acegears.drifter.media.export.ExportStatus
import com.acegears.drifter.media.export.ProjectEntry
import java.text.DateFormat
import java.util.Date

/**
 * Exports that are running, waiting or finished; the saved projects; and the space Drifter's
 * own editing files use. [onPlayVideo] opens an exported video in the video player.
 */
@Composable
fun ExportsScreen(
    onBack: () -> Unit,
    /** Continues a project; the flag says whether it belongs to the Music Editor. */
    onOpenProject: (id: String, musicEditor: Boolean) -> Unit,
    /** Continues a video project that is more than one clip to export: it opens in the Video Editor. */
    onOpenVideoProject: (id: String) -> Unit,
    onPlayVideo: (ExportJob) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ExportsViewModel = viewModel()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val currentOnMessage by rememberUpdatedState(onMessage)
    var renaming by remember { mutableStateOf<ProjectEntry?>(null) }
    var deleting by remember { mutableStateOf<ProjectEntry?>(null) }

    LaunchedEffect(viewModel) { viewModel.refresh() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { currentOnMessage(it) } }
    val anyActive = jobs.any { it.isActive }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Exports and projects") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
                item(key = "exports-header") { Header("Exports") }
                if (jobs.isEmpty()) {
                    item(key = "exports-empty") {
                        Note("Nothing has been exported yet. Export a video from its menu in the Video tab (\"Trim, convert or extract sound\"), or a sound from the Music Editor.")
                    }
                }
                items(jobs, key = { "job-${it.id}" }, contentType = { "job" }) { job ->
                    JobRow(
                        job = job,
                        progress = progress?.takeIf { it.jobId == job.id },
                        onCancel = { viewModel.cancel(job.id) },
                        onPlay = { if (job.isVideo) onPlayVideo(job) else viewModel.playAudio(job) },
                        onExportAgain = { viewModel.exportAgain(job.id) },
                        onRemove = { viewModel.removeFromHistory(job.id) },
                    )
                }

                item(key = "projects-header") { Header("Projects") }
                if (projects.isEmpty()) {
                    item(key = "projects-empty") {
                        Note("A project is saved automatically whenever you set up an export, so you can come back to it. None are saved yet.")
                    }
                }
                items(projects, key = { "project-${it.id}" }, contentType = { "project" }) { entry ->
                    ProjectRow(
                        entry = entry,
                        onOpen = {
                            val project = entry.project
                            when {
                                project?.audioEdit != null -> onOpenProject(entry.id, true)
                                project != null && project.kind == ProjectKind.VIDEO && project.clips.size != 1 -> onOpenVideoProject(entry.id)
                                else -> onOpenProject(entry.id, false)
                            }
                        },
                        onRename = { renaming = entry },
                        onDuplicate = { viewModel.duplicateProject(entry.id) },
                        onDelete = { deleting = entry },
                    )
                }

                item(key = "storage-header") { Header("Storage") }
                item(key = "storage") {
                    Column(modifier = Modifier.padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            "Projects: ${VideoLabels.size(storage.projectBytes)}. Working files: ${VideoLabels.size(storage.workingBytes)}.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Projects hold only your edits, not copies of your media. Working files are sounds decoded for " +
                                "editing and partial exports; removing them is safe, and a sound is decoded again when next " +
                                "opened. Exported files are yours and are not counted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = viewModel::clearWorkingFiles, enabled = !anyActive && storage.workingBytes > 0) {
                            Text("Remove working files")
                        }
                    }
                }
            }
        }
    }

    renaming?.let { entry ->
        TextPromptDialog(
            title = "Rename project",
            label = "Name",
            confirmLabel = "Rename",
            initialValue = entry.project?.name.orEmpty(),
            onConfirm = { name ->
                renaming = null
                viewModel.renameProject(entry.id, name)
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { entry ->
        ConfirmDialog(
            title = "Delete this project?",
            body = "\"${entry.project?.name ?: "This project"}\" and its saved edits will be removed. " +
                "The video it uses and anything already exported are not touched.",
            confirmLabel = "Delete project",
            onConfirm = {
                deleting = null
                viewModel.deleteProject(entry.id)
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun Header(title: String) {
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
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

@Composable
private fun JobRow(
    job: ExportJob,
    progress: ExportProgress?,
    onCancel: () -> Unit,
    onPlay: () -> Unit,
    onExportAgain: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = job.outputName.ifEmpty { job.title + if (job.isVideo) ".mp4" else ".m4a" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val status = when (job.status) {
            ExportStatus.QUEUED -> "Waiting for the export before it"
            ExportStatus.RUNNING -> if (progress == null) "Starting" else ExportEta.line(progress.percent, progress.saving, progress.leftMs)
            ExportStatus.DONE -> listOfNotNull(
                "Saved",
                VideoLabels.size(job.sizeBytes),
                if (job.durationMs > 0) TimeFormat.duration(job.durationMs) else null,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(job.finishedAtMs)),
                job.message.takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
            ExportStatus.FAILED -> "Failed. ${job.message}"
            ExportStatus.CANCELLED -> "Cancelled"
            ExportStatus.INTERRUPTED -> "Interrupted. ${job.message}"
        }
        Text(
            text = status,
            style = MaterialTheme.typography.bodySmall,
            color = if (job.status == ExportStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (job.status == ExportStatus.RUNNING) {
            val percent = progress?.percent ?: -1
            // At 100 the file is being closed, which has no figure of its own: the bar keeps moving instead of standing full.
            if (percent in 0..99 && progress?.saving != true) {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            when (job.status) {
                ExportStatus.QUEUED, ExportStatus.RUNNING -> OutlinedButton(onClick = onCancel) { Text("Cancel") }
                ExportStatus.DONE -> {
                    FilledTonalButton(onClick = onPlay) { Text("Play") }
                    TextButton(onClick = onExportAgain) { Text("Export again") }
                    TextButton(onClick = onRemove) { Text("Remove from list") }
                }
                else -> {
                    FilledTonalButton(onClick = onExportAgain) { Text("Export again") }
                    TextButton(onClick = onRemove) { Text("Remove from list") }
                }
            }
        }
    }
}

@Composable
private fun ProjectRow(
    entry: ProjectEntry,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val project = entry.project
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Spacing.lg, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        ProjectThumbnail(
            picture = project?.let { ProjectPictures.of(it) } ?: ProjectPicture.None,
            fallback = if (project?.audioEdit != null || project?.kind == ProjectKind.AUDIO) DrifterIcons.Track else DrifterIcons.ModeVideoEdit,
            modifier = Modifier.size(40.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = project?.name ?: "Unreadable project",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val details = when {
                project == null -> entry.problem ?: "This project cannot be opened."
                else -> listOfNotNull(
                    if (project.clips.size == 1) "1 clip" else "${project.clips.size} clips",
                    TimeFormat.duration(project.durationMs),
                    "changed " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(project.updatedAtMs)),
                    if (entry.recovered) "restored from its previous save" else null,
                ).joinToString(" · ")
            }
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = if (project == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (project != null) TextButton(onClick = onOpen) { Text("Continue") }
        Box {
            DrifterIconButton(DrifterIcons.More, "More for ${project?.name ?: "this project"}", onClick = { menuOpen = true })
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (project != null) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        onClick = {
                            menuOpen = false
                            onDuplicate()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete") },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}
