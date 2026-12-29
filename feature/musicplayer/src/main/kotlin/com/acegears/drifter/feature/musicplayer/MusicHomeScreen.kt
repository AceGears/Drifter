package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics
import com.acegears.drifter.media.library.ScanState

private val LIBRARY_SHORTCUTS: List<Pair<LibraryTab, ImageVector>> = listOf(
    LibraryTab.TRACKS to DrifterIcons.Track,
    LibraryTab.ALBUMS to DrifterIcons.Album,
    LibraryTab.ARTISTS to DrifterIcons.Artist,
    LibraryTab.PLAYLISTS to DrifterIcons.Playlist,
    LibraryTab.FAVORITES to DrifterIcons.Heart,
    LibraryTab.FOLDERS to DrifterIcons.Folder,
    LibraryTab.GENRES to DrifterIcons.Genre,
    LibraryTab.RECENTLY_ADDED to DrifterIcons.Recent,
)

/**
 * The music home screen: the artwork carousel, the centred track and its controls, and
 * shortcuts into the library. While something is queued the carousel is the play queue;
 * otherwise it is the whole library in its current sort order.
 */
@Composable
internal fun MusicHomeScreen(
    viewModel: LibraryViewModel,
    playback: PlaybackViewModel,
    onOpenLibrary: (LibraryTab) -> Unit,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by playback.state.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val prefs by viewModel.carousel.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val haptics = rememberDrifterHaptics()
    var browsed by rememberSaveable { mutableIntStateOf(0) }

    val library = tracks
    val fromQueue = state.hasMedia
    val items = remember(fromQueue, state.queue, library) {
        if (fromQueue) {
            state.queue.map { CarouselItem(it.title, it.artist, it.artworkUri) }
        } else {
            library.orEmpty().map { CarouselItem(it.title, it.artist, it.artworkUri) }
        }
    }
    val index = (if (fromQueue) state.queueIndex else browsed).coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val centred = items.getOrNull(index)

    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Icon(DrifterIcons.Mark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Drifter")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                DrifterIconButton(DrifterIcons.Search, "Search music", onClick = onSearch)
                HomeMenu(onRescan = viewModel::rescan, onOpenSettings = onOpenSettings)
            },
        )

        when {
            library == null && !fromQueue -> LoadingPanel(Modifier.weight(1f))
            centred == null -> MessagePanel(
                icon = DrifterIcons.ModeMusic,
                title = if (scanState is ScanState.Scanning) "Looking for music" else "No music found",
                body = if (scanState is ScanState.Scanning) {
                    "This takes a moment the first time."
                } else {
                    "Drifter shows the music files stored on this device. Add some, then scan again."
                },
                modifier = Modifier.weight(1f),
            ) {
                if (scanState !is ScanState.Scanning) {
                    FilledTonalButton(onClick = viewModel::rescan) { Text("Scan again") }
                }
            }
            else -> {
                TrackCarousel(
                    items = items,
                    currentIndex = index,
                    prefs = prefs,
                    isPlaying = state.isPlaying,
                    onSettled = { page ->
                        haptics.tick()
                        if (fromQueue) playback.selectQueueItem(page) else browsed = page
                    },
                    onTap = { page ->
                        if (fromQueue) playback.togglePlayPause() else library?.let { viewModel.play(it, page) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Text(
                    text = centred.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                )
                Text(
                    text = unknownIfEmpty(centred.artist, "artist"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                )
                Row(
                    modifier = Modifier.padding(vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    if (fromQueue) {
                        DrifterIconButton(DrifterIcons.SkipPrevious, "Previous track", onClick = playback::previous, modifier = Modifier.size(56.dp))
                        FilledIconButton(
                            onClick = {
                                haptics.tick()
                                playback.togglePlayPause()
                            },
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) DrifterIcons.Pause else DrifterIcons.Play,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        DrifterIconButton(DrifterIcons.SkipNext, "Next track", onClick = playback::next, modifier = Modifier.size(56.dp))
                    } else {
                        OutlinedButton(onClick = { library?.let(viewModel::shuffle) }) {
                            Icon(DrifterIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Shuffle all", modifier = Modifier.padding(start = Spacing.sm))
                        }
                        FilledTonalButton(onClick = { library?.let { viewModel.play(it, index) } }) {
                            Icon(DrifterIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Play", modifier = Modifier.padding(start = Spacing.sm))
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            LIBRARY_SHORTCUTS.forEach { (tab, icon) ->
                AssistChip(
                    onClick = { onOpenLibrary(tab) },
                    label = { Text(tab.label) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

@Composable
private fun HomeMenu(onRescan: () -> Unit, onOpenSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DrifterIconButton(DrifterIcons.More, "More options", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem("Scan library now", DrifterIcons.Refresh) { open = false; onRescan() }
            MenuItem("Settings", DrifterIcons.Settings) { open = false; onOpenSettings() }
        }
    }
}
