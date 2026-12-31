package com.acegears.drifter.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.acegears.drifter.core.common.Look
import com.acegears.drifter.core.common.SavedLook
import com.acegears.drifter.core.common.SavedLooks
import com.acegears.drifter.core.common.TextSize
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.RepeatMode
import com.acegears.drifter.core.model.TrackSort
import com.acegears.drifter.core.model.VideoSort
import com.acegears.drifter.media.dsp.PlayFade
import com.acegears.drifter.media.dsp.TrackFades
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Every persisted setting. Each field is read by working code; none is decorative. */
data class UserPreferences(
    // Appearance
    val themeKey: String = "signature",
    val lightThemeInLightMode: Boolean = false,
    val showNavLabels: Boolean = true,
    val animationsEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    /** Text in pure white or black, and every theme colour pulled apart to seven to one. */
    val highContrast: Boolean = false,
    /** The moving background a theme has of its own (embers, stars…). On unless switched off: it is part of those themes, faint by rule, and rests by itself. */
    val themeAmbience: Boolean = true,
    /** A text size of Drifter's own, on top of the phone's font size: one of `TextSize.STEPS`. */
    val textSize: Float = 1f,
    /** Looks kept under a name to go back to (`SavedLooks`). */
    val savedLooks: List<SavedLook> = emptyList(),
    /** A picture of the user's behind the modes: the address of the document chosen, or empty. Only ever read. */
    val backgroundPicture: String = "",
    val hapticsEnabled: Boolean = true,
    /** Saved as `PerformanceMode.key`. */
    val performanceMode: String = "automatic",
    /** The accent colour chosen instead of the theme's own, as RGB; -1 keeps the theme's. */
    val accentColor: Int = -1,
    /** Corner roundness in dp chosen instead of the theme's own; -1 keeps the theme's. */
    val cornerRadiusDp: Int = -1,
    // Visualizer
    /** Saved as `VisualizerStyle.key`. */
    val visualizerStyle: String = "spectrum",
    val visualizerSensitivity: Float = 1f,
    /** 0 is lively, 1 is calm. */
    val visualizerSmoothing: Float = 0.4f,
    val visualizerBars: Int = 32,
    /** Colour the bars across the spectrum instead of in the accent colour. */
    val visualizerRainbow: Boolean = false,
    /** How long after a sound is handed to the phone's audio output it is drawn. */
    val visualizerDelayMs: Int = 120,
    // General
    val openLastMode: Boolean = true,
    val defaultMode: AppMode = AppMode.MUSIC_PLAYER,
    val lastMode: AppMode = AppMode.MUSIC_PLAYER,
    // Library
    val trackSort: TrackSort = TrackSort.TITLE,
    val excludedFolders: Set<String> = emptySet(),
    val minTrackDurationSec: Int = 0,
    // Playback
    val queueSnapshot: String = "",
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1f,
    /** 1 is the original pitch. */
    val playbackPitch: Float = 1f,
    /** How many seconds a track played to its end goes down over, and the next comes up over; 0 is off. */
    val trackFadeSeconds: Int = 0,
    /** How long the sound goes down before a pause takes effect and comes up after Play, in thousandths of a second; 0 is off. */
    val pauseFadeMs: Int = 0,

    /** A `GainMode` key: whether tracks are brought to one loudness from the figures in their tags. */
    val replayGainMode: String = "off",
    /** Audio-enhancement settings, encoded by `EffectSettings.encode()`. */
    val effectsEncoded: String = "",
    /** User-saved equaliser presets, each encoded by `EqPreset.encode()`. */
    val customEqPresets: Set<String> = emptySet(),
    // Music home carousel
    val carouselStyle: String = "centered_classic",
    val carouselSizePercent: Int = 72,
    val carouselSpacingDp: Int = 16,
    val carouselReflection: Boolean = false,
    val carouselSingleStep: Boolean = true,
    // Lyrics
    val lyricsTextScale: Float = 1f,
    /** What was last playing, encoded by `NowPlayingSnapshot.encode()`; drawn by widgets. */
    val nowPlayingSnapshot: String = "",
    // Video library
    val videoSort: VideoSort = VideoSort.DATE_ADDED,
    val videoSortDescending: Boolean = true,
    val videoGrid: Boolean = true,
    val videoExcludedFolders: Set<String> = emptySet(),
    // Video player
    val videoResume: Boolean = true,
    val videoSkipSeconds: Int = 10,
    val videoControlsHideSeconds: Int = 3,
    /** Saved as `AspectMode.key`. */
    val videoAspect: String = "fit",
    val videoAutoPip: Boolean = true,
    val videoGestureDoubleTap: Boolean = true,
    val videoGestureSeek: Boolean = true,
    val videoGestureBrightness: Boolean = true,
    val videoGestureVolume: Boolean = true,
    val videoGestureZoom: Boolean = true,
    val videoGestureHoldSpeed: Boolean = true,
    // Subtitles
    val subtitleTextScale: Float = 1f,
    /** One of "white", "yellow", "cyan", "green". */
    val subtitleColor: String = "white",
    val subtitleOutline: Boolean = true,
    val subtitleBackgroundPercent: Int = 0,
    /** Distance from the bottom of the picture area, as a percentage of its height. */
    val subtitleBottomPercent: Int = 6,
) {
    /** The mode to show at launch. */
    val startMode: AppMode get() = if (openLastMode) lastMode else defaultMode

    /** How Drifter looks now, as what a saved look holds. */
    val look: Look get() = Look(themeKey, accentColor, cornerRadiusDp, themeAmbience, textSize, backgroundPicture)
}

