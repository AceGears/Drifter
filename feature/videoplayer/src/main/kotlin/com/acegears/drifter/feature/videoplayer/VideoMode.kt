package com.acegears.drifter.feature.videoplayer

import android.provider.Settings
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.rememberBackStack
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.model.VideoFolder
import com.acegears.drifter.core.model.VideoPlaylist
import com.acegears.drifter.core.model.VideoSort
import com.acegears.drifter.media.library.VideoLoadState

private object VideoRoute {
    const val HOME = "home"
    const val SEARCH = "search"
    const val HIDDEN = "hidden"
    private const val FOLDER = "folder:"

    private const val PLAYLIST = "playlist:"

    fun playlist(id: Long) = PLAYLIST + id
    fun parsePlaylist(route: String): Long? = if (route.startsWith(PLAYLIST)) route.removePrefix(PLAYLIST).toLongOrNull() else null

    fun folder(path: String) = FOLDER + path
    fun parseFolder(route: String): String? = if (route.startsWith(FOLDER)) route.removePrefix(FOLDER) else null
}

/**
 * The Video Player mode: the library of videos on this device. Choosing one opens the
 * full-screen player through [onOpenPlayer]; [onExport] starts an export of one video and
 * [onOpenExports] shows the exports list. [isActive] is true while this mode is on screen;
 * only then does it take the system back gesture.
 */
@Composable
fun VideoMode(
    isActive: Boolean,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
    onExport: (Video) -> Unit,
    onOpenExports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: VideoLibraryViewModel = viewModel()
    val player: VideoPlayerViewModel = viewModel()

    VideoAccessGate(viewModel = viewModel, modifier = modifier) {
        val ui by viewModel.ui.collectAsStateWithLifecycle()
        val stack = rememberBackStack(VideoRoute.HOME)
        BackHandler(enabled = isActive && stack.depth > 1) { stack.pop() }
        var details by remember { mutableStateOf<VideoItem?>(null) }
        var playlistsFor by remember { mutableStateOf<VideoItem?>(null) }

        // Playing a video plays the list it was chosen from, so next and previous follow that list.
        fun play(list: List<VideoItem>, item: VideoItem, fromStart: Boolean) {
            // Found by id: the item's remembered state may have changed since it was drawn.
            val index = list.indexOfFirst { it.video.id == item.video.id }
            if (index < 0) return
            player.open(list.map { it.video }, index, fromStart)
            onOpenPlayer()
        }

        fun actionsFor(list: List<VideoItem>) = VideoActions(
            onPlay = { item -> play(list, item, fromStart = false) },
            onPlayFromStart = { item -> play(list, item, fromStart = true) },
            onToggleFavorite = { item -> viewModel.setFavorite(item.video.id, !item.isFavorite) },
            onHide = { item -> viewModel.setHidden(item.video.id, true) },
            onDetails = { item -> details = item },
            onExport = { item -> onExport(item.video) },
            onPlaylists = { item -> playlistsFor = item },
            thumbnail = viewModel::thumbnail,
        )

        val route = stack.current
        val folderPath = VideoRoute.parseFolder(route)
        val playlist = VideoRoute.parsePlaylist(route)?.let { ui.playlist(it) }
        when {
            playlist != null -> PlaylistScreen(
                playlist = playlist,
                ui = ui,
                actionsFor = ::actionsFor,
                onMove = { item, by -> viewModel.moveInPlaylist(playlist.id, item.video.id, by) },
                onRemove = { item -> viewModel.setInPlaylist(playlist.id, item.video.id, false) },
                onRename = { name -> viewModel.renamePlaylist(playlist.id, name) },
                onDelete = {
                    viewModel.deletePlaylist(playlist.id)
                    stack.pop()
                },
                onBack = { stack.pop() },
            )
            // A playlist that is gone (deleted, or not read yet after a restart): its place shows the library.
            VideoRoute.parsePlaylist(route) != null && ui.loadState == VideoLoadState.READY -> LaunchedEffect(route) { stack.pop() }
            route == VideoRoute.SEARCH -> SearchScreen(ui = ui, actionsFor = ::actionsFor, onBack = { stack.pop() })
            route == VideoRoute.HIDDEN -> HiddenScreen(
                ui = ui,
                onUnhide = { item -> viewModel.setHidden(item.video.id, false) },
                thumbnail = viewModel::thumbnail,
                onBack = { stack.pop() },
            )
            folderPath != null -> FolderScreen(
                path = folderPath,
                ui = ui,
                actionsFor = ::actionsFor,
                onExclude = {
                    viewModel.setFolderExcluded(folderPath, true)
                    stack.pop()
                },
                onBack = { stack.pop() },
            )
            else -> LibraryScreen(
                ui = ui,
                viewModel = viewModel,
                actionsFor = ::actionsFor,
                onOpenFolder = { folder -> stack.push(VideoRoute.folder(folder.path)) },
                onOpenPlaylist = { opened -> stack.push(VideoRoute.playlist(opened.id)) },
                onSearch = { stack.push(VideoRoute.SEARCH) },
                onShowHidden = { stack.push(VideoRoute.HIDDEN) },
                onOpenExports = onOpenExports,
                onOpenSettings = onOpenSettings,
            )
        }
        details?.let { VideoDetailsDialog(item = it, onDismiss = { details = null }) }
        playlistsFor?.let { item ->
            VideoPlaylistsDialog(
                item = item,
                playlists = ui.playlists,
                onSet = { list, inIt -> viewModel.setInPlaylist(list.id, item.video.id, inIt) },
                onCreate = { name -> viewModel.createPlaylist(name, item.video.id) },
                onDismiss = { playlistsFor = null },
            )
        }
    }
}

