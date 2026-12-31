package com.acegears.drifter.feature.musiceditor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.acegears.drifter.core.common.ProjectPicture
import com.acegears.drifter.core.common.ProjectPictures
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.ProjectThumbnail
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberBackStack
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.media.export.ProjectEntry
import com.acegears.drifter.media.export.ProjectStore
import com.acegears.drifter.media.export.VoiceRecorder
import com.acegears.drifter.media.library.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class MusicEditorHomeViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: ProjectStore,
    private val music: MusicRepository,
    recorder: VoiceRecorder,
) : ViewModel() {

    /** Saved Music Editor projects, most recently changed first. */
    val projects: StateFlow<List<ProjectEntry>> = store.projects
        .map { entries -> entries.filter { it.project?.audioEdit != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tracks: StateFlow<List<Track>> = music.tracks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** How many recordings cut short earlier were finished and saved when the app started. */
    val recoveredRecordings: StateFlow<Int> = recorder.recovered

    fun hasMusicAccess(): Boolean = music.hasPermission()

    fun refresh() {
        viewModelScope.launch { store.refresh() }
    }

    /** A picked file's name, with read access kept so its project can be reopened after a restart. */
    suspend fun adopt(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Access lasts for this session only; the project will say the file is unavailable later.
        }
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        name ?: uri.lastPathSegment ?: "Sound"
    }
}

private const val HOME = "home"
private const val PICK = "pick"

/**
 * The Music Editor mode: where an edit starts. A sound is opened from the music library or
 * from a file, or recorded; saved projects are continued from here.
 */
@Composable
fun MusicEditorMode(
    isActive: Boolean,
    onOpenSettings: () -> Unit,
    onOpenExports: () -> Unit,
    onOpenRecorder: () -> Unit,
    onOpenTextToSpeech: () -> Unit,
    onEditSource: (uri: String, name: String) -> Unit,
    onEditProject: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: MusicEditorHomeViewModel = viewModel()
    val stack = rememberBackStack(HOME)
    val scope = rememberCoroutineScope()
    BackHandler(enabled = isActive && stack.depth > 1) { stack.pop() }
    LaunchedEffect(isActive) { if (isActive) viewModel.refresh() }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { onEditSource(uri.toString(), viewModel.adopt(uri)) }
    }

    if (stack.current == PICK) {
        LibraryPicker(
            viewModel = viewModel,
            onBack = { stack.pop() },
            onPick = { track ->
                stack.pop()
                onEditSource(track.uri, track.fileName.ifEmpty { track.title })
            },
            modifier = modifier,
        )
        return
    }

    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val recovered by viewModel.recoveredRecordings.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Music Editor") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = { DrifterIconButton(DrifterIcons.Settings, "Settings", onClick = onOpenSettings) },
        )
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
            item(key = "start") { Heading("Start") }
            item(key = "library") {
                ActionRow(DrifterIcons.Library, "Edit a song from your library", "Choose from the music Drifter already lists") { stack.push(PICK) }
            }
            item(key = "file") {
                ActionRow(DrifterIcons.Folder, "Edit a sound file", "Choose any audio file on this phone") { pickFile.launch(arrayOf("audio/*")) }
            }
            item(key = "record") {
                ActionRow(DrifterIcons.ModeMusicEdit, "Voice recorder", "Record from the microphone, then edit it") { onOpenRecorder() }
            }
            item(key = "speech") {
                ActionRow(DrifterIcons.Lyrics, "Text-to-speech", "Turn typed text into speech, then edit it") { onOpenTextToSpeech() }
            }
            if (recovered > 0) {
                item(key = "recovered") {
                    Note(
                        if (recovered == 1) {
                            "A recording that was cut short last time has been finished and saved in Music/Drifter as \"Recovered recording\"."
                        } else {
                            "$recovered recordings that were cut short last time have been finished and saved in Music/Drifter."
                        },
                    )
                }
            }
            item(key = "projects") { Heading("Recent projects") }
            if (projects.isEmpty()) {
                item(key = "projects-empty") { Note("Edits are saved automatically as projects and appear here to continue.") }
            }
            items(projects, key = { it.id }, contentType = { "project" }) { entry ->
                val project = entry.project
                if (project != null) {
                    val changed = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(project.updatedAtMs))
                    ActionRow(
                        DrifterIcons.Track,
                        project.name,
                        "${TimeFormat.duration(project.durationMs)} · changed $changed",
                        picture = ProjectPictures.of(project),
                    ) {
                        onEditProject(entry.id)
                    }
                }
            }
            item(key = "manage") {
                ActionRow(DrifterIcons.Queue, "Exports and projects", "Export progress and history; rename, copy or delete projects") { onOpenExports() }
            }
            item(key = "scope") {
                Note(
                    "The editor works on one track: trim, cut, silence, duplicate, copy and paste, reverse, volume, normalize " +
                        "and fades; tempo, pitch and an equalizer for the whole sound; other sounds joined to the end; undo; " +
                        "and export to M4A, MP3, FLAC or WAV. Mixing several tracks and other effects are not built yet. " +
                        "Each sound can be up to 30 minutes long.",
                )
            }
        }
    }
}

@Composable
internal fun LibraryPicker(viewModel: MusicEditorHomeViewModel, onBack: () -> Unit, onPick: (Track) -> Unit, modifier: Modifier = Modifier) {
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(tracks, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) tracks else tracks.filter { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
    }
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    placeholder = { Text("Search your music") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(end = Spacing.sm),
                )
            },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        when {
            !viewModel.hasMusicAccess() -> MessagePanel(
                icon = DrifterIcons.ModeMusic,
                title = "Your music is not listed yet",
                body = "Allow access to your music in the Music tab first, or go back and choose \"Edit a sound file\".",
            )
            shown.isEmpty() -> MessagePanel(
                icon = DrifterIcons.Search,
                title = if (query.isBlank()) "No music found" else "No matches",
                body = if (query.isBlank()) "The music library is empty." else "No song matches \"${query.trim()}\".",
            )
            else -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = Spacing.sm)) {
                items(shown, key = { it.id }, contentType = { "track" }) { track ->
                    val details = listOfNotNull(track.artist.ifEmpty { null }, TimeFormat.duration(track.durationMs)).joinToString(" · ")
                    ActionRow(DrifterIcons.Track, track.title, details) { onPick(track) }
                }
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
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // No limit: these are Drifter's own words, and at the largest font size on a narrow screen they need five lines.
                )
            }
        }
        Icon(DrifterIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