private val Context.drifterDataStore: DataStore<Preferences> by preferencesDataStore(name = "drifter_preferences")

@Singleton
class UserPreferencesRepository @Inject constructor(@ApplicationContext context: Context) {

    private val store: DataStore<Preferences> = context.drifterDataStore

    val preferences: Flow<UserPreferences> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map(::read)
        .distinctUntilChanged()

    suspend fun current(): UserPreferences = preferences.first()

    suspend fun setTheme(themeKey: String) = store.edit { it[Keys.THEME] = themeKey }.unit()
    suspend fun setLightThemeInLightMode(on: Boolean) = store.edit { it[Keys.LIGHT_IN_LIGHT] = on }.unit()
    suspend fun setShowNavLabels(on: Boolean) = store.edit { it[Keys.NAV_LABELS] = on }.unit()
    suspend fun setAnimationsEnabled(on: Boolean) = store.edit { it[Keys.ANIMATIONS] = on }.unit()
    suspend fun setReducedMotion(on: Boolean) = store.edit { it[Keys.REDUCED_MOTION] = on }.unit()
    suspend fun setHighContrast(on: Boolean) = store.edit { it[Keys.HIGH_CONTRAST] = on }.unit()
    suspend fun setThemeAmbience(on: Boolean) = store.edit { it[Keys.THEME_AMBIENCE] = on }.unit()
    suspend fun setTextSize(size: Float) = store.edit { it[Keys.TEXT_SIZE] = TextSize.nearest(size) }.unit()
    suspend fun setBackgroundPicture(uri: String) = store.edit { it[Keys.BACKGROUND_PICTURE] = uri }.unit()
    suspend fun setSavedLooks(looks: List<SavedLook>) = store.edit { it[Keys.SAVED_LOOKS] = SavedLooks.encode(looks) }.unit()

