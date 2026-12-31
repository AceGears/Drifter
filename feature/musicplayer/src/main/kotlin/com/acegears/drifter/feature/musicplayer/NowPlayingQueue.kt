package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.DragOrder
import com.acegears.drifter.core.common.RowSpan
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.PlaybackUiState
import com.acegears.drifter.media.playback.QueueItem
import kotlin.math.roundToInt

@Composable
internal fun QueueSheet(state: PlaybackUiState, playback: PlaybackViewModel, onDismiss: () -> Unit) {
    // Opens at its full height; half-open is not offered.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.queueIndex.coerceAtLeast(0))
    // The row being dragged, if one is, and where the finger is in the list.
    val queue by rememberUpdatedState(state.queue)
    var lifted by remember { mutableStateOf<LiftedRow?>(null) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    val edge = with(LocalDensity.current) { DRAG_EDGE.toPx() }
    val fastest = with(LocalDensity.current) { DRAG_SCROLL.toPx() }
    fun rows() = listState.layoutInfo.visibleItemsInfo.map { RowSpan(it.index, it.offset, it.size) }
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
        Text(
            text = "Hold a row and drag it to move it, or use its arrows.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.sm),
        )
        Box(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    // On the list, not on a row: a row scrolled out of sight is let go of by
                    // the list, and a drag that began on it would end with it.
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at ->
                                val row = rows().firstOrNull { at.y >= it.top && at.y < it.top + it.height }
                                val item = row?.let { queue.getOrNull(it.index) }
                                if (row != null && item != null) {
                                    fingerY = at.y
                                    lifted = LiftedRow(item, row.index, at.y - row.top, row.height)
                                }
                            },
                            onDrag = { change, amount ->
                                if (lifted != null) {
                                    change.consume()
                                    fingerY += amount.y
                                }
                            },
                            onDragEnd = {
                                val row = lifted
                                lifted = null
                                if (row != null) {
                                    val to = DragOrder.landing(row.from, fingerY - row.grab + row.height / 2f, rows())
                                    // Only if the queue still has that track there: it may have changed under the finger.
                                    if (to != row.from && queue.getOrNull(row.from)?.trackId == row.item.trackId) {
                                        playback.moveQueueItem(row.from, to)
                                    }
                                }
                            },
                            onDragCancel = { lifted = null },
                        )
                    },
            ) {
                itemsIndexed(state.queue) { index, item ->
                    QueueRow(
                        item = item,
                        isCurrent = index == state.queueIndex,
                        isLifted = lifted?.from == index,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.queue.lastIndex,
                        onClick = { playback.skipTo(index) },
                        onMoveUp = { playback.moveQueueItem(index, index - 1) },
                        onMoveDown = { playback.moveQueueItem(index, index + 1) },
                        onRemove = { playback.removeQueueItem(index) },
                    )
                }
            }
            val row = lifted
            if (row != null) {
                val top = fingerY - row.grab
                val view = listState.layoutInfo.viewportSize.height
                val line = DragOrder.marker(row.from, DragOrder.landing(row.from, top + row.height / 2f, rows()), rows())
                if (line != null) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, (line - 1).coerceIn(0, (view - 2).coerceAtLeast(0))) }
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                // The lifted row is a copy drawn over the list, so it stays under the finger whatever the list does.
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .offset { IntOffset(0, top.roundToInt().coerceIn(0, (view - row.height).coerceAtLeast(0))) }
                        .fillMaxWidth()
                        .clearAndSetSemantics { },
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 60.dp).padding(horizontal = Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        QueueRowFace(item = row.item, isCurrent = false, modifier = Modifier.weight(1f))
                    }
                }
                // Held near the list's top or bottom, the list moves under it.
                if (DragOrder.scrollStep(top, top + row.height, 0, view, edge, fastest) != 0f) {
                    LaunchedEffect(row) {
                        while (true) {
                            withFrameNanos { }
                            val at = fingerY - row.grab
                            val step = DragOrder.scrollStep(at, at + row.height, 0, listState.layoutInfo.viewportSize.height, edge, fastest)
                            if (step != 0f) listState.scrollBy(step)
                        }
                    }
                }
            }
        }
    }
}

/** A row taken up to be moved: the track, where it was, where in the row the finger took it, and the row's height. */
private class LiftedRow(val item: QueueItem, val from: Int, val grab: Float, val height: Int)

/** How near the list's top or bottom a lifted row makes the list move, and how far a frame at most. */
private val DRAG_EDGE = 48.dp
private val DRAG_SCROLL = 14.dp

@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    isLifted: Boolean,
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
            .padding(start = Spacing.lg)
            // Its copy is under the finger; what stays in the list is the place it came from.
            .alpha(if (isLifted) 0.35f else 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        QueueRowFace(item = item, isCurrent = isCurrent, modifier = Modifier.weight(1f))
        DrifterIconButton(DrifterIcons.ChevronUp, "Move ${item.title} up", onClick = onMoveUp, enabled = canMoveUp)
        DrifterIconButton(DrifterIcons.ChevronDown, "Move ${item.title} down", onClick = onMoveDown, enabled = canMoveDown)
        DrifterIconButton(DrifterIcons.Close, "Remove ${item.title} from queue", onClick = onRemove)
    }
}

/** A queue row's picture and words, as the row in the list and its lifted copy both show them. */
@Composable
private fun QueueRowFace(item: QueueItem, isCurrent: Boolean, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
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
    }
}
