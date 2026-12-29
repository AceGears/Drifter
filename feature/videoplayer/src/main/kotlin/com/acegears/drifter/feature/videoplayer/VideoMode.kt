package com.acegears.drifter.feature.videoplayer

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import com.acegears.drifter.core.model.VideoSort
import com.acegears.drifter.media.library.VideoLoadState

private object VideoRoute {
    const val HOME = "home"
    const val SEARCH = "search"
    const val HIDDEN = "hidden"
    private const val FOLDER = "folder:"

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
            thumbnail = viewModel::thumbnail,
        )

        val route = stack.current
        val folderPath = VideoRoute.parseFolder(route)
        when {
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
                onSearch = { stack.push(VideoRoute.SEARCH) },
                onShowHidden = { stack.push(VideoRoute.HIDDEN) },
                onOpenExports = onOpenExports,
                onOpenSettings = onOpenSettings,
            )
        }
        details?.let { VideoDetailsDialog(item = it, onDismiss = { details = null }) }
    }
}

@Composable
private fun LibraryScreen(
    ui: VideoLibraryUi,
    viewModel: VideoLibraryViewModel,
    actionsFor: (List<VideoItem>) -> VideoActions,
    onOpenFolder: (VideoFolder) -> Unit,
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
        ScrollableTabRow(selectedTabIndex = tabIndex, edgePadding = Spacing.lg, containerColor = Color.Transparent) {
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
private fun VideoCollection(videos: List<VideoItem>, grid: Boolean, actions: VideoActions, modifier: Modifier = Modifier) {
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

@Composable
private fun FolderScreen(
    path: String,
    ui: VideoLibraryUi,
    actionsFor: (List<VideoItem>) -> VideoActions,
    onExclude: () -> Unit,
    onBack: () -> Unit,
) {
    val items = ui.inFolder(path)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmExclude by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(path.substringAfterLast('/').ifEmpty { path }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                Box {
                    DrifterIconButton(DrifterIcons.More, "More", onClick = { menuOpen = true })
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Leave this folder out of the library") },
                            onClick = {
                                menuOpen = false
                                confirmExclude = true
                            },
                        )
                    }
                }
            },
        )
        if (items.isEmpty()) {
            MessagePanel(icon = DrifterIcons.Folder, title = "No videos here", body = "This folder has no videos that are shown in the library.")
        } else {
            VideoCollection(videos = items, grid = ui.grid, actions = actionsFor(items))
        }
    }
    if (confirmExclude) {
        ConfirmDialog(
            title = "Leave this folder out?",
            body = "Videos in $path will no longer be listed in Drifter. Nothing is deleted or moved. " +
                "You can bring the folder back in Settings, under Video library.",
            confirmLabel = "Leave out",
            onConfirm = {
                confirmExclude = false
                onExclude()
            },
            onDismiss = { confirmExclude = false },
        )
    }
}

@Composable
private fun SearchScreen(ui: VideoLibraryUi, actionsFor: (List<VideoItem>) -> VideoActions, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, ui.items) { ui.search(query) }
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    placeholder = { Text("Search videos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(end = Spacing.sm),
                )
            },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        when {
            query.isBlank() -> MessagePanel(
                icon = DrifterIcons.Search,
                title = "Search your videos",
                body = "Type part of a title, a file name or a folder name.",
            )
            results.isEmpty() -> MessagePanel(icon = DrifterIcons.Search, title = "No matches", body = "No video matches \"${query.trim()}\".")
            else -> VideoCollection(videos = results, grid = false, actions = actionsFor(results))
        }
    }
}

@Composable
private fun HiddenScreen(
    ui: VideoLibraryUi,
    onUnhide: (VideoItem) -> Unit,
    thumbnail: suspend (Video, Int) -> android.graphics.Bitmap?,
    onBack: () -> Unit,
) {
    // The thumbnail is all these rows need; they offer one action, drawn as a button.
    val actions = remember(thumbnail) { VideoActions({}, {}, {}, {}, {}, {}, thumbnail) }
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Hidden videos") },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        if (ui.hidden.isEmpty()) {
            MessagePanel(
                icon = DrifterIcons.Hide,
                title = "No hidden videos",
                body = "Videos you hide from their menu are kept out of every list and appear here. Hiding never deletes a file.",
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = Spacing.sm), modifier = Modifier.fillMaxSize()) {
                items(ui.hidden, key = { it.video.id }, contentType = { "hidden" }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        VideoThumbnail(item, actions, Modifier.width(96.dp))
                        Text(
                            item.video.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUnhide(item) }) { Text("Show again") }
                    }
                }
            }
        }
    }
}

/**
 * Shows [content] once the app may read the video library, and otherwise explains why access
 * is needed and offers to grant it. The permission is requested only when the user asks.
 */
@Composable
private fun VideoAccessGate(
    viewModel: VideoLibraryViewModel,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(viewModel.hasPermission()) }
    var deniedBefore by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) deniedBefore = true
    }
    // Access can be granted or revoked in system settings while the app is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = viewModel.hasPermission() }
    LaunchedEffect(granted) { if (granted) viewModel.onLibraryAccessible() }

    Box(modifier = modifier.fillMaxSize()) {
        if (granted) {
            content()
        } else {
            MessagePanel(
                icon = DrifterIcons.ModeVideo,
                title = "Allow access to your videos",
                body = if (deniedBefore) {
                    "Drifter cannot list your videos without this permission. If the system no longer asks, " +
                        "allow \"Photos and videos\" for Drifter in system settings, with access to all of them."
                } else {
                    "Drifter reads the video files on this device to build your library. " +
                        "Nothing leaves your phone."
                },
                modifier = Modifier.statusBarsPadding(),
            ) {
                FilledTonalButton(onClick = { launcher.launch(viewModel.requiredPermission) }) { Text("Allow access") }
                if (deniedBefore) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        },
                    ) { Text("Open system settings") }
                }
            }
        }
    }
}
