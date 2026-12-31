package com.acegears.drifter.feature.videoeditor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.ProjectPicture
import com.acegears.drifter.core.common.ProjectPictures
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.ProjectThumbnail
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberBackStack
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.export.ProjectEntry
import com.acegears.drifter.media.export.ProjectStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class VideoEditorHomeViewModel @Inject constructor(private val store: ProjectStore) : ViewModel() {

    /** Saved video projects, most recently changed first. */
    val projects: StateFlow<List<ProjectEntry>> = store.projects
        .map { entries -> entries.filter { it.project?.kind == ProjectKind.VIDEO && it.project?.audioEdit == null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refresh() {
        viewModelScope.launch { store.refresh() }
    }
}

private const val HOME = "home"
private const val PICK_PROJECT = "pick-project"
private const val PICK_ONE = "pick-one"

/**
 * The Video Editor mode: where an edit starts. A project is made from videos in the library
 * or from files, saved projects are continued, and a single video can be sent straight to the
 * export screen to be trimmed or converted.
 */
@Composable
fun VideoEditorMode(
    isActive: Boolean,
    onOpenSettings: () -> Unit,
    onOpenExports: () -> Unit,
    onNewProject: (List<Video>) -> Unit,
    onNewProjectFromFiles: (List<Uri>) -> Unit,
    onOpenProject: (id: String) -> Unit,
    onQuickExport: (Video) -> Unit,
    onOpenScreenRecorder: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenTextToSpeech: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: VideoEditorHomeViewModel = viewModel()
    val stack = rememberBackStack(HOME)
    BackHandler(enabled = isActive && stack.depth > 1) { stack.pop() }
    LaunchedEffect(isActive) { if (isActive) viewModel.refresh() }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onNewProjectFromFiles(uris)
    }

    when (stack.current) {
        PICK_PROJECT -> {
            VideoPicker(
                title = "Start",
                multiple = true,
                fullScreen = false,
                onBack = { stack.pop() },
                onPicked = { videos ->
                    stack.pop()
                    onNewProject(videos)
                },
                modifier = modifier,
            )
            return
        }
        PICK_ONE -> {
            VideoPicker(
                title = "Choose a video",
                multiple = false,
                fullScreen = false,
                onBack = { stack.pop() },
                onPicked = { videos ->
                    stack.pop()
                    videos.firstOrNull()?.let(onQuickExport)
                },
                modifier = modifier,
            )
            return
        }
    }

    val projects by viewModel.projects.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Video Editor") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = { DrifterIconButton(DrifterIcons.Settings, "Settings", onClick = onOpenSettings) },
        )
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
            item(key = "start") { Heading("Start") }
            item(key = "library") {
                ActionRow(DrifterIcons.Library, "New project from your videos", "Tick the videos to join, in the order you want them") {
                    stack.push(PICK_PROJECT)
                }
            }
            item(key = "files") {
                ActionRow(DrifterIcons.Folder, "New project from files", "Choose one or more video files on this phone") {
                    pickFiles.launch(arrayOf("video/*"))
                }
            }
            item(key = "quick") {
                ActionRow(DrifterIcons.ModeVideo, "Trim or convert one video", "Cut a part out, change size or format, or save only the sound") {
                    stack.push(PICK_ONE)
                }
            }
            item(key = "record") { Heading("Record and make") }
            item(key = "screen") {
                ActionRow(DrifterIcons.Pip, "Screen recorder", "Record what the screen shows, with the microphone if you like") { onOpenScreenRecorder() }
            }
            item(key = "camera") {
                ActionRow(DrifterIcons.ModeVideo, "Video recorder", "Record with the front or rear camera") { onOpenCamera() }
            }
            item(key = "speech") {
                ActionRow(DrifterIcons.Lyrics, "Text-to-speech", "Turn typed text into a spoken sound file") { onOpenTextToSpeech() }
            }
            item(key = "projects") { Heading("Recent projects") }
            if (projects.isEmpty()) {
                item(key = "projects-empty") { Note("Projects are saved automatically as you edit and appear here to continue.") }
            }
            items(projects, key = { it.id }, contentType = { "project" }) { entry ->
                val project = entry.project
                if (project != null) {
                    val changed = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(project.updatedAtMs))
                    val clips = if (project.clips.size == 1) "1 clip" else "${project.clips.size} clips"
                    ActionRow(
                        DrifterIcons.ModeVideoEdit,
                        project.name,
                        "$clips · ${TimeFormat.duration(project.durationMs)} · changed $changed",
                        picture = ProjectPictures.of(project),
                    ) {
                        onOpenProject(entry.id)
                    }
                }
            }
            item(key = "manage") {
                ActionRow(DrifterIcons.Queue, "Exports and projects", "Export progress and history; rename, copy or delete projects") { onOpenExports() }
            }
            item(key = "scope") {
                Note(
                    "The editor joins clips on one track: add, split, trim, mute, duplicate, reorder and remove them, with undo; " +
                        "set a clip's speed, volume and fades, turn, mirror and crop its picture, fade through black or white " +
                        "between clips, and put words on a clip; choose the shape of the picture, and export the result as one " +
                        "video. Not built yet: more tracks, picture overlays, effects, colour, stabilisation and extra sound tracks.",
                )
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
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
private fun ActionRow(icon: ImageVector, title: String, subtitle: String, picture: ProjectPicture? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (picture == null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        } else {
            // A saved project: a picture of what it is made from, the sign where there is none.
            ProjectThumbnail(picture = picture, fallback = icon, modifier = Modifier.size(48.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            // Up to three lines: at the phone's largest font size a one-line label loses its end.
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // No limit: these are Drifter's own words, and at the largest font size on a narrow screen they need five lines.
            )
        }
        Icon(DrifterIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
