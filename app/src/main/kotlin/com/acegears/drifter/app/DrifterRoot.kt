package com.acegears.drifter.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.AmbienceLayer
import com.acegears.drifter.core.designsystem.BackdropLayer
import com.acegears.drifter.core.designsystem.BackdropPicture
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.LocalThemeSpec
import com.acegears.drifter.core.designsystem.TabLabel
import com.acegears.drifter.core.designsystem.icon
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.feature.export.ExportSetupScreen
import com.acegears.drifter.feature.export.ExportSetupViewModel
import com.acegears.drifter.feature.export.ExportsScreen
import com.acegears.drifter.feature.musiceditor.AudioEditorScreen
import com.acegears.drifter.feature.musiceditor.AudioEditorViewModel
import com.acegears.drifter.feature.musiceditor.MusicEditorMode
import com.acegears.drifter.feature.musiceditor.RecorderScreen
import com.acegears.drifter.feature.musicplayer.EqualizerScreen
import com.acegears.drifter.feature.musicplayer.LyricsScreen
import com.acegears.drifter.feature.musicplayer.MiniPlayer
import com.acegears.drifter.feature.musicplayer.MusicMode
import com.acegears.drifter.feature.musicplayer.NowPlayingScreen
import com.acegears.drifter.feature.musicplayer.PlaybackViewModel
import com.acegears.drifter.feature.settings.SettingsScreen
import com.acegears.drifter.feature.videoeditor.VideoEditorMode
import com.acegears.drifter.feature.videoeditor.VideoEditorScreen
import com.acegears.drifter.feature.videoeditor.VideoEditorViewModel
import com.acegears.drifter.feature.videoplayer.VideoMode
import com.acegears.drifter.feature.videoplayer.VideoPlayerScreen
import com.acegears.drifter.feature.videoplayer.VideoPlayerViewModel
import kotlinx.coroutines.launch

/** Full-screen surfaces that sit above the four modes. */
internal enum class Overlay {
    NOW_PLAYING, SETTINGS, EQUALIZER, LYRICS, EXPORTS, VIDEO_EDITOR, EXPORT_SETUP, RECORDER,
    TEXT_TO_SPEECH, SCREEN_RECORDER, CAMERA, AUDIO_EDITOR, VIDEO,
}

/**
 * The app frame: four modes side by side in a pager, the bottom bar that selects them, the
 * mini player above it, and the overlays (Now Playing, Settings, the video player…) on top
 * of everything.
 */
