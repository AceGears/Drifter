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
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.RepeatMode
import com.acegears.drifter.core.model.TrackSort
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
    val hapticsEnabled: Boolean = true,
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
) {
    /** The mode to show at launch. */
    val startMode: AppMode get() = if (openLastMode) lastMode else defaultMode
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
    suspend fun setHapticsEnabled(on: Boolean) = store.edit { it[Keys.HAPTICS] = on }.unit()
    suspend fun setOpenLastMode(on: Boolean) = store.edit { it[Keys.OPEN_LAST_MODE] = on }.unit()
    suspend fun setDefaultMode(mode: AppMode) = store.edit { it[Keys.DEFAULT_MODE] = mode.name }.unit()
    suspend fun setLastMode(mode: AppMode) = store.edit { it[Keys.LAST_MODE] = mode.name }.unit()
    suspend fun setTrackSort(sort: TrackSort) = store.edit { it[Keys.TRACK_SORT] = sort.name }.unit()
    suspend fun setMinTrackDurationSec(seconds: Int) = store.edit { it[Keys.MIN_DURATION] = seconds.coerceIn(0, 600) }.unit()
    suspend fun setQueueSnapshot(encoded: String) = store.edit { it[Keys.QUEUE] = encoded }.unit()
    suspend fun setShuffle(on: Boolean) = store.edit { it[Keys.SHUFFLE] = on }.unit()
    suspend fun setRepeatMode(mode: RepeatMode) = store.edit { it[Keys.REPEAT] = mode.name }.unit()
    suspend fun setPlaybackSpeed(speed: Float) = store.edit { it[Keys.SPEED] = speed.coerceIn(0.25f, 4f) }.unit()

    suspend fun setEffectsEncoded(encoded: String) = store.edit { it[Keys.EFFECTS] = encoded }.unit()
    suspend fun setCarouselStyle(key: String) = store.edit { it[Keys.CAROUSEL_STYLE] = key }.unit()
    suspend fun setCarouselSizePercent(percent: Int) = store.edit { it[Keys.CAROUSEL_SIZE] = percent.coerceIn(50, 90) }.unit()
    suspend fun setCarouselSpacingDp(dp: Int) = store.edit { it[Keys.CAROUSEL_SPACING] = dp.coerceIn(0, 40) }.unit()
    suspend fun setCarouselReflection(on: Boolean) = store.edit { it[Keys.CAROUSEL_REFLECTION] = on }.unit()
    suspend fun setCarouselSingleStep(on: Boolean) = store.edit { it[Keys.CAROUSEL_SINGLE_STEP] = on }.unit()
    suspend fun setLyricsTextScale(scale: Float) = store.edit { it[Keys.LYRICS_SCALE] = scale.coerceIn(0.8f, 1.6f) }.unit()

    suspend fun setNowPlayingSnapshot(encoded: String) = store.edit { it[Keys.NOW_PLAYING] = encoded }.unit()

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
            hapticsEnabled = prefs[Keys.HAPTICS] ?: defaults.hapticsEnabled,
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
            effectsEncoded = prefs[Keys.EFFECTS] ?: defaults.effectsEncoded,
            customEqPresets = prefs[Keys.EQ_PRESETS] ?: defaults.customEqPresets,
            carouselStyle = prefs[Keys.CAROUSEL_STYLE] ?: defaults.carouselStyle,
            carouselSizePercent = prefs[Keys.CAROUSEL_SIZE] ?: defaults.carouselSizePercent,
            carouselSpacingDp = prefs[Keys.CAROUSEL_SPACING] ?: defaults.carouselSpacingDp,
            carouselReflection = prefs[Keys.CAROUSEL_REFLECTION] ?: defaults.carouselReflection,
            carouselSingleStep = prefs[Keys.CAROUSEL_SINGLE_STEP] ?: defaults.carouselSingleStep,
            lyricsTextScale = prefs[Keys.LYRICS_SCALE] ?: defaults.lyricsTextScale,
            nowPlayingSnapshot = prefs[Keys.NOW_PLAYING] ?: defaults.nowPlayingSnapshot,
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
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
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
        val EFFECTS = stringPreferencesKey("audio_effects")
        val EQ_PRESETS = stringSetPreferencesKey("custom_eq_presets")
        val CAROUSEL_STYLE = stringPreferencesKey("carousel_style")
        val CAROUSEL_SIZE = intPreferencesKey("carousel_size_percent")
        val CAROUSEL_SPACING = intPreferencesKey("carousel_spacing_dp")
        val CAROUSEL_REFLECTION = booleanPreferencesKey("carousel_reflection")
        val CAROUSEL_SINGLE_STEP = booleanPreferencesKey("carousel_single_step")
        val LYRICS_SCALE = floatPreferencesKey("lyrics_text_scale")
        val NOW_PLAYING = stringPreferencesKey("now_playing_snapshot")
    }
}
