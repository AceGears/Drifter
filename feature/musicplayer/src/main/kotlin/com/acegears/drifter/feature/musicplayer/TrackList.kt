package com.acegears.drifter.feature.musicplayer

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.Track

@Composable
internal fun LoadingPanel(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/**
 * A list of tracks with a "play all / shuffle" header. [tracks] null means still loading.
 * Set [uniqueTracks] false where the same track may appear twice (playlists).
 */
@Composable
internal fun TrackList(
    tracks: List<Track>?,
    favoriteIds: Set<Long>,
    currentTrackId: Long,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyBody: String,
    modifier: Modifier = Modifier,
    uniqueTracks: Boolean = true,
    emptyActions: @Composable () -> Unit = {},
) {
    when {
        tracks == null -> LoadingPanel(modifier)
        tracks.isEmpty() -> MessagePanel(
            icon = emptyIcon,
            title = emptyTitle,
            body = emptyBody,
            modifier = modifier,
            actions = emptyActions,
        )
        else -> LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.lg)) {
            item(key = "header", contentType = "header") {
                PlayAllHeader(
                    count = tracks.size,
                    onPlayAll = { onPlay(tracks, 0) },
                    onShuffle = { onShuffle(tracks) },
                )
            }
            itemsIndexed(
                items = tracks,
                key = if (uniqueTracks) {
                    { _: Int, track: Track -> track.id }
                } else {
                    null
                },
                contentType = { _, _ -> "track" },
            ) { index, track ->
                TrackRow(
                    track = track,
                    isFavorite = track.id in favoriteIds,
                    isCurrent = track.id == currentTrackId,
                    actions = actions,
                    onClick = { onPlay(tracks, index) },
                )
            }
        }
    }
}

@Composable
private fun PlayAllHeader(count: Int, onPlayAll: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = if (count == 1) "1 track" else "$count tracks",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = onShuffle) {
            Icon(DrifterIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Shuffle", modifier = Modifier.padding(start = Spacing.sm))
        }
        FilledTonalButton(onClick = onPlayAll) {
            Icon(DrifterIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Play all", modifier = Modifier.padding(start = Spacing.sm))
        }
    }
}

/** A row for a group of tracks (artist, genre, folder, playlist). Not clickable when [onClick] is null. */
@Composable
internal fun GroupRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(start = Spacing.lg, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

internal fun trackCountLabel(count: Int): String = if (count == 1) "1 track" else "$count tracks"
