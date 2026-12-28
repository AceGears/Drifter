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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.icon
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.designsystem.rememberDrifterHaptics
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.feature.musicplayer.MiniPlayer
import com.acegears.drifter.feature.musicplayer.MusicMode
import com.acegears.drifter.feature.musicplayer.NowPlayingScreen
import com.acegears.drifter.feature.musicplayer.PlaybackViewModel
import com.acegears.drifter.feature.settings.SettingsScreen
import kotlinx.coroutines.launch

/** Full-screen surfaces that sit above the four modes. */
private enum class Overlay { NONE, NOW_PLAYING, SETTINGS }

/**
 * The app frame: four modes side by side in a pager, the bottom bar that selects them, the
 * mini player above it, and the overlays (Now Playing, Settings) on top of everything.
 */
@Composable
fun DrifterRoot(
    preferences: UserPreferences,
    versionName: String,
    onModeShown: (AppMode) -> Unit,
) {
    val modes = AppMode.entries
    val pagerState = rememberPagerState(initialPage = preferences.startMode.ordinal) { modes.size }
    val scope = rememberCoroutineScope()
    val haptics = rememberDrifterHaptics()
    val motion = LocalMotion.current
    val snackbar = remember { SnackbarHostState() }
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    val playback: PlaybackViewModel = viewModel()
    val currentOnModeShown by rememberUpdatedState(onModeShown)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { currentOnModeShown(modes[it]) }
    }
    LaunchedEffect(playback) {
        playback.errors.collect { snackbar.showSnackbar(it) }
    }
    val showMessage: (String) -> Unit = remember(scope, snackbar) {
        { message: String ->
            scope.launch { snackbar.showSnackbar(message) }
            Unit
        }
    }
    val openSettings = { overlay = Overlay.SETTINGS }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    MiniPlayer(onExpand = { overlay = Overlay.NOW_PLAYING })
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
                                    { Text(mode.shortLabel, maxLines = 1) }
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
                userScrollEnabled = overlay == Overlay.NONE,
                key = { modes[it].name },
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) { page ->
                when (val mode = modes[page]) {
                    AppMode.MUSIC_PLAYER -> MusicMode(
                        isActive = pagerState.currentPage == page && overlay == Overlay.NONE,
                        onOpenSettings = openSettings,
                        onMessage = showMessage,
                    )
                    else -> ModeStatusScreen(mode = mode, onOpenSettings = openSettings)
                }
            }
        }

        val slide = motion.enabled && !motion.reduced
        AnimatedVisibility(
            visible = overlay == Overlay.NOW_PLAYING,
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
            NowPlayingScreen(onCollapse = { overlay = Overlay.NONE })
        }
        AnimatedVisibility(
            visible = overlay == Overlay.SETTINGS,
            enter = if (motion.enabled) fadeIn(tween(motion.duration(200))) else EnterTransition.None,
            exit = if (motion.enabled) fadeOut(tween(motion.duration(160))) else ExitTransition.None,
        ) {
            SettingsScreen(versionName = versionName, onBack = { overlay = Overlay.NONE })
        }

        // Declared last so it takes the back gesture before anything inside the modes.
        BackHandler(enabled = overlay != Overlay.NONE) { overlay = Overlay.NONE }
    }
}

/**
 * Shown for a mode that has not been built yet. It says so plainly and offers no controls
 * that would pretend otherwise; Settings stays reachable as it is from every mode.
 */
@Composable
private fun ModeStatusScreen(mode: AppMode, onOpenSettings: () -> Unit) {
    val plan = when (mode) {
        AppMode.MUSIC_EDITOR -> "It is planned for phase 9 of the build: waveform editing, multi-track mixing, effects and the voice recorder."
        AppMode.VIDEO_PLAYER -> "It is planned for phase 7 of the build: the video library, playback, subtitles and gesture controls."
        AppMode.VIDEO_EDITOR -> "It is planned for phases 10 and 11 of the build: the timeline editor, effects, recorders and text-to-speech."
        AppMode.MUSIC_PLAYER -> ""
    }
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(mode.label) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = { DrifterIconButton(DrifterIcons.Settings, "Settings", onClick = onOpenSettings) },
        )
        MessagePanel(
            icon = mode.icon,
            title = "Not built yet",
            body = "The ${mode.label} is not part of this build. $plan",
            modifier = Modifier.weight(1f),
        )
    }
}
