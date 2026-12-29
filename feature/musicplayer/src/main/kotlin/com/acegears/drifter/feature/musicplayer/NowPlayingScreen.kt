package com.acegears.drifter.feature.musicplayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.contentColorOn
import com.acegears.drifter.core.designsystem.rememberArtworkAccent
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.feature.visualizer.VisualizerSurface
import com.acegears.drifter.feature.visualizer.rememberMusicVisualizer
import com.acegears.drifter.media.dsp.VisualizerPlacement
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics
import com.acegears.drifter.core.model.RepeatMode
import com.acegears.drifter.media.playback.PlaybackUiState
import com.acegears.drifter.media.playback.QueueItem
import kotlinx.coroutines.delay

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** The full-screen player. Covers the whole window, including the navigation bar. */
@Composable
fun NowPlayingScreen(
    onCollapse: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback: PlaybackViewModel = viewModel()
    val state by playback.state.collectAsStateWithLifecycle()
    val isFavorite by playback.isCurrentFavorite.collectAsStateWithLifecycle()
    val haptics = rememberDrifterHaptics()
    var queueOpen by rememberSaveable { mutableStateOf(false) }

    // Nothing left to show (queue cleared): leave rather than present an empty player.
    LaunchedEffect(state.connected, state.hasMedia) {
        if (state.connected && !state.hasMedia) onCollapse()
    }

    // The screen takes its accent from the artwork, so the controls belong to the music.
    val scheme = MaterialTheme.colorScheme
    val artworkAccent = rememberArtworkAccent(state.artworkUri, scheme.background)
    val accent by animateColorAsState(
        targetValue = artworkAccent ?: scheme.primary,
        animationSpec = tween(LocalMotion.current.duration(450)),
        label = "now-playing-accent",
    )
    val adapted = remember(scheme, accent, artworkAccent) {
        if (artworkAccent == null) scheme else scheme.copy(primary = accent, onPrimary = contentColorOn(accent))
    }

    // Drawn from the sound being played; resting (and then absent) when motion is off.
    val visualizer = rememberMusicVisualizer(isPlaying = state.isPlaying)
    val aroundArtwork = visualizer.placement == VisualizerPlacement.BACKDROP

    MaterialTheme(colorScheme = adapted) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopAppBar(
                title = { Text("Now playing", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { DrifterIconButton(DrifterIcons.ChevronDown, "Close Now Playing", onClick = onCollapse) },
                actions = { DrifterIconButton(DrifterIcons.Queue, "Show queue", onClick = { queueOpen = true }) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )

            // The artwork takes whatever height is left and is fitted, never cropped.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
                contentAlignment = Alignment.Center,
            ) {
                // A visualizer that goes round the artwork is drawn behind it, and the
                // artwork steps in to leave it room.
                if (aroundArtwork) {
                    VisualizerSurface(visualizer, modifier = Modifier.fillMaxSize(), artworkInset = VISUALIZER_ROOM)
                }
                Artwork(
                    uri = state.artworkUri,
                    contentDescription = "Artwork for ${state.title}",
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .padding(if (aroundArtwork) VISUALIZER_ROOM else 0.dp)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            // Read here, in the draw phase: the artwork pulses without recomposing.
                            val scale = visualizer.artworkScale()
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
            if (visualizer.placement == VisualizerPlacement.STRIP) {
                VisualizerSurface(
                    visualizer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(VISUALIZER_STRIP_HEIGHT)
                        .padding(horizontal = Spacing.xl),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.xl, end = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOf(unknownIfEmpty(state.artist, "artist"), state.album)
                            .filter { it.isNotEmpty() }
                            .joinToString("  ·  "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DrifterIconButton(
                    icon = if (isFavorite) DrifterIcons.HeartFilled else DrifterIcons.Heart,
                    description = if (isFavorite) "Remove from favorites" else "Add to favorites",
                    onClick = {
                        haptics.tick()
                        playback.toggleFavorite()
                    },
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }

            SeekBar(playback = playback, durationMs = state.durationMs)
            TransportRow(state = state, playback = playback)
            ExtrasRow(state = state, playback = playback, onOpenEqualizer = onOpenEqualizer, onOpenLyrics = onOpenLyrics)
        }
    }
    }

    if (queueOpen) {
        QueueSheet(state = state, playback = playback, onDismiss = { queueOpen = false })
    }
}

@Composable
private fun SeekBar(playback: PlaybackViewModel, durationMs: Long) {
    val positionMs by playback.positionMs.collectAsStateWithLifecycle()
    // While the thumb is held the slider shows the finger's position, not the player's.
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val liveFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shownFraction = dragFraction ?: liveFraction
    val shownMs = (shownFraction * durationMs).toLong()

    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        Slider(
            value = shownFraction,
            onValueChange = { dragFraction = it },
            onValueChangeFinished = {
                dragFraction?.let { playback.seekTo((it * durationMs).toLong()) }
                dragFraction = null
            },
            enabled = durationMs > 0,
            modifier = Modifier.semantics {
                contentDescription = "Playback position"
                stateDescription = "${TimeFormat.duration(shownMs)} of ${TimeFormat.duration(durationMs)}"
            },
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm)) {
            Text(
                text = TimeFormat.duration(shownMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "-" + TimeFormat.duration((durationMs - shownMs).coerceAtLeast(0)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransportRow(state: PlaybackUiState, playback: PlaybackViewModel) {
    val haptics = rememberDrifterHaptics()
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // On/off is spoken and shown by icon colour; repeat-one also changes the glyph.
        DrifterIconButton(
            icon = DrifterIcons.Shuffle,
            description = if (state.shuffle) "Shuffle is on" else "Shuffle is off",
            onClick = {
                haptics.tick()
                playback.setShuffle(!state.shuffle)
            },
            tint = if (state.shuffle) active else inactive,
        )
        DrifterIconButton(
            icon = DrifterIcons.SkipPrevious,
            description = "Previous track",
            onClick = playback::previous,
            modifier = Modifier.size(56.dp),
        )
        FilledIconButton(
            onClick = {
                haptics.tick()
                playback.togglePlayPause()
            },
            modifier = Modifier.size(72.dp),
        ) {
            Icon(
                imageVector = if (state.isPlaying) DrifterIcons.Pause else DrifterIcons.Play,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                modifier = Modifier.size(34.dp),
            )
        }
        DrifterIconButton(
            icon = DrifterIcons.SkipNext,
            description = "Next track",
            onClick = playback::next,
            modifier = Modifier.size(56.dp),
        )
        DrifterIconButton(
            icon = if (state.repeatMode == RepeatMode.ONE) DrifterIcons.RepeatOne else DrifterIcons.Repeat,
            description = when (state.repeatMode) {
                RepeatMode.OFF -> "Repeat is off"
                RepeatMode.ALL -> "Repeating the queue"
                RepeatMode.ONE -> "Repeating this track"
            },
            onClick = {
                haptics.tick()
                playback.cycleRepeat()
            },
            tint = if (state.repeatMode == RepeatMode.OFF) inactive else active,
        )
    }
}

/** Secondary controls, in a row that scrolls sideways on narrow screens. */
@Composable
private fun ExtrasRow(
    state: PlaybackUiState,
    playback: PlaybackViewModel,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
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

@Composable
private fun QueueSheet(state: PlaybackUiState, playback: PlaybackViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

/** How far the artwork steps in when a visualizer is drawn round it. */
private val VISUALIZER_ROOM = 44.dp

private val VISUALIZER_STRIP_HEIGHT = 56.dp