    /** Makes Drifter look as [look] says, all of it in one write, so that no half of a look is ever shown. */
    suspend fun applyLook(look: Look) = store.edit {
        it[Keys.THEME] = look.themeKey
        it[Keys.ACCENT] = look.accentColor
        it[Keys.CORNERS] = look.cornerRadiusDp
        it[Keys.THEME_AMBIENCE] = look.themeAmbience
        it[Keys.TEXT_SIZE] = TextSize.nearest(look.textSize)
        it[Keys.BACKGROUND_PICTURE] = look.backgroundPicture
    }.unit()
    suspend fun setHapticsEnabled(on: Boolean) = store.edit { it[Keys.HAPTICS] = on }.unit()
    suspend fun setPerformanceMode(key: String) = store.edit { it[Keys.PERFORMANCE] = key }.unit()
    suspend fun setOpenLastMode(on: Boolean) = store.edit { it[Keys.OPEN_LAST_MODE] = on }.unit()
    suspend fun setDefaultMode(mode: AppMode) = store.edit { it[Keys.DEFAULT_MODE] = mode.name }.unit()
    suspend fun setLastMode(mode: AppMode) = store.edit { it[Keys.LAST_MODE] = mode.name }.unit()
    suspend fun setTrackSort(sort: TrackSort) = store.edit { it[Keys.TRACK_SORT] = sort.name }.unit()
    suspend fun setMinTrackDurationSec(seconds: Int) = store.edit { it[Keys.MIN_DURATION] = seconds.coerceIn(0, 600) }.unit()
    suspend fun setQueueSnapshot(encoded: String) = store.edit { it[Keys.QUEUE] = encoded }.unit()
    suspend fun setShuffle(on: Boolean) = store.edit { it[Keys.SHUFFLE] = on }.unit()
    suspend fun setRepeatMode(mode: RepeatMode) = store.edit { it[Keys.REPEAT] = mode.name }.unit()
    suspend fun setReplayGainMode(key: String) = store.edit { it[Keys.REPLAY_GAIN] = key }.unit()
    suspend fun setPauseFadeMs(ms: Int) = store.edit { it[Keys.PAUSE_FADE] = PlayFade.tidy(ms) }.unit()
    suspend fun setTrackFadeSeconds(seconds: Int) = store.edit { it[Keys.TRACK_FADE] = seconds.coerceIn(0, TrackFades.MAX_SECONDS) }.unit()

    suspend fun setPlaybackSpeedAndPitch(speed: Float, pitch: Float) = store.edit {
        it[Keys.SPEED] = speed.coerceIn(0.25f, 4f)
        it[Keys.PITCH] = pitch.coerceIn(0.5f, 2f)
    }.unit()

    suspend fun setEffectsEncoded(encoded: String) = store.edit { it[Keys.EFFECTS] = encoded }.unit()
    suspend fun setCarouselStyle(key: String) = store.edit { it[Keys.CAROUSEL_STYLE] = key }.unit()
    suspend fun setCarouselSizePercent(percent: Int) = store.edit { it[Keys.CAROUSEL_SIZE] = percent.coerceIn(50, 90) }.unit()
    suspend fun setCarouselSpacingDp(dp: Int) = store.edit { it[Keys.CAROUSEL_SPACING] = dp.coerceIn(0, 40) }.unit()
    suspend fun setCarouselReflection(on: Boolean) = store.edit { it[Keys.CAROUSEL_REFLECTION] = on }.unit()
    suspend fun setCarouselSingleStep(on: Boolean) = store.edit { it[Keys.CAROUSEL_SINGLE_STEP] = on }.unit()
    suspend fun setLyricsTextScale(scale: Float) = store.edit { it[Keys.LYRICS_SCALE] = scale.coerceIn(0.8f, 1.6f) }.unit()

    suspend fun setAccentColor(rgb: Int) = store.edit { it[Keys.ACCENT] = if (rgb < 0) -1 else rgb and 0xFFFFFF }.unit()
    suspend fun setCornerRadiusDp(dp: Int) = store.edit { it[Keys.CORNERS] = dp.coerceIn(-1, 28) }.unit()
    suspend fun setVisualizerStyle(key: String) = store.edit { it[Keys.VIS_STYLE] = key }.unit()
    suspend fun setVisualizerSensitivity(value: Float) = store.edit { it[Keys.VIS_SENSITIVITY] = value.coerceIn(0.5f, 2.5f) }.unit()
    suspend fun setVisualizerSmoothing(value: Float) = store.edit { it[Keys.VIS_SMOOTHING] = value.coerceIn(0f, 1f) }.unit()
    suspend fun setVisualizerBars(count: Int) = store.edit { it[Keys.VIS_BARS] = count.coerceIn(8, 48) }.unit()
    suspend fun setVisualizerRainbow(on: Boolean) = store.edit { it[Keys.VIS_RAINBOW] = on }.unit()
    suspend fun setVisualizerDelayMs(ms: Int) = store.edit { it[Keys.VIS_DELAY] = ms.coerceIn(0, 600) }.unit()