@Composable
private fun LibraryScreen(
    ui: VideoLibraryUi,
    viewModel: VideoLibraryViewModel,
    actionsFor: (List<VideoItem>) -> VideoActions,
    onOpenFolder: (VideoFolder) -> Unit,
    onOpenPlaylist: (VideoPlaylist) -> Unit,
    onSearch: () -> Unit,
    onShowHidden: () -> Unit,
    onOpenExports: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = VideoTab.entries[tabIndex.coerceIn(0, VideoTab.entries.lastIndex)]
    var sortOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Videos") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                DrifterIconButton(DrifterIcons.Search, "Search videos", onClick = onSearch)
                Box {
                    DrifterIconButton(DrifterIcons.Sort, "Sort, by ${ui.sort.label}", onClick = { sortOpen = true })
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        VideoSort.entries.forEach { sort ->
                            val direction = if (ui.descending) "descending" else "ascending"
                            DropdownMenuItem(
                                text = { Text(if (sort == ui.sort) "${sort.label} ($direction)" else sort.label) },
                                leadingIcon = {
                                    if (sort == ui.sort) Icon(DrifterIcons.Check, contentDescription = "Selected", modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    // Stays open so a second tap on the same key can flip the direction.
                                    viewModel.setSort(sort)
                                },
                            )
                        }
                    }
                }
                DrifterIconButton(
                    icon = if (ui.grid) DrifterIcons.Rows else DrifterIcons.Grid,
                    description = if (ui.grid) "Show as a list" else "Show as a grid",
                    onClick = { viewModel.setGrid(!ui.grid) },
                )
                Box {
                    DrifterIconButton(DrifterIcons.More, "More", onClick = { moreOpen = true })
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Look for new videos") },
                            onClick = {
                                moreOpen = false
                                viewModel.refresh()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Hidden videos (${ui.hidden.size})") },
                            onClick = {
                                moreOpen = false
                                onShowHidden()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Exports and projects") },
                            onClick = {
                                moreOpen = false
                                onOpenExports()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Clear watch history") },
                            onClick = {
                                moreOpen = false
                                confirmClear = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            onClick = {
                                moreOpen = false
                                onOpenSettings()
                            },
                        )
                    }
                }
            },
        )
        PrimaryScrollableTabRow(selectedTabIndex = tabIndex, edgePadding = Spacing.lg, containerColor = Color.Transparent) {
            VideoTab.entries.forEachIndexed { index, entry ->
                Tab(selected = index == tabIndex, onClick = { tabIndex = index }, text = { Text(entry.label, maxLines = 1) })
            }
        }
        when {
            ui.loadState == VideoLoadState.NOT_LOADED || ui.loadState == VideoLoadState.LOADING -> Box(Modifier.fillMaxSize()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            ui.loadState == VideoLoadState.FAILED -> MessagePanel(
                icon = DrifterIcons.ModeVideo,
                title = "The video library could not be read",
                body = "Android did not return the list of videos. This is not the same as having none.",
            ) {
                FilledTonalButton(onClick = viewModel::refresh) { Text("Try again") }
            }
            tab == VideoTab.FOLDERS -> FolderList(ui.folders, onOpenFolder)
            tab == VideoTab.PLAYLISTS -> PlaylistList(ui, onOpenPlaylist, onCreate = { name -> viewModel.createPlaylist(name) })
            else -> {
                val items = ui.itemsFor(tab)
                if (items.isEmpty()) {
                    EmptyTab(tab = tab, libraryEmpty = ui.items.isEmpty())
                } else {
                    VideoCollection(videos = items, grid = ui.grid, actions = actionsFor(items))
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear watch history?",
            body = "Drifter forgets where you stopped in every video, and which you finished or played recently. " +
                "Favorites and hidden videos stay. No file is changed or deleted.",
            confirmLabel = "Clear",
            onConfirm = {
                confirmClear = false
                viewModel.clearWatchHistory()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun EmptyTab(tab: VideoTab, libraryEmpty: Boolean) {
    val (title, body) = when {
        libraryEmpty -> "No videos found" to
            "Drifter lists the videos Android knows about on this device. Videos in excluded folders and hidden videos are left out."
        tab == VideoTab.CONTINUE -> "Nothing to continue" to "Videos you stop partway through appear here."
        tab == VideoTab.MOVIES -> "No movies" to "Videos of 40 minutes or longer appear here."
        tab == VideoTab.FAVORITES -> "No favorites yet" to "Add a video to favorites from its menu or from the player."
        tab == VideoTab.RECENTLY_PLAYED -> "Nothing played yet" to "Videos you play appear here, newest first."
        tab == VideoTab.COMPLETED -> "Nothing finished yet" to "Videos you watch to the end appear here."
        else -> "Nothing here" to "There are no videos in this list."
    }
    MessagePanel(icon = DrifterIcons.ModeVideo, title = title, body = body)
}

@Composable
internal fun VideoCollection(videos: List<VideoItem>, grid: Boolean, actions: VideoActions, modifier: Modifier = Modifier) {
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = modifier.fillMaxSize(),
        ) {
            items(videos, key = { it.video.id }, contentType = { "video" }) { item -> VideoGridCard(item, actions) }
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(vertical = Spacing.sm), modifier = modifier.fillMaxSize()) {
            items(videos, key = { it.video.id }, contentType = { "video" }) { item -> VideoListRow(item, actions) }
        }
    }
}

@Composable
private fun FolderList(folders: List<VideoFolder>, onOpen: (VideoFolder) -> Unit) {
    if (folders.isEmpty()) {
        MessagePanel(icon = DrifterIcons.Folder, title = "No folders", body = "Folders that contain videos appear here.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = Spacing.sm), modifier = Modifier.fillMaxSize()) {
        items(folders, key = { it.path }, contentType = { "folder" }) { folder ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(folder) }
                    .heightIn(min = 64.dp)
                    .padding(horizontal = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Icon(DrifterIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(DrifterIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