@Composable
fun DrifterRoot(
    preferences: UserPreferences,
    ambienceShown: Boolean,
    ambienceEvery: Int,
    backdrop: BackdropPicture?,
    versionName: String,
    onModeShown: (AppMode) -> Unit,
) {
    val modes = AppMode.entries
    val tabLabels = remember { modes.map { it.shortLabel } }
    val pagerState = rememberPagerState(initialPage = preferences.startMode.ordinal) { modes.size }
    val scope = rememberCoroutineScope()
    val haptics = rememberDrifterHaptics()
    val motion = LocalMotion.current
    val snackbar = remember { SnackbarHostState() }
    // Overlays stack: the equaliser can open on top of Now Playing or Settings, and back
    // returns to whichever was underneath.
    var overlays by rememberSaveable { mutableStateOf(listOf<Overlay>()) }
    val open: (Overlay) -> Unit = { overlay -> if (overlay !in overlays) overlays = overlays + overlay }
    val close: (Overlay) -> Unit = { overlay -> overlays = overlays - overlay }
    val playback: PlaybackViewModel = viewModel()
    val videoPlayer: VideoPlayerViewModel = viewModel()
    val exportSetup: ExportSetupViewModel = viewModel()
    val audioEditor: AudioEditorViewModel = viewModel()
    val videoEditor: VideoEditorViewModel = viewModel()
    val currentOnModeShown by rememberUpdatedState(onModeShown)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { currentOnModeShown(modes[it]) }
    }
    LaunchedEffect(playback) {
        playback.errors.collect { snackbar.say(it) }
    }
    LaunchedEffect(videoPlayer) {
        videoPlayer.messages.collect { snackbar.say(it) }
    }
    LaunchedEffect(videoEditor) {
        videoEditor.messages.collect { snackbar.say(it) }
    }
    // The export setup edits the same project as the Video Editor beneath it. When it is
    // left, the editor takes over what was changed there, so its next save keeps it.
    val topBefore = remember { mutableStateOf<Overlay?>(null) }
    LaunchedEffect(overlays) {
        val top = overlays.lastOrNull()
        if (topBefore.value == Overlay.EXPORT_SETUP && top == Overlay.VIDEO_EDITOR) {
            exportSetup.ui.value.project?.let(videoEditor::adopt)
        }
        topBefore.value = top
    }
    val showMessage: (String) -> Unit = remember(scope, snackbar) {
        { message: String ->
            scope.launch { snackbar.say(message) }
        }
    }
    val openSettings = { open(Overlay.SETTINGS) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Behind the modes, which are see-through; every overlay covers it, so it is never
        // over a video or the camera's picture. A picture of the user's takes the ambience's
        // place: the two together would be more than the words over them were checked against.
        if (backdrop != null) {
            BackdropLayer(backdrop, LocalThemeSpec.current, Modifier.fillMaxSize().clearAndSetSemantics { })
        } else if (ambienceShown) {
            // Under an overlay it stands still.
            AmbienceLayer(
                spec = LocalThemeSpec.current,
                moving = ambienceEvery > 0 && overlays.isEmpty(),
                every = ambienceEvery,
                modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
            )
        }
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                Column {
                    MiniPlayer(onExpand = { open(Overlay.NOW_PLAYING) })
                    NavigationBar {
                        modes.forEachIndexed { index, mode ->
                            NavigationBarItem(
                                selected = pagerState.currentPage == index,
                                onClick = {
                                    haptics.tick()
                                    scope.launch {
                                        if (motion.enabled && !motion.reduced) {
                                            pagerState.animateScrollToPage(index)
                                        } else {
                                            pagerState.scrollToPage(index)
                                        }
                                    }
                                },
                                icon = {
                                    // With a visible label the icon needs no spoken name of its own.
                                    Icon(
                                        imageVector = mode.icon,
                                        contentDescription = if (preferences.showNavLabels) null else mode.label,
                                    )
                                },
                                label = if (preferences.showNavLabels) {
                                    { TabLabel(mode.shortLabel, all = tabLabels) }
                                } else {
                                    null
                                },
                                alwaysShowLabel = preferences.showNavLabels,
                            )
                        }
                    }
                }
            },
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                // Swiping between modes is off while an overlay covers them.
                userScrollEnabled = overlays.isEmpty(),
                key = { modes[it].name },
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) { page ->
                when (modes[page]) {
                    AppMode.MUSIC_PLAYER -> MusicMode(
                        isActive = pagerState.currentPage == page && overlays.isEmpty(),
                        onOpenSettings = openSettings,
                        onMessage = showMessage,
                    )
                    AppMode.MUSIC_EDITOR -> MusicEditorMode(
                        isActive = pagerState.currentPage == page && overlays.isEmpty(),
                        onOpenSettings = openSettings,
                        onOpenExports = { open(Overlay.EXPORTS) },
                        onOpenRecorder = { open(Overlay.RECORDER) },
                        onOpenTextToSpeech = { open(Overlay.TEXT_TO_SPEECH) },
                        onEditSource = { uri, name ->
                            audioEditor.openSource(uri, name)
                            open(Overlay.AUDIO_EDITOR)
                        },
                        onEditProject = { id ->
                            audioEditor.openProject(id)
                            open(Overlay.AUDIO_EDITOR)
                        },
                    )
                    AppMode.VIDEO_PLAYER -> VideoMode(
                        isActive = pagerState.currentPage == page && overlays.isEmpty(),
                        onOpenSettings = openSettings,
                        onOpenPlayer = { open(Overlay.VIDEO) },
                        onExport = { video ->
                            exportSetup.startFor(video)
                            open(Overlay.EXPORT_SETUP)
                        },
                        onOpenExports = { open(Overlay.EXPORTS) },
                    )
                    AppMode.VIDEO_EDITOR -> VideoEditorMode(
                        isActive = pagerState.currentPage == page && overlays.isEmpty(),
                        onOpenSettings = openSettings,
                        onOpenExports = { open(Overlay.EXPORTS) },
                        onNewProject = { videos ->
                            videoEditor.newProject(videos)
                            open(Overlay.VIDEO_EDITOR)
                        },
                        onNewProjectFromFiles = { uris ->
                            videoEditor.newProjectFromFiles(uris)
                            open(Overlay.VIDEO_EDITOR)
                        },
                        onOpenProject = { id ->
                            videoEditor.openProject(id)
                            open(Overlay.VIDEO_EDITOR)
                        },
                        onQuickExport = { video ->
                            exportSetup.startFor(video)
                            open(Overlay.EXPORT_SETUP)
                        },
                        onOpenScreenRecorder = { open(Overlay.SCREEN_RECORDER) },
                        onOpenCamera = { open(Overlay.CAMERA) },
                        onOpenTextToSpeech = { open(Overlay.TEXT_TO_SPEECH) },
                    )
                }
            }
        }

        val slide = motion.enabled && !motion.reduced
        AnimatedVisibility(
            visible = Overlay.NOW_PLAYING in overlays,
            enter = when {
                !motion.enabled -> EnterTransition.None
                slide -> slideInVertically(tween(motion.duration(280))) { it } + fadeIn(tween(motion.duration(200)))
                else -> fadeIn(tween(motion.duration(200)))
            },
            exit = when {
                !motion.enabled -> ExitTransition.None
                slide -> slideOutVertically(tween(motion.duration(240))) { it } + fadeOut(tween(motion.duration(200)))
                else -> fadeOut(tween(motion.duration(200)))
            },
        ) {
            NowPlayingScreen(
                onCollapse = { close(Overlay.NOW_PLAYING) },
                onOpenEqualizer = { open(Overlay.EQUALIZER) },
                onOpenLyrics = { open(Overlay.LYRICS) },
            )
        }
        val overlayEnter = if (motion.enabled) fadeIn(tween(motion.duration(200))) else EnterTransition.None
        val overlayExit = if (motion.enabled) fadeOut(tween(motion.duration(160))) else ExitTransition.None
        AnimatedVisibility(visible = Overlay.SETTINGS in overlays, enter = overlayEnter, exit = overlayExit) {
            SettingsScreen(
                versionName = versionName,
                onBack = { close(Overlay.SETTINGS) },
                onOpenEqualizer = { open(Overlay.EQUALIZER) },
                onOpenExports = { open(Overlay.EXPORTS) },
            )
        }
        AnimatedVisibility(visible = Overlay.EQUALIZER in overlays, enter = overlayEnter, exit = overlayExit) {
            EqualizerScreen(onBack = { close(Overlay.EQUALIZER) })
        }
        AnimatedVisibility(visible = Overlay.LYRICS in overlays, enter = overlayEnter, exit = overlayExit) {
            LyricsScreen(onBack = { close(Overlay.LYRICS) }, onMessage = showMessage)
        }

        // Overlays are drawn in the order written here, so one that opens from another comes
        // after it: the Video Editor after the exports list, export setup after both, the
        // video player last.
        AnimatedVisibility(visible = Overlay.EXPORTS in overlays, enter = overlayEnter, exit = overlayExit) {
            ExportsScreen(
                onBack = { close(Overlay.EXPORTS) },
                onOpenProject = { id, musicEditor ->
                    if (musicEditor) {
                        audioEditor.openProject(id)
                        open(Overlay.AUDIO_EDITOR)
                    } else {
                        exportSetup.openProject(id)
                        open(Overlay.EXPORT_SETUP)
                    }
                },
                onOpenVideoProject = { id ->
                    videoEditor.openProject(id)
                    open(Overlay.VIDEO_EDITOR)
                },
                onPlayVideo = { job ->
                    val name = job.outputName.ifEmpty { job.title }
                    // An export saved outside the media library has no library id (-1): it
                    // plays, but no position or favourite is remembered for it.
                    val video = Video(
                        id = job.mediaStoreId,
                        uri = job.outputUri,
                        title = name.substringBeforeLast('.'),
                        fileName = name,
                        folderPath = "",
                        durationMs = job.durationMs,
                        width = 0,
                        height = 0,
                        sizeBytes = job.sizeBytes,
                        mimeType = "video/mp4",
                        dateAddedSec = job.finishedAtMs / 1000,
                        dateModifiedSec = job.finishedAtMs / 1000,
                    )
                    videoPlayer.open(listOf(video), 0)
                    open(Overlay.VIDEO)
                },
                onMessage = showMessage,
            )
        }
        AnimatedVisibility(visible = Overlay.VIDEO_EDITOR in overlays, enter = overlayEnter, exit = overlayExit) {
            VideoEditorScreen(
                isCovered = overlays.lastOrNull() != Overlay.VIDEO_EDITOR,
                onClose = { close(Overlay.VIDEO_EDITOR) },
                onExport = { id ->
                    exportSetup.openProject(id)
                    open(Overlay.EXPORT_SETUP)
                },
            )
        }
        AnimatedVisibility(visible = Overlay.EXPORT_SETUP in overlays, enter = overlayEnter, exit = overlayExit) {
            ExportSetupScreen(
                onClose = { close(Overlay.EXPORT_SETUP) },
                onExportStarted = {
                    // The exports list lies beneath the Video Editor, so the editor is left
                    // too; its project is saved and can be continued from that list.
                    overlays = overlays - Overlay.EXPORT_SETUP - Overlay.VIDEO_EDITOR
                    open(Overlay.EXPORTS)
                },
            )
        }
        AnimatedVisibility(visible = Overlay.RECORDER in overlays, enter = overlayEnter, exit = overlayExit) {
            RecorderScreen(
                onClose = { close(Overlay.RECORDER) },
                onEdit = { saved ->
                    audioEditor.openSource(saved.uri, saved.name)
                    close(Overlay.RECORDER)
                    open(Overlay.AUDIO_EDITOR)
                },
            )
        }
        RecordingOverlays(
            overlays = overlays,
            open = open,
            close = close,
            enter = overlayEnter,
            exit = overlayExit,
            audioEditor = audioEditor,
            videoEditor = videoEditor,
            videoPlayer = videoPlayer,
        )
        AnimatedVisibility(visible = Overlay.AUDIO_EDITOR in overlays, enter = overlayEnter, exit = overlayExit) {
            AudioEditorScreen(
                onClose = { close(Overlay.AUDIO_EDITOR) },
                onExportStarted = {
                    close(Overlay.AUDIO_EDITOR)
                    open(Overlay.EXPORTS)
                },
                onMessage = showMessage,
            )
        }
        AnimatedVisibility(visible = Overlay.VIDEO in overlays, enter = overlayEnter, exit = overlayExit) {
            VideoPlayerScreen(onClose = { close(Overlay.VIDEO) })
        }

        // Above the overlays as well as the modes: a message raised while one is open (a
        // subtitle file that could not be read, a failed lyrics import) must still be seen.
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                // With no overlay, clear the bottom bar and the mini player above it.
                .padding(bottom = if (overlays.isEmpty()) BOTTOM_CHROME_HEIGHT else 0.dp),
        )

        // Declared last so it takes the back gesture before anything inside the modes. The
        // video player handles back itself: it has a lock, and must save and release on
        // leaving. So does the Video Editor, which first closes its own panels.
        BackHandler(enabled = overlays.isNotEmpty() && overlays.last() != Overlay.VIDEO && overlays.last() != Overlay.VIDEO_EDITOR) {
            overlays = overlays.dropLast(1)
        }
    }
}

/** Roughly the navigation bar plus the mini player; messages are lifted above both. */
private val BOTTOM_CHROME_HEIGHT = 144.dp

/**
 * Shows [message] in place of any message still showing, with a button that closes it. A
 * message lies over the foot of the screen, and Android keeps it up much longer while an
 * accessibility service is on: it must not wait behind an older one, and it must be closable.
 */
private suspend fun SnackbarHostState.say(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message, withDismissAction = true)
}
