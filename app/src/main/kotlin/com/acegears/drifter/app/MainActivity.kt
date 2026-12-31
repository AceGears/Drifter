package com.acegears.drifter.app

import android.app.Application
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.Log as MediaLog
import com.acegears.drifter.core.common.PerformancePlan
import com.acegears.drifter.core.common.TextSize
import com.acegears.drifter.core.datastore.PerformanceMonitor
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.DrifterTheme
import com.acegears.drifter.core.designsystem.LocalHapticsEnabled
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.core.designsystem.highContrast
import com.acegears.drifter.core.designsystem.installArtworkLoader
import com.acegears.drifter.core.designsystem.rememberBackdrop
import com.acegears.drifter.core.designsystem.rememberArtworkAccent
import com.acegears.drifter.core.designsystem.withAccent
import com.acegears.drifter.core.designsystem.withChosenAccent
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.feature.musicplayer.PlaybackViewModel
import com.acegears.drifter.feature.videoplayer.PictureInPictureState
import com.acegears.drifter.feature.videoplayer.VideoPip
import com.acegears.drifter.feature.widgets.WidgetUpdater
import com.acegears.drifter.media.capture.ScreenRecorder
import com.acegears.drifter.media.export.ExportRepository
import com.acegears.drifter.media.export.VoiceRecorder
import com.acegears.drifter.media.playback.VideoPlayerController
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltAndroidApp
class DrifterApplication : Application() {

    @Inject lateinit var widgetUpdater: WidgetUpdater
    @Inject lateinit var exports: ExportRepository
    @Inject lateinit var voiceRecorder: VoiceRecorder
    @Inject lateinit var screenRecorder: ScreenRecorder
    @Inject lateinit var heavyWork: HeavyWorkWatcher

    override fun onCreate() {
        super.onCreate()
        // Drifter writes nothing to the system log, and the media library must not either:
        // its messages about a file that will not play name the file.
        MediaLog.setLogLevel(MediaLog.LOG_LEVEL_OFF)
        // A track's picture is the cover in its own file: set before anything asks for a picture.
        installArtworkLoader()
        // Home-screen widgets must follow playback even when no screen of the app is open.
        widgetUpdater.start()
        // Exports cut short when the app was last killed are marked as such, not left "running".
        exports.recoverAfterRestart()
        // A recording cut short by the app being killed is finished and saved, not lost.
        voiceRecorder.recoverAfterRestart()
        // A screen or camera recording cut short the same way cannot be played or repaired; it is removed and counted.
        screenRecorder.recoverAfterRestart()
        // Decoration steps aside while an export or a recording runs.
        heavyWork.start()
    }
}

@HiltViewModel
class AppViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    monitor: PerformanceMonitor,
) : ViewModel() {

    /** How much decoration may run now: the performance mode, battery saver, heat and heavy work. */
    val performance: StateFlow<PerformancePlan> = monitor.plan

    /** Null until the saved settings have been read, so nothing is drawn with wrong defaults. */
    val preferencesState: StateFlow<UserPreferences?> = run {
        val nullable: Flow<UserPreferences?> = preferences.preferences
        nullable.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }

    fun setLastMode(mode: AppMode) {
        viewModelScope.launch { preferences.setLastMode(mode) }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var pictureInPicture: PictureInPictureState
    @Inject lateinit var videoPlayer: VideoPlayerController

    /** The "picture in picture when leaving" setting, kept here for [onUserLeaveHint]. */
    private var autoPictureInPicture = true

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pictureInPicture.active.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // From Android 12 the system shrinks a playing video into its floating window by
        // itself (the player asks for that). Older versions have to be asked at this moment.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && autoPictureInPicture) {
            val video = videoPlayer.state.value
            if (video.isPlaying) {
                VideoPip.enter(this, video.displayWidth, video.displayHeight, isPlaying = true, sourceRect = pictureInPicture.sourceRect)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pictureInPicture.active.value = isInPictureInPictureMode
        enableEdgeToEdge()
        // The system-wide "remove animations" accessibility setting sets this scale to zero.
        val systemAnimationsOff =
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            val appViewModel: AppViewModel = viewModel()
            val prefs by appViewModel.preferencesState.collectAsStateWithLifecycle()
            val loaded = prefs
            val performance by appViewModel.performance.collectAsStateWithLifecycle()
            SideEffect { autoPictureInPicture = loaded?.videoAutoPip ?: true }
            val systemDark = isSystemInDarkTheme()
            val baseSpec = remember(loaded?.themeKey, loaded?.lightThemeInLightMode, systemDark) {
                when {
                    loaded == null -> ThemeCatalog.spec(ThemeId.SIGNATURE)
                    loaded.lightThemeInLightMode && !systemDark -> ThemeCatalog.spec(ThemeId.PURE_LIGHT)
                    else -> ThemeCatalog.spec(ThemeId.fromKey(loaded.themeKey))
                }
            }

            // The Adaptive Artwork theme takes its accent from whatever is playing.
            val playback: PlaybackViewModel = viewModel()
            val playing by playback.state.collectAsStateWithLifecycle()
            val artworkAccent = rememberArtworkAccent(
                uri = if (baseSpec.id == ThemeId.ADAPTIVE_ARTWORK) playing.artworkUri else "",
                background = baseSpec.background,
            )
            val chosenAccent = loaded?.accentColor ?: -1
            val chosenCorners = loaded?.cornerRadiusDp ?: -1
            val highContrast = loaded?.highContrast ?: false
            val spec = remember(baseSpec, artworkAccent, chosenAccent, chosenCorners, highContrast) {
                val coloured = when {
                    artworkAccent != null -> baseSpec.withAccent(artworkAccent)
                    // The Adaptive Artwork theme exists to take its colour from the artwork.
                    chosenAccent >= 0 && baseSpec.id != ThemeId.ADAPTIVE_ARTWORK -> baseSpec.withChosenAccent(chosenAccent)
                    else -> baseSpec
                }
                val shaped = if (chosenCorners >= 0) coloured.copy(cornerRadiusDp = chosenCorners) else coloured
                // Last, so that a chosen or artwork accent is pulled apart with the rest.
                if (highContrast) shaped.highContrast() else shaped
            }

            // Status and navigation bar icons must contrast with the theme behind them.
            DisposableEffect(spec.isDark) {
                val style = if (spec.isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }

            DrifterTheme(
                spec = spec,
                animationsEnabled = (loaded?.animationsEnabled ?: true) && !systemAnimationsOff,
                reducedMotion = (loaded?.reducedMotion ?: false) || performance.reduceMotion,
                textSize = loaded?.textSize ?: TextSize.DEFAULT,
            ) {
                CompositionLocalProvider(LocalHapticsEnabled provides (loaded?.hapticsEnabled ?: true)) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        if (loaded != null) {
                            DrifterRoot(
                                preferences = loaded,
                                // High contrast is for reading; nothing is laid behind the text then.
                                ambienceShown = loaded.themeAmbience && !highContrast,
                                backdrop = rememberBackdrop(if (highContrast) "" else loaded.backgroundPicture),
                                ambienceEvery = if (LocalMotion.current.enabled && !LocalMotion.current.reduced) performance.visualizerEvery else 0,
                                versionName = BuildConfig.VERSION_NAME,
                                onModeShown = appViewModel::setLastMode,
                            )
                        }
                    }
                }
            }
        }
    }
}
