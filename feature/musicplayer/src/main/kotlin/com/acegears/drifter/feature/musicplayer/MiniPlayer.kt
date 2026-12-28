package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics

/**
 * The compact player shown above the navigation bar in every mode while something is queued.
 * Tap to open Now Playing; swipe left or right to change track (also offered to screen
 * readers as actions, so the gesture is never the only way).
 */
@Composable
fun MiniPlayer(onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val playback: PlaybackViewModel = viewModel()
    val state by playback.state.collectAsStateWithLifecycle()
    if (!state.hasMedia) return

    val haptics = rememberDrifterHaptics()
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Next track") { playback.next(); true },
                    CustomAccessibilityAction("Previous track") { playback.previous(); true },
                )
            }
            .pointerInput(swipeThresholdPx, haptics, playback) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onHorizontalDrag = { _, amount -> dragged += amount },
                    onDragEnd = {
                        when {
                            dragged <= -swipeThresholdPx -> { haptics.tick(); playback.next() }
                            dragged >= swipeThresholdPx -> { haptics.tick(); playback.previous() }
                        }
                    },
                )
            }
            .clickable(onClickLabel = "Open Now Playing", onClick = onExpand),
    ) {
        Column {
            MiniProgress(playback = playback, durationMs = state.durationMs)
            Row(
                modifier = Modifier.padding(start = Spacing.md, end = Spacing.xs, top = Spacing.sm, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Artwork(uri = state.artworkUri, contentDescription = null, modifier = Modifier.size(44.dp))
                Column(modifier = Modifier.weight(1f).padding(start = Spacing.xs)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = unknownIfEmpty(state.artist, "artist"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DrifterIconButton(DrifterIcons.SkipPrevious, "Previous track", onClick = playback::previous)
                DrifterIconButton(
                    icon = if (state.isPlaying) DrifterIcons.Pause else DrifterIcons.Play,
                    description = if (state.isPlaying) "Pause" else "Play",
                    onClick = {
                        haptics.tick()
                        playback.togglePlayPause()
                    },
                    tint = MaterialTheme.colorScheme.primary,
                )
                DrifterIconButton(DrifterIcons.SkipNext, "Next track", onClick = playback::next)
            }
        }
    }
}

/** Kept separate so the twice-a-second position updates recompose only this thin bar. */
@Composable
private fun MiniProgress(playback: PlaybackViewModel, durationMs: Long) {
    val positionMs by playback.positionMs.collectAsStateWithLifecycle()
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp),
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}
