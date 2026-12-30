package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.TextPromptDialog
import com.acegears.drifter.core.model.Playlist
import com.acegears.drifter.core.model.Track

/** What a track's overflow menu can do. Screens decide which actions make sense for them. */
internal class TrackActions(
    val onPlayNext: (Track) -> Unit,
    val onAddToQueue: (Track) -> Unit,
    val onAddToPlaylist: (Track) -> Unit,
    val onToggleFavorite: (Track, Boolean) -> Unit,
    val onHide: (Track) -> Unit,
    val onShowDetails: (Track) -> Unit,
    val onEdit: (Track) -> Unit,
    /** Only set inside a playlist. */
    val onRemoveFromPlaylist: ((Track) -> Unit)? = null,
)

@Composable
internal fun TrackRow(
    track: Track,
    isFavorite: Boolean,
    isCurrent: Boolean,
    actions: TrackActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Play", onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(start = Spacing.lg, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Artwork(uri = track.artworkUri, contentDescription = null, modifier = Modifier.size(48.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = unknownIfEmpty(track.artist, "artist") + "  ·  " + TimeFormat.duration(track.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isFavorite) {
            Icon(
                imageVector = DrifterIcons.HeartFilled,
                contentDescription = "Favorite",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Box {
            DrifterIconButton(
                icon = DrifterIcons.More,
                description = "More options for ${track.title}",
                onClick = { menuOpen = true },
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuItem("Play next", DrifterIcons.SkipNext) { menuOpen = false; actions.onPlayNext(track) }
                MenuItem("Add to queue", DrifterIcons.Queue) { menuOpen = false; actions.onAddToQueue(track) }
                MenuItem("Add to playlist", DrifterIcons.Playlist) { menuOpen = false; actions.onAddToPlaylist(track) }
                MenuItem(
                    label = if (isFavorite) "Remove from favorites" else "Add to favorites",
                    icon = if (isFavorite) DrifterIcons.HeartFilled else DrifterIcons.Heart,
                ) { menuOpen = false; actions.onToggleFavorite(track, !isFavorite) }
                actions.onRemoveFromPlaylist?.let { remove ->
                    MenuItem("Remove from this playlist", DrifterIcons.Close) { menuOpen = false; remove(track) }
                }
                MenuItem("Hide from library", DrifterIcons.Hide) { menuOpen = false; actions.onHide(track) }
                MenuItem("Edit details", DrifterIcons.Edit) { menuOpen = false; actions.onEdit(track) }
                MenuItem("Details", DrifterIcons.Info) { menuOpen = false; actions.onShowDetails(track) }
            }
        }
    }
}

@Composable
internal fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        leadingIcon = { Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
    )
}

/** Lets the user pick a playlist for some tracks, or create a new one for them. */
@Composable
internal fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextPromptDialog(
            title = "New playlist",
            label = "Name",
            confirmLabel = "Create",
            onConfirm = onCreate,
            onDismiss = onDismiss,
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                item(key = "new") {
                    PickerRow(icon = DrifterIcons.Add, label = "New playlist", onClick = { creating = true })
                }
                items(playlists, key = { it.id }) { playlist ->
                    PickerRow(icon = DrifterIcons.Playlist, label = playlist.name, onClick = { onPick(playlist) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PickerRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = Spacing.touchTarget)
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text = label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** File information and properties for one track. */
@Composable
internal fun TrackDetailsDialog(track: Track, onDismiss: () -> Unit) {
    val rows = buildList {
        add("Title" to track.title)
        add("Artist" to unknownIfEmpty(track.artist, "artist"))
        add("Album" to unknownIfEmpty(track.album, "album"))
        if (track.albumArtist.isNotEmpty()) add("Album artist" to track.albumArtist)
        if (track.genre.isNotEmpty()) add("Genre" to track.genre)
        if (track.composer.isNotEmpty()) add("Composer" to track.composer)
        if (track.year > 0) add("Year" to track.year.toString())
        if (track.trackNumber > 0) add("Track" to track.trackNumber.toString())
        add("Length" to TimeFormat.duration(track.durationMs))
        if (track.bitrate > 0) add("Bitrate" to "${track.bitrate / 1000} kbps")
        add("Format" to track.mimeType.ifEmpty { "Unknown" })
        add("Size" to formatSize(track.sizeBytes))
        add("File" to track.fileName)
        add("Folder" to track.folderPath)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                items(rows, key = { it.first }) { (label, value) ->
                    Column {
                        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(text = value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024 -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}
