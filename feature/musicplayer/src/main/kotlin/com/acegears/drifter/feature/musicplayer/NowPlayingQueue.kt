package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.PlaybackUiState
import com.acegears.drifter.media.playback.QueueItem

@Composable
internal fun QueueSheet(state: PlaybackUiState, playback: PlaybackViewModel, onDismiss: () -> Unit) {
    // Opens at its full height; half-open is not offered.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.queueIndex.coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.xl, end = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Queue  ·  " + trackCountLabel(state.queue.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    onDismiss()
                    playback.clearQueue()
                },
            ) { Text("Clear") }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            itemsIndexed(state.queue) { index, item ->
                QueueRow(
                    item = item,
                    isCurrent = index == state.queueIndex,
                    canMoveUp = index > 0,
                    canMoveDown = index < state.queue.lastIndex,
                    onClick = { playback.skipTo(index) },
                    onMoveUp = { playback.moveQueueItem(index, index - 1) },
                    onMoveDown = { playback.moveQueueItem(index, index + 1) },
                    onRemove = { playback.removeQueueItem(index) },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClickLabel = "Play", onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(start = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Artwork(uri = item.artworkUri, contentDescription = null, modifier = Modifier.size(40.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = (if (isCurrent) "Playing  ·  " else "") + unknownIfEmpty(item.artist, "artist") +
                    "  ·  " + TimeFormat.duration(item.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DrifterIconButton(DrifterIcons.ChevronUp, "Move ${item.title} up", onClick = onMoveUp, enabled = canMoveUp)
        DrifterIconButton(DrifterIcons.ChevronDown, "Move ${item.title} down", onClick = onMoveDown, enabled = canMoveDown)
        DrifterIconButton(DrifterIcons.Close, "Remove ${item.title} from queue", onClick = onRemove)
    }
}
