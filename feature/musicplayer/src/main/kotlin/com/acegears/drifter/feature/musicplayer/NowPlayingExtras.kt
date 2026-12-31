package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.PlaybackUiState
import kotlinx.coroutines.delay

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** Secondary controls, in a row that scrolls sideways on narrow screens. */
@Composable
internal fun ExtrasRow(
    state: PlaybackUiState,
    playback: PlaybackViewModel,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenBookmarks: () -> Unit,
) {
    val bookmarks by playback.bookmarks.collectAsStateWithLifecycle()
    val sleepEndsAt by playback.sleepTimerEndsAtMs.collectAsStateWithLifecycle()
    val loop by playback.abRepeat.collectAsStateWithLifecycle()
    // Re-read the clock every few seconds so the remaining time stays current.
    val now by produceState(System.currentTimeMillis(), sleepEndsAt) {
        while (sleepEndsAt != null) {
            value = System.currentTimeMillis()
            delay(5_000)
        }
    }
    val semitones = pitchToSemitones(state.pitch)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        AssistChip(
            onClick = onOpenLyrics,
            label = { Text("Lyrics") },
            leadingIcon = { Icon(DrifterIcons.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        AssistChip(
            onClick = onOpenEqualizer,
            label = { Text("Equalizer") },
            leadingIcon = { Icon(DrifterIcons.Equalizer, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        AssistChip(
            onClick = onOpenBookmarks,
            label = { Text(if (bookmarks.isEmpty()) "Bookmarks" else "Bookmarks · ${bookmarks.size}") },
            leadingIcon = { Icon(DrifterIcons.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        MenuChip(
            icon = DrifterIcons.Speed,
            label = "Speed ${speedLabel(state.speed)}",
            options = SPEEDS.map { speedLabel(it) to it },
            selected = state.speed,
            onSelect = playback::setSpeed,
        )
        MenuChip(
            icon = DrifterIcons.Pitch,
            label = "Pitch ${signed(semitones)}",
            options = (4 downTo -4).map { (signed(it) + if (it == 1 || it == -1) " semitone" else " semitones") to it },
            selected = semitones,
            onSelect = { playback.setPitch(semitonesToPitch(it)) },
        )
        MenuChip(
            icon = DrifterIcons.Timer,
            label = sleepEndsAt?.let { "Sleep in ${remainingMinutes(it, now)} min" } ?: "Sleep timer",
            options = listOf("Off" to 0, "5 minutes" to 5, "15 minutes" to 15, "30 minutes" to 30, "45 minutes" to 45, "1 hour" to 60),
            selected = if (sleepEndsAt == null) 0 else null,
            onSelect = { minutes -> if (minutes == 0) playback.cancelSleepTimer() else playback.startSleepTimer(minutes) },
        )
        AssistChip(
            onClick = playback::cycleAbRepeat,
            label = {
                Text(
                    when {
                        loop == null -> "A–B repeat"
                        loop?.endMs == null -> "A set · tap to set B"
                        else -> "Repeating A–B · tap to stop"
                    },
                )
            },
            leadingIcon = { Icon(DrifterIcons.Repeat, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
    }
}

/** A chip that opens a menu of [options]; the current one, if any, is ticked. */
@Composable
private fun <T> MenuChip(
    icon: ImageVector,
    label: String,
    options: List<Pair<String, T>>,
    selected: T?,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(label) },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, value) ->
                MenuItem(label = text, icon = if (value == selected) DrifterIcons.Check else icon) {
                    open = false
                    onSelect(value)
                }
            }
        }
    }
}

private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString()

private fun remainingMinutes(endsAtMs: Long, nowMs: Long): Long = ((endsAtMs - nowMs).coerceAtLeast(0) + 59_999) / 60_000

private fun speedLabel(speed: Float): String {
    val text = if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
    return "$text×"
}
