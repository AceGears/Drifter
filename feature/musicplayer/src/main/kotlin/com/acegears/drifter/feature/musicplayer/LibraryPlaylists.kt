package com.acegears.drifter.feature.musicplayer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.TextPromptDialog
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Playlist
import com.acegears.drifter.core.model.Track
import kotlinx.coroutines.launch

@Composable
internal fun PlaylistsTab(viewModel: LibraryViewModel, onOpen: (CollectionRef) -> Unit) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    var exportingId by rememberSaveable { mutableStateOf<Long?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPlaylist(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val id = exportingId
        if (uri != null && id != null) viewModel.exportPlaylist(id, uri)
        exportingId = null
    }

    val loaded = playlists
    if (loaded == null) {
        LoadingPanel()
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.lg)) {
            item(key = "new") {
                GroupRow(DrifterIcons.Add, "New playlist", "", onClick = { creating = true })
            }
            item(key = "import") {
                GroupRow(
                    icon = DrifterIcons.Folder,
                    title = "Import a playlist file",
                    subtitle = "M3U or M3U8",
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                )
            }
            items(loaded, key = { it.id }) { playlist ->
                var menuOpen by remember { mutableStateOf(false) }
                GroupRow(
                    icon = DrifterIcons.Playlist,
                    title = playlist.name,
                    subtitle = trackCountLabel(playlist.trackCount),
                    onClick = { onOpen(CollectionRef(CollectionKind.PLAYLIST, playlist.id.toString(), playlist.name)) },
                    trailing = {
                        Box {
                            DrifterIconButton(DrifterIcons.More, "More options for ${playlist.name}", onClick = { menuOpen = true })
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                MenuItem("Rename", DrifterIcons.Playlist) { menuOpen = false; renaming = playlist }
                                MenuItem("Export as M3U8", DrifterIcons.Folder) {
                                    menuOpen = false
                                    exportingId = playlist.id
                                    exportLauncher.launch(playlist.name + ".m3u8")
                                }
                                MenuItem("Delete", DrifterIcons.Delete) { menuOpen = false; deleting = playlist }
                            }
                        }
                    },
                )
            }
        }
    }

    if (creating) {
        TextPromptDialog(
            title = "New playlist",
            label = "Name",
            confirmLabel = "Create",
            onConfirm = { name ->
                creating = false
                viewModel.createPlaylist(name)
            },
            onDismiss = { creating = false },
        )
    }
    renaming?.let { playlist ->
        TextPromptDialog(
            title = "Rename playlist",
            label = "Name",
            confirmLabel = "Rename",
            initialValue = playlist.name,
            onConfirm = { name ->
                renaming = null
                viewModel.renamePlaylist(playlist.id, name)
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { playlist ->
        ConfirmDialog(
            title = "Delete \"${playlist.name}\"?",
            body = "The playlist is removed. Its tracks stay in your library and on this device.",
            confirmLabel = "Delete",
            onConfirm = {
                deleting = null
                viewModel.deletePlaylist(playlist.id)
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
internal fun DuplicatesDialog(groups: List<List<Track>>, onHide: (Track) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (groups.isEmpty()) "No duplicates found" else "Possible duplicates") },
        text = {
            if (groups.isEmpty()) {
                Text("No two tracks share a title, artist and length.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    items(groups, key = { it.first().id }) { group ->
                        Column {
                            Text(
                                text = group.first().title + " — " + unknownIfEmpty(group.first().artist, "artist"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            group.forEach { track ->
                                GroupRow(
                                    icon = DrifterIcons.Track,
                                    title = track.fileName,
                                    subtitle = track.folderPath + "  ·  " + formatSize(track.sizeBytes),
                                    onClick = null,
                                    trailing = { TextButton(onClick = { onHide(track) }) { Text("Hide") } },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