    suspend fun setNowPlayingSnapshot(encoded: String) = store.edit { it[Keys.NOW_PLAYING] = encoded }.unit()

    suspend fun setVideoSort(sort: VideoSort, descending: Boolean) = store.edit {
        it[Keys.VIDEO_SORT] = sort.name
        it[Keys.VIDEO_SORT_DESC] = descending
    }.unit()
    suspend fun setVideoGrid(on: Boolean) = store.edit { it[Keys.VIDEO_GRID] = on }.unit()
    suspend fun setVideoFolderExcluded(path: String, excluded: Boolean) {
        if (path.isBlank()) return
        store.edit {
            val current = it[Keys.VIDEO_EXCLUDED].orEmpty()
            it[Keys.VIDEO_EXCLUDED] = if (excluded) current + path else current - path
        }
    }
    suspend fun setVideoResume(on: Boolean) = store.edit { it[Keys.VIDEO_RESUME] = on }.unit()
    suspend fun setVideoSkipSeconds(seconds: Int) = store.edit { it[Keys.VIDEO_SKIP] = seconds.coerceIn(5, 60) }.unit()
    suspend fun setVideoControlsHideSeconds(seconds: Int) = store.edit { it[Keys.VIDEO_HIDE] = seconds.coerceIn(2, 10) }.unit()
    suspend fun setVideoAspect(key: String) = store.edit { it[Keys.VIDEO_ASPECT] = key }.unit()
    suspend fun setVideoAutoPip(on: Boolean) = store.edit { it[Keys.VIDEO_AUTO_PIP] = on }.unit()
    suspend fun setVideoGestureDoubleTap(on: Boolean) = store.edit { it[Keys.VIDEO_G_DOUBLE_TAP] = on }.unit()
    suspend fun setVideoGestureSeek(on: Boolean) = store.edit { it[Keys.VIDEO_G_SEEK] = on }.unit()
    suspend fun setVideoGestureBrightness(on: Boolean) = store.edit { it[Keys.VIDEO_G_BRIGHTNESS] = on }.unit()
    suspend fun setVideoGestureVolume(on: Boolean) = store.edit { it[Keys.VIDEO_G_VOLUME] = on }.unit()
    suspend fun setVideoGestureZoom(on: Boolean) = store.edit { it[Keys.VIDEO_G_ZOOM] = on }.unit()
    suspend fun setVideoGestureHoldSpeed(on: Boolean) = store.edit { it[Keys.VIDEO_G_HOLD_SPEED] = on }.unit()
    suspend fun setSubtitleTextScale(scale: Float) = store.edit { it[Keys.SUB_SCALE] = scale.coerceIn(0.6f, 2.5f) }.unit()
    suspend fun setSubtitleColor(key: String) = store.edit { it[Keys.SUB_COLOR] = key }.unit()
    suspend fun setSubtitleOutline(on: Boolean) = store.edit { it[Keys.SUB_OUTLINE] = on }.unit()
    suspend fun setSubtitleBackgroundPercent(percent: Int) = store.edit { it[Keys.SUB_BACKGROUND] = percent.coerceIn(0, 100) }.unit()
    suspend fun setSubtitleBottomPercent(percent: Int) = store.edit { it[Keys.SUB_BOTTOM] = percent.coerceIn(0, 80) }.unit()

    suspend fun addCustomEqPreset(encoded: String) {
        store.edit { it[Keys.EQ_PRESETS] = it[Keys.EQ_PRESETS].orEmpty() + encoded }
    }

    suspend fun removeCustomEqPreset(encoded: String) {
        store.edit { it[Keys.EQ_PRESETS] = it[Keys.EQ_PRESETS].orEmpty() - encoded }
    }

