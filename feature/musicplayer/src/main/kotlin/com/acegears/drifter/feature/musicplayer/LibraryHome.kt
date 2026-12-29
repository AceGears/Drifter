package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics
import com.acegears.drifter.core.model.Album
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.core.model.TrackSort
import com.acegears.drifter.media.library.ScanState
import kotlinx.coroutines.launch

internal enum class LibraryTab(val label: String) {
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    GENRES("Genres"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites"),
    RECENTLY_ADDED("Recently added"),
    RECENTLY_PLAYED("Recently played"),
    MOST_PLAYED("Most played"),
}

private fun TrackSort.label(): String = when (this) {
    TrackSort.TITLE -> "Title"
    TrackSort.ARTIST -> "Artist"
    TrackSort.ALBUM -> "Album"
    TrackSort.DATE_ADDED -> "Newest first"
    TrackSort.DURATION -> "Longest first"
}

@Composable
internal fun LibraryHome(
    viewModel: LibraryViewModel,
    currentTrackId: Long,
    actions: TrackActions,
    initialTab: LibraryTab,
    onBack: () -> Unit,
    onOpen: (CollectionRef) -> Unit,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(initialTab.ordinal) }
    val tab = LibraryTab.entries[tabIndex.coerceIn(0, LibraryTab.entries.lastIndex)]
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val haptics = rememberDrifterHaptics()
    val scope = rememberCoroutineScope()
    var duplicates by remember { mutableStateOf<List<List<Track>>?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Library") },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                DrifterIconButton(DrifterIcons.Search, "Search music", onClick = onSearch)
                if (tab == LibraryTab.TRACKS) SortMenu(viewModel)
                HomeOverflowMenu(
                    onRescan = viewModel::rescan,
                    onFindDuplicates = { scope.launch { duplicates = viewModel.findDuplicates() } },
                    onOpenSettings = onOpenSettings,
                )
            },
        )
        if (scanState is ScanState.Scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        PrimaryScrollableTabRow(
            selectedTabIndex = tabIndex,
            edgePadding = Spacing.lg,
            containerColor = Color.Transparent,
            divider = {},
        ) {
            LibraryTab.entries.forEachIndexed { index, entry ->
                Tab(
                    selected = index == tabIndex,
                    onClick = {
                        tabIndex = index
                        haptics.tick()
                    },
                    text = { Text(entry.label, maxLines = 1) },
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            when (tab) {
                LibraryTab.TRACKS -> {
                    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
                    val failure = scanState as? ScanState.Failed
                    TrackList(
                        tracks = tracks,
                        favoriteIds = favoriteIds,
                        currentTrackId = currentTrackId,
                        actions = actions,
                        onPlay = viewModel::play,
                        onShuffle = viewModel::shuffle,
                        emptyIcon = DrifterIcons.Track,
                        emptyTitle = when {
                            failure != null -> "The library could not be updated"
                            scanState is ScanState.Scanning -> "Looking for music"
                            else -> "No music found"
                        },
                        emptyBody = when {
                            failure != null -> failure.reason
                            scanState is ScanState.Scanning -> "This takes a moment the first time."
                            else -> "Drifter shows the music files stored on this device. Add some, then scan again."
                        },
                        emptyActions = {
                            if (scanState !is ScanState.Scanning) {
                                FilledTonalButton(onClick = viewModel::rescan) { Text("Scan again") }
                            }
                        },
                    )
                }
                LibraryTab.ALBUMS -> AlbumGrid(viewModel, onOpen)
                LibraryTab.ARTISTS -> {
                    val artists by viewModel.artists.collectAsStateWithLifecycle()
                    GroupList(
                        groups = artists,
                        emptyTitle = "No artists yet",
                        key = { it.name },
                    ) { artist ->
                        val name = unknownIfEmpty(artist.name, "artist")
                        GroupRow(
                            icon = DrifterIcons.Artist,
                            title = name,
                            subtitle = (if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums") +
                                "  ·  " + trackCountLabel(artist.trackCount),
                            onClick = { onOpen(CollectionRef(CollectionKind.ARTIST, artist.name, name)) },
                        )
                    }
                }
                LibraryTab.GENRES -> {
                    val genres by viewModel.genres.collectAsStateWithLifecycle()
                    GroupList(
                        groups = genres,
                        emptyTitle = "No genres found",
                        emptyBody = "Genres come from your files' tags, and need Android 11 or newer.",
                        key = { it.name },
                    ) { genre ->
                        GroupRow(
                            icon = DrifterIcons.Genre,
                            title = genre.name,
                            subtitle = trackCountLabel(genre.trackCount),
                            onClick = { onOpen(CollectionRef(CollectionKind.GENRE, genre.name, genre.name)) },
                        )
                    }
                }
                LibraryTab.FOLDERS -> {
                    val folders by viewModel.folders.collectAsStateWithLifecycle()
                    GroupList(
                        groups = folders,
                        emptyTitle = "No folders yet",
                        key = { it.path },
                    ) { folder ->
                        GroupRow(
                            icon = DrifterIcons.Folder,
                            title = folder.name,
                            subtitle = folder.path + "  ·  " + trackCountLabel(folder.trackCount),
                            onClick = { onOpen(CollectionRef(CollectionKind.FOLDER, folder.path, folder.name)) },
                        )
                    }
                }
                LibraryTab.PLAYLISTS -> PlaylistsTab(viewModel, onOpen)
                LibraryTab.FAVORITES -> {
                    val tracks by viewModel.favorites.collectAsStateWithLifecycle()
                    TrackList(
                        tracks = tracks,
                        favoriteIds = favoriteIds,
                        currentTrackId = currentTrackId,
                        actions = actions,
                        onPlay = viewModel::play,
                        onShuffle = viewModel::shuffle,
                        emptyIcon = DrifterIcons.Heart,
                        emptyTitle = "No favorites yet",
                        emptyBody = "Use a track's menu, or the heart on the Now Playing screen, to add one.",
                    )
                }
                LibraryTab.RECENTLY_ADDED -> {
                    val tracks by viewModel.recentlyAdded.collectAsStateWithLifecycle()
                    TrackList(
                        tracks = tracks,
                        favoriteIds = favoriteIds,
                        currentTrackId = currentTrackId,
                        actions = actions,
                        onPlay = viewModel::play,
                        onShuffle = viewModel::shuffle,
                        emptyIcon = DrifterIcons.Recent,
                        emptyTitle = "Nothing added yet",
                        emptyBody = "The newest files on this device appear here.",
                    )
                }
                LibraryTab.RECENTLY_PLAYED -> {
                    val tracks by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
                    TrackList(
                        tracks = tracks,
                        favoriteIds = favoriteIds,
                        currentTrackId = currentTrackId,
                        actions = actions,
                        onPlay = viewModel::play,
                        onShuffle = viewModel::shuffle,
                        emptyIcon = DrifterIcons.Recent,
                        emptyTitle = "Nothing played yet",
                        emptyBody = "Tracks you play appear here, most recent first.",
                    )
                }
                LibraryTab.MOST_PLAYED -> {
                    val tracks by viewModel.mostPlayed.collectAsStateWithLifecycle()
                    TrackList(
                        tracks = tracks,
                        favoriteIds = favoriteIds,
                        currentTrackId = currentTrackId,
                        actions = actions,
                        onPlay = viewModel::play,
                        onShuffle = viewModel::shuffle,
                        emptyIcon = DrifterIcons.Recent,
                        emptyTitle = "No play counts yet",
                        emptyBody = "A track is counted each time it plays to the end.",
                    )
                }
            }
        }
    }

    duplicates?.let { groups ->
        DuplicatesDialog(
            groups = groups,
            onHide = { track ->
                viewModel.hide(track)
                duplicates = groups.map { group -> group.filter { it.id != track.id } }.filter { it.size > 1 }
            },
            onDismiss = { duplicates = null },
        )
    }
}

@Composable
private fun SortMenu(viewModel: LibraryViewModel) {
    val current by viewModel.trackSort.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box {
        DrifterIconButton(DrifterIcons.Sort, "Sort tracks, currently by ${current.label()}", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TrackSort.entries.forEach { sort ->
                MenuItem(
                    label = sort.label(),
                    icon = if (sort == current) DrifterIcons.Check else DrifterIcons.Sort,
                ) {
                    open = false
                    viewModel.setSort(sort)
                }
            }
        }
    }
}

@Composable
private fun HomeOverflowMenu(onRescan: () -> Unit, onFindDuplicates: () -> Unit, onOpenSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DrifterIconButton(DrifterIcons.More, "More options", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem("Scan library now", DrifterIcons.Refresh) { open = false; onRescan() }
            MenuItem("Find duplicates", DrifterIcons.Track) { open = false; onFindDuplicates() }
            MenuItem("Settings", DrifterIcons.Settings) { open = false; onOpenSettings() }
        }
    }
}

@Composable
private fun <T> GroupList(
    groups: List<T>?,
    emptyTitle: String,
    key: (T) -> Any,
    emptyBody: String = "They appear once your library has music in it.",
    row: @Composable (T) -> Unit,
) {
    when {
        groups == null -> LoadingPanel()
        groups.isEmpty() -> MessagePanel(icon = DrifterIcons.Album, title = emptyTitle, body = emptyBody)
        else -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.lg)) {
            items(groups, key = key) { group -> row(group) }
        }
    }
}

@Composable
private fun AlbumGrid(viewModel: LibraryViewModel, onOpen: (CollectionRef) -> Unit) {
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val loaded = albums
    when {
        loaded == null -> LoadingPanel()
        loaded.isEmpty() -> MessagePanel(
            icon = DrifterIcons.Album,
            title = "No albums yet",
            body = "They appear once your library has music in it.",
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            items(loaded, key = { it.id }) { album -> AlbumCard(album, onOpen) }
        }
    }
}

@Composable
private fun AlbumCard(album: Album, onOpen: (CollectionRef) -> Unit) {
    val title = unknownIfEmpty(album.title, "album")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open album") {
                onOpen(CollectionRef(CollectionKind.ALBUM, album.id.toString(), title))
            },
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Artwork(
            uri = album.artworkUri,
            contentDescription = null,
            fallback = DrifterIcons.Album,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Text(text = title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = unknownIfEmpty(album.artist, "artist") + "  ·  " + trackCountLabel(album.trackCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
