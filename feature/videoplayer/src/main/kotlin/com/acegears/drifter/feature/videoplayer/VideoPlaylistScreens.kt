package com.acegears.drifter.feature.videoplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.VideoPlaylists
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.VideoPlaylist

/** The Playlists tab: every playlist with how many videos it holds, and a way to make one. */
@Composable
internal fun PlaylistList(ui: VideoLibraryUi, onOpen: (VideoPlaylist) -> Unit, onCreate: (String) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        FilledTonalButton(onClick = { naming = true }, modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
            Text("New playlist")
        }
        if (ui.playlists.isEmpty()) {
            MessagePanel(
                icon = DrifterIcons.Playlist,
                title = "No playlists yet",
                body = "A playlist is a list of videos in the order you choose. Make one here, or from a video's menu " +
                    "with \"Add to a playlist\". Only the list is kept: no file is copied or moved.",
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = Spacing.sm), modifier = Modifier.fillMaxSize()) {
                items(ui.playlists, key = { it.id }, contentType = { "playlist" }) { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onOpen(playlist) }
                            .heightIn(min = 64.dp)
                            .padding(horizontal = Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Icon(DrifterIcons.Playlist, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = VideoPlaylists.summary(playlist.videoIds.size, ui.inPlaylist(playlist).size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(DrifterIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (naming) {
        PlaylistNameDialog(
            title = "New playlist",
            initial = "",
            taken = ui.playlists.map { it.name },
            own = null,
            confirmLabel = "Create",
            onConfirm = { name ->
                naming = false
                onCreate(name)
            },
            onDismiss = { naming = false },
        )
    }
}

/** One playlist: its videos in order, each with buttons to move it or take it out. */
@Composable
internal fun PlaylistScreen(
    playlist: VideoPlaylist,
    ui: VideoLibraryUi,
    actionsFor: (List<VideoItem>) -> VideoActions,
    onMove: (VideoItem, Int) -> Unit,
    onRemove: (VideoItem) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val videos = ui.inPlaylist(playlist)
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                Box {
                    DrifterIconButton(DrifterIcons.More, "More for this playlist", onClick = { menuOpen = true })
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = {
                                menuOpen = false
                                renaming = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete this playlist") },
                            onClick = {
                                menuOpen = false
                                confirmDelete = true
                            },
                        )
                    }
                }
            },
        )
        Text(
            text = VideoPlaylists.summary(playlist.videoIds.size, videos.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
        if (videos.isEmpty()) {
            MessagePanel(
                icon = DrifterIcons.Playlist,
                title = if (playlist.videoIds.isEmpty()) "No videos in this playlist" else "None of its videos are in the library now",
                body = if (playlist.videoIds.isEmpty()) {
                    "Open a video's menu in any list and choose \"Add to a playlist\"."
                } else {
                    "They were deleted, hidden, or are in a folder left out of the library. They keep their places here and come back with the videos."
                },
            )
        } else {
            val actions = actionsFor(videos)
            LazyColumn(contentPadding = PaddingValues(vertical = Spacing.sm), modifier = Modifier.fillMaxSize()) {
                items(videos, key = { it.video.id }, contentType = { "playlist-video" }) { item ->
                    val place = videos.indexOf(item)
                    Column {
                        VideoListRow(item, actions)
                        Row(modifier = Modifier.padding(horizontal = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            TextButton(onClick = { onMove(item, -1) }, enabled = place > 0) { Text("Move up") }
                            TextButton(onClick = { onMove(item, 1) }, enabled = place < videos.lastIndex) { Text("Move down") }
                            TextButton(onClick = { onRemove(item) }) { Text("Take out") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    if (renaming) {
        PlaylistNameDialog(
            title = "Rename the playlist",
            initial = playlist.name,
            taken = ui.playlists.map { it.name },
            own = playlist.name,
            confirmLabel = "Rename",
            onConfirm = { name ->
                renaming = false
                onRename(name)
            },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete \"${playlist.name}\"?",
            body = "The playlist is deleted. Its videos stay on the phone and in the library, with everything Drifter remembers about them.",
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Asks for a playlist's name and says, while it is typed, why a name cannot be used. */
@Composable
internal fun PlaylistNameDialog(
    title: String,
    initial: String,
    taken: List<String>,
    own: String?,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val problem = VideoPlaylists.nameProblem(name, taken, own)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(VideoPlaylists.MAX_NAME) },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Said only once something was typed: an empty field speaks for itself.
                if (problem != null && name.isNotBlank()) {
                    Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = problem == null) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Which playlists a video is in, as ticks that put it in and take it out at once, and a field
 * to start a new playlist with it. What was done shows in the ticks; there is nothing to save.
 */
@Composable
internal fun VideoPlaylistsDialog(
    item: VideoItem,
    playlists: List<VideoPlaylist>,
    onSet: (VideoPlaylist, Boolean) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val problem = VideoPlaylists.nameProblem(name, playlists.map { it.name })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playlists for ${item.video.title}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (playlists.isEmpty()) {
                    Text("There are no playlists yet. Name one below to start it with this video.")
                }
                playlists.forEach { playlist ->
                    val inIt = item.video.id in playlist.videoIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = inIt, role = Role.Checkbox) { onSet(playlist, it) }
                            .heightIn(min = Spacing.touchTarget),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Checkbox(checked = inIt, onCheckedChange = null)
                        Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(VideoPlaylists.MAX_NAME) },
                    label = { Text("New playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problem != null && name.isNotBlank()) {
                    Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    onClick = {
                        onCreate(name)
                        name = ""
                    },
                    enabled = problem == null,
                ) { Text("Create with this video") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
