package com.acegears.drifter.feature.videoplayer

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.MediaAccess
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.Video

@Composable
internal fun FolderScreen(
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
internal fun SearchScreen(ui: VideoLibraryUi, actionsFor: (List<VideoItem>) -> VideoActions, onBack: () -> Unit) {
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
internal fun HiddenScreen(
    ui: VideoLibraryUi,
    onUnhide: (VideoItem) -> Unit,
    thumbnail: suspend (Video, Int) -> android.graphics.Bitmap?,
    onBack: () -> Unit,
) {
    // The thumbnail is all these rows need; they offer one action, drawn as a button.
    val actions = remember(thumbnail) { VideoActions({}, {}, {}, {}, {}, {}, {}, thumbnail) }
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
internal fun VideoAccessGate(
    viewModel: VideoLibraryViewModel,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(viewModel.access()) }
    var deniedBefore by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // What was granted is read back from Android: with a selection, "all videos" comes back refused.
        access = viewModel.access()
        if (access == MediaAccess.NONE) deniedBefore = true
        // A new selection is a different set of videos.
        if (access != MediaAccess.NONE) viewModel.refresh()
    }
    // Access can be granted or revoked in system settings while the app is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = viewModel.access() }
    val granted = access != MediaAccess.NONE
    LaunchedEffect(granted) { if (granted) viewModel.onLibraryAccessible() }

    Box(modifier = modifier.fillMaxSize()) {
        if (access == MediaAccess.SELECTED) {
            // Android 14 and later: the user chose some videos. Those are the library, and
            // the choice can be changed from here.
            // The status bar's room is taken once, here, for the note and the library beneath it.
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Drifter can see only the videos you selected.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { launcher.launch(viewModel.requiredPermissions) }) { Text("Change") }
                    }
                }
                Box(modifier = Modifier.weight(1f)) { content() }
            }
        } else if (granted) {
            content()
        } else {
            MessagePanel(
                icon = DrifterIcons.ModeVideo,
                title = "Allow access to your videos",
                body = if (deniedBefore) {
                    "Drifter cannot list your videos without this permission. If the system no longer asks, " +
                        "allow \"Photos and videos\" for Drifter in system settings."
                } else {
                    "Drifter reads the video files on this device to build your library. " +
                        "Nothing leaves your phone."
                },
                modifier = Modifier.statusBarsPadding(),
            ) {
                FilledTonalButton(onClick = { launcher.launch(viewModel.requiredPermissions) }) { Text("Allow access") }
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