    suspend fun addExcludedFolder(path: String) {
        if (path.isBlank()) return
        store.edit { it[Keys.EXCLUDED] = it[Keys.EXCLUDED].orEmpty() + path }
    }

    suspend fun removeExcludedFolder(path: String) {
        store.edit { it[Keys.EXCLUDED] = it[Keys.EXCLUDED].orEmpty() - path }
    }

    private fun read(prefs: Preferences): UserPreferences {
        val defaults = UserPreferences()
        return UserPreferences(
            themeKey = prefs[Keys.THEME] ?: defaults.themeKey,
            lightThemeInLightMode = prefs[Keys.LIGHT_IN_LIGHT] ?: defaults.lightThemeInLightMode,
            showNavLabels = prefs[Keys.NAV_LABELS] ?: defaults.showNavLabels,
            animationsEnabled = prefs[Keys.ANIMATIONS] ?: defaults.animationsEnabled,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: defaults.reducedMotion,
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: defaults.highContrast,
            themeAmbience = prefs[Keys.THEME_AMBIENCE] ?: defaults.themeAmbience,
            backgroundPicture = prefs[Keys.BACKGROUND_PICTURE] ?: defaults.backgroundPicture,
            savedLooks = SavedLooks.decode(prefs[Keys.SAVED_LOOKS].orEmpty()),
            textSize = TextSize.nearest(prefs[Keys.TEXT_SIZE] ?: defaults.textSize),
            hapticsEnabled = prefs[Keys.HAPTICS] ?: defaults.hapticsEnabled,
            performanceMode = prefs[Keys.PERFORMANCE] ?: defaults.performanceMode,
            accentColor = prefs[Keys.ACCENT] ?: defaults.accentColor,
            cornerRadiusDp = prefs[Keys.CORNERS] ?: defaults.cornerRadiusDp,
            visualizerStyle = prefs[Keys.VIS_STYLE] ?: defaults.visualizerStyle,
            visualizerSensitivity = prefs[Keys.VIS_SENSITIVITY] ?: defaults.visualizerSensitivity,
            visualizerSmoothing = prefs[Keys.VIS_SMOOTHING] ?: defaults.visualizerSmoothing,
            visualizerBars = prefs[Keys.VIS_BARS] ?: defaults.visualizerBars,
            visualizerRainbow = prefs[Keys.VIS_RAINBOW] ?: defaults.visualizerRainbow,
            visualizerDelayMs = prefs[Keys.VIS_DELAY] ?: defaults.visualizerDelayMs,
            openLastMode = prefs[Keys.OPEN_LAST_MODE] ?: defaults.openLastMode,
            defaultMode = enumOr(prefs[Keys.DEFAULT_MODE], defaults.defaultMode),
            lastMode = enumOr(prefs[Keys.LAST_MODE], defaults.lastMode),
            trackSort = enumOr(prefs[Keys.TRACK_SORT], defaults.trackSort),
            excludedFolders = prefs[Keys.EXCLUDED] ?: defaults.excludedFolders,
            minTrackDurationSec = prefs[Keys.MIN_DURATION] ?: defaults.minTrackDurationSec,
            queueSnapshot = prefs[Keys.QUEUE] ?: defaults.queueSnapshot,
            shuffle = prefs[Keys.SHUFFLE] ?: defaults.shuffle,
            repeatMode = enumOr(prefs[Keys.REPEAT], defaults.repeatMode),
            playbackSpeed = prefs[Keys.SPEED] ?: defaults.playbackSpeed,
            playbackPitch = prefs[Keys.PITCH] ?: defaults.playbackPitch,
            replayGainMode = prefs[Keys.REPLAY_GAIN] ?: defaults.replayGainMode,
            trackFadeSeconds = (prefs[Keys.TRACK_FADE] ?: defaults.trackFadeSeconds).coerceIn(0, TrackFades.MAX_SECONDS),
            pauseFadeMs = PlayFade.tidy(prefs[Keys.PAUSE_FADE] ?: defaults.pauseFadeMs),
            effectsEncoded = prefs[Keys.EFFECTS] ?: defaults.effectsEncoded,
            customEqPresets = prefs[Keys.EQ_PRESETS] ?: defaults.customEqPresets,
            carouselStyle = prefs[Keys.CAROUSEL_STYLE] ?: defaults.carouselStyle,
            carouselSizePercent = prefs[Keys.CAROUSEL_SIZE] ?: defaults.carouselSizePercent,
            carouselSpacingDp = prefs[Keys.CAROUSEL_SPACING] ?: defaults.carouselSpacingDp,
            carouselReflection = prefs[Keys.CAROUSEL_REFLECTION] ?: defaults.carouselReflection,
            carouselSingleStep = prefs[Keys.CAROUSEL_SINGLE_STEP] ?: defaults.carouselSingleStep,
            lyricsTextScale = prefs[Keys.LYRICS_SCALE] ?: defaults.lyricsTextScale,
            nowPlayingSnapshot = prefs[Keys.NOW_PLAYING] ?: defaults.nowPlayingSnapshot,
            videoSort = enumOr(prefs[Keys.VIDEO_SORT], defaults.videoSort),
            videoSortDescending = prefs[Keys.VIDEO_SORT_DESC] ?: defaults.videoSortDescending,
            videoGrid = prefs[Keys.VIDEO_GRID] ?: defaults.videoGrid,
            videoExcludedFolders = prefs[Keys.VIDEO_EXCLUDED] ?: defaults.videoExcludedFolders,
            videoResume = prefs[Keys.VIDEO_RESUME] ?: defaults.videoResume,
            videoSkipSeconds = prefs[Keys.VIDEO_SKIP] ?: defaults.videoSkipSeconds,
            videoControlsHideSeconds = prefs[Keys.VIDEO_HIDE] ?: defaults.videoControlsHideSeconds,
            videoAspect = prefs[Keys.VIDEO_ASPECT] ?: defaults.videoAspect,
            videoAutoPip = prefs[Keys.VIDEO_AUTO_PIP] ?: defaults.videoAutoPip,
            videoGestureDoubleTap = prefs[Keys.VIDEO_G_DOUBLE_TAP] ?: defaults.videoGestureDoubleTap,
            videoGestureSeek = prefs[Keys.VIDEO_G_SEEK] ?: defaults.videoGestureSeek,
            videoGestureBrightness = prefs[Keys.VIDEO_G_BRIGHTNESS] ?: defaults.videoGestureBrightness,
            videoGestureVolume = prefs[Keys.VIDEO_G_VOLUME] ?: defaults.videoGestureVolume,
            videoGestureZoom = prefs[Keys.VIDEO_G_ZOOM] ?: defaults.videoGestureZoom,
            videoGestureHoldSpeed = prefs[Keys.VIDEO_G_HOLD_SPEED] ?: defaults.videoGestureHoldSpeed,
            subtitleTextScale = prefs[Keys.SUB_SCALE] ?: defaults.subtitleTextScale,
            subtitleColor = prefs[Keys.SUB_COLOR] ?: defaults.subtitleColor,
            subtitleOutline = prefs[Keys.SUB_OUTLINE] ?: defaults.subtitleOutline,
            subtitleBackgroundPercent = prefs[Keys.SUB_BACKGROUND] ?: defaults.subtitleBackgroundPercent,
            subtitleBottomPercent = prefs[Keys.SUB_BOTTOM] ?: defaults.subtitleBottomPercent,
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    private fun Preferences.unit() = Unit

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val LIGHT_IN_LIGHT = booleanPreferencesKey("light_theme_in_light_mode")
        val NAV_LABELS = booleanPreferencesKey("show_nav_labels")
        val ANIMATIONS = booleanPreferencesKey("animations_enabled")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val THEME_AMBIENCE = booleanPreferencesKey("theme_ambience")
        val BACKGROUND_PICTURE = stringPreferencesKey("background_picture")
        val SAVED_LOOKS = stringPreferencesKey("saved_looks")
        val TEXT_SIZE = floatPreferencesKey("text_size")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val PERFORMANCE = stringPreferencesKey("performance_mode")
        val ACCENT = intPreferencesKey("accent_color")
        val CORNERS = intPreferencesKey("corner_radius_dp")
        val VIS_STYLE = stringPreferencesKey("visualizer_style")
        val VIS_SENSITIVITY = floatPreferencesKey("visualizer_sensitivity")
        val VIS_SMOOTHING = floatPreferencesKey("visualizer_smoothing")
        val VIS_BARS = intPreferencesKey("visualizer_bars")
        val VIS_RAINBOW = booleanPreferencesKey("visualizer_rainbow")
        val VIS_DELAY = intPreferencesKey("visualizer_delay_ms")
        val OPEN_LAST_MODE = booleanPreferencesKey("open_last_mode")
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val LAST_MODE = stringPreferencesKey("last_mode")
        val TRACK_SORT = stringPreferencesKey("track_sort")
        val EXCLUDED = stringSetPreferencesKey("excluded_folders")
        val MIN_DURATION = intPreferencesKey("min_track_duration_sec")
        val QUEUE = stringPreferencesKey("queue_snapshot")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT = stringPreferencesKey("repeat_mode")
        val SPEED = floatPreferencesKey("playback_speed")
        val PITCH = floatPreferencesKey("playback_pitch")
        val TRACK_FADE = intPreferencesKey("track_fade_seconds")
        val PAUSE_FADE = intPreferencesKey("pause_fade_ms")
        val REPLAY_GAIN = stringPreferencesKey("replay_gain_mode")
        val EFFECTS = stringPreferencesKey("audio_effects")
        val EQ_PRESETS = stringSetPreferencesKey("custom_eq_presets")
        val CAROUSEL_STYLE = stringPreferencesKey("carousel_style")
        val CAROUSEL_SIZE = intPreferencesKey("carousel_size_percent")
        val CAROUSEL_SPACING = intPreferencesKey("carousel_spacing_dp")
        val CAROUSEL_REFLECTION = booleanPreferencesKey("carousel_reflection")
        val CAROUSEL_SINGLE_STEP = booleanPreferencesKey("carousel_single_step")
        val LYRICS_SCALE = floatPreferencesKey("lyrics_text_scale")
        val NOW_PLAYING = stringPreferencesKey("now_playing_snapshot")
        val VIDEO_SORT = stringPreferencesKey("video_sort")
        val VIDEO_SORT_DESC = booleanPreferencesKey("video_sort_descending")
        val VIDEO_GRID = booleanPreferencesKey("video_grid")
        val VIDEO_EXCLUDED = stringSetPreferencesKey("video_excluded_folders")
        val VIDEO_RESUME = booleanPreferencesKey("video_resume")
        val VIDEO_SKIP = intPreferencesKey("video_skip_seconds")
        val VIDEO_HIDE = intPreferencesKey("video_controls_hide_seconds")
        val VIDEO_ASPECT = stringPreferencesKey("video_aspect")
        val VIDEO_AUTO_PIP = booleanPreferencesKey("video_auto_pip")
        val VIDEO_G_DOUBLE_TAP = booleanPreferencesKey("video_gesture_double_tap")
        val VIDEO_G_SEEK = booleanPreferencesKey("video_gesture_seek")
        val VIDEO_G_BRIGHTNESS = booleanPreferencesKey("video_gesture_brightness")
        val VIDEO_G_VOLUME = booleanPreferencesKey("video_gesture_volume")
        val VIDEO_G_ZOOM = booleanPreferencesKey("video_gesture_zoom")
        val VIDEO_G_HOLD_SPEED = booleanPreferencesKey("video_gesture_hold_speed")
        val SUB_SCALE = floatPreferencesKey("subtitle_text_scale")
        val SUB_COLOR = stringPreferencesKey("subtitle_color")
        val SUB_OUTLINE = booleanPreferencesKey("subtitle_outline")
        val SUB_BACKGROUND = intPreferencesKey("subtitle_background_percent")
        val SUB_BOTTOM = intPreferencesKey("subtitle_bottom_percent")
    }
}
