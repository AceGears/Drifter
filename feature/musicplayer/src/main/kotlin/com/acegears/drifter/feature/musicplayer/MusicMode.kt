package com.acegears.drifter.feature.musicplayer

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.rememberBackStack
import com.acegears.drifter.core.model.Track

/**
 * The Music Player mode. [isActive] is true while this mode is the one on screen; only then
 * does it take the system back gesture.
 */
@Composable
fun MusicMode(
    isActive: Boolean,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: LibraryViewModel = viewModel()
    val playback: PlaybackViewModel = viewModel()

    val currentOnMessage by rememberUpdatedState(onMessage)
    LaunchedEffect(viewModel) { viewModel.messages.collect { currentOnMessage(it) } }

    LibraryAccessGate(viewModel = viewModel, modifier = modifier) {
        val stack = rememberBackStack(MusicRoute.HOME)
        val stateHolder = rememberSaveableStateHolder()
        val goBack: () -> Unit = { stack.pop()?.let { stateHolder.removeState(it) } }
        BackHandler(enabled = isActive && stack.depth > 1, onBack = goBack)

        val playbackState by playback.state.collectAsStateWithLifecycle()
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        var playlistTarget by remember { mutableStateOf<Track?>(null) }
        var detailsTarget by remember { mutableStateOf<Track?>(null) }
        var editTarget by remember { mutableStateOf<Track?>(null) }

        val actions = remember(viewModel) {
            TrackActions(
                onPlayNext = viewModel::playNext,
                onAddToQueue = { track -> viewModel.addToQueue(listOf(track)) },
                onAddToPlaylist = { track -> playlistTarget = track },
                onToggleFavorite = { track, favorite -> viewModel.setFavorite(track.id, favorite) },
                onHide = viewModel::hide,
                onShowDetails = { track -> detailsTarget = track },
                onEdit = { track -> editTarget = track },
            )
        }

        val motion = LocalMotion.current
        AnimatedContent(
            targetState = stack.current,
            transitionSpec = { fadeIn(tween(motion.duration(180))) togetherWith fadeOut(tween(motion.duration(120))) },
            label = "music-route",
            modifier = Modifier.fillMaxSize(),
        ) { route ->
            stateHolder.SaveableStateProvider(route) {
                val collection = remember(route) { MusicRoute.parseCollection(route) }
                val libraryTab = remember(route) { MusicRoute.parseLibrary(route) }
                when {
                    route == MusicRoute.SEARCH -> SearchScreen(
                        viewModel = viewModel,
                        currentTrackId = playbackState.trackId,
                        actions = actions,
                        onBack = goBack,
                    )
                    collection != null -> CollectionScreen(
                        ref = collection,
                        viewModel = viewModel,
                        currentTrackId = playbackState.trackId,
                        actions = actions,
                        onBack = goBack,
                    )
                    libraryTab != null -> LibraryHome(
                        viewModel = viewModel,
                        currentTrackId = playbackState.trackId,
                        actions = actions,
                        initialTab = libraryTab,
                        onBack = goBack,
                        onOpen = { ref -> stack.push(MusicRoute.collection(ref)) },
                        onSearch = { stack.push(MusicRoute.SEARCH) },
                        onOpenSettings = onOpenSettings,
                    )
                    else -> MusicHomeScreen(
                        viewModel = viewModel,
                        playback = playback,
                        onOpenLibrary = { tab -> stack.push(MusicRoute.library(tab)) },
                        onSearch = { stack.push(MusicRoute.SEARCH) },
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
        }

        playlistTarget?.let { track ->
            AddToPlaylistDialog(
                playlists = playlists.orEmpty(),
                onPick = { playlist ->
                    playlistTarget = null
                    viewModel.addToPlaylist(playlist, listOf(track.id))
                },
                onCreate = { name ->
                    playlistTarget = null
                    viewModel.createPlaylist(name, listOf(track.id))
                },
                onDismiss = { playlistTarget = null },
            )
        }
        detailsTarget?.let { track ->
            TrackDetailsDialog(track = track, onDismiss = { detailsTarget = null })
        }
        editTarget?.let { track ->
            TrackEditDialog(track = track, viewModel = viewModel, onDismiss = { editTarget = null })
        }
    }
}

/**
 * Shows [content] once the app may read the music library, and otherwise explains why access
 * is needed and offers to grant it. The permission is requested only when the user asks.
 */
@Composable
private fun LibraryAccessGate(
    viewModel: LibraryViewModel,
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
                icon = DrifterIcons.ModeMusic,
                title = "Allow access to your music",
                body = if (deniedBefore) {
                    "Drifter cannot list your music without this permission. If the system no longer asks, " +
                        "allow \"Music and audio\" for Drifter in system settings."
                } else {
                    "Drifter reads the audio files on this device to build your library. " +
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
