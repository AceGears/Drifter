package com.acegears.drifter.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.common.SavedLooks
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.backdropName
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.CarouselStyle
import com.acegears.drifter.core.model.Folder
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.dsp.GainMode
import com.acegears.drifter.media.library.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What can be said about the picture chosen as a background. */
sealed interface BackgroundPicture {
    data object None : BackgroundPicture
    data class Shown(val name: String) : BackgroundPicture
    data object Unreadable : BackgroundPicture
}

/** Reads and writes every setting. Each change is persisted immediately. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val repository: MusicRepository,
) : ViewModel() {

    /** Null until the saved settings have been read. */
    val preferencesState: StateFlow<UserPreferences?> = run {
        val nullable: Flow<UserPreferences?> = preferences.preferences
        nullable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    val scanState: StateFlow<ScanState> = repository.scanState

    val folders: StateFlow<List<Folder>> =
        repository.folders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hiddenTracks: StateFlow<List<Track>> =
        repository.hiddenTracks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trackCount: StateFlow<Int> =
        repository.trackCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun hasLibraryAccess(): Boolean = repository.hasPermission()

    // Appearance
    fun setTheme(themeKey: String) = save { preferences.setTheme(themeKey) }
    fun setLightThemeInLightMode(on: Boolean) = save { preferences.setLightThemeInLightMode(on) }
    fun setShowNavLabels(on: Boolean) = save { preferences.setShowNavLabels(on) }
    fun setAnimationsEnabled(on: Boolean) = save { preferences.setAnimationsEnabled(on) }
    fun setReducedMotion(on: Boolean) = save { preferences.setReducedMotion(on) }
    fun setHighContrast(on: Boolean) = save { preferences.setHighContrast(on) }
    fun setThemeAmbience(on: Boolean) = save { preferences.setThemeAmbience(on) }
    fun setTextSize(size: Float) = save { preferences.setTextSize(size) }

    /**
     * What Settings says about the background picture: none chosen, the name of the one
     * shown, or that the one chosen can no longer be read. Null while that is being found out.
     */
    val backgroundPicture: StateFlow<BackgroundPicture?> = preferences.preferences
        .map { it.backgroundPicture }
        .distinctUntilChanged()
        .mapLatest { uri ->
            when {
                uri.isEmpty() -> BackgroundPicture.None
                else -> backdropName(context, uri)?.let(BackgroundPicture::Shown) ?: BackgroundPicture.Unreadable
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Takes [uri], a picture the user has just chosen in Android's own chooser, as the
     * background. Drifter keeps the right to read that one document and stores its address;
     * the picture is never copied or changed. The right to the picture it replaces is given back.
     */
    fun chooseBackgroundPicture(uri: Uri) = save {
        val before = preferences.preferences.first().backgroundPicture
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Its place does not allow remembering it: it shows until Android takes the access
            // back, and Settings then says that it can no longer be read.
        }
        preferences.setBackgroundPicture(uri.toString())
        giveBackIfUnused(before)
    }

    /** No background picture any more. The file itself is not touched; only the right to read it is given back. */
    fun removeBackgroundPicture() = save {
        val before = preferences.preferences.first().backgroundPicture
        preferences.setBackgroundPicture("")
        giveBackIfUnused(before)
    }

    /** Keeps how Drifter looks now under [name]. A look refers to its background picture; it copies nothing. */
    fun saveLook(name: String) = save {
        val now = preferences.preferences.first()
        preferences.setSavedLooks(SavedLooks.add(now.savedLooks, name, now.look))
    }

    /** Makes Drifter look as the saved look at [index] says, all at once. */
    fun applyLook(index: Int) = save {
        val now = preferences.preferences.first()
        val saved = now.savedLooks.getOrNull(index) ?: return@save
        preferences.applyLook(saved.look)
        giveBackIfUnused(now.backgroundPicture)
    }

    /**
     * Makes Drifter look as it did when it was installed, all at once: theme, accent, corners,
     * ambience and text size as they were, and no background picture. Saved looks are kept,
     * and so is the access to a picture one of them refers to.
     */
    fun restoreFirstLook() = save {
        val now = preferences.preferences.first()
        preferences.applyLook(UserPreferences().look)
        giveBackIfUnused(now.backgroundPicture)
    }

    fun renameLook(index: Int, name: String) = save {
        preferences.setSavedLooks(SavedLooks.rename(preferences.preferences.first().savedLooks, index, name))
    }

    /** Deletes the saved look at [index]. How Drifter looks now does not change, and no file is touched. */
    fun deleteLook(index: Int) = save {
        val looks = preferences.preferences.first().savedLooks
        val gone = looks.getOrNull(index) ?: return@save
        preferences.setSavedLooks(SavedLooks.remove(looks, index))
        giveBackIfUnused(gone.look.backgroundPicture)
    }

    /**
     * Gives back the access to the picture at [uri] if, as things are saved now, neither the
     * background nor any saved look refers to it (`SavedLooks.mayGiveBack`).
     */
    private suspend fun giveBackIfUnused(uri: String) {
        val now = preferences.preferences.first()
        if (SavedLooks.mayGiveBack(uri, now.savedLooks, now.backgroundPicture)) giveBack(uri)
    }

    private fun giveBack(uri: String) {
        try {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // It was not held (Android had taken it back already): there is nothing to give back.
        }
    }
    fun setHapticsEnabled(on: Boolean) = save { preferences.setHapticsEnabled(on) }
    fun setPerformanceMode(mode: PerformanceMode) = save { preferences.setPerformanceMode(mode.key) }
    fun setAccentColor(rgb: Int) = save { preferences.setAccentColor(rgb) }
    fun setCornerRadiusDp(dp: Int) = save { preferences.setCornerRadiusDp(dp) }
    fun setVisualizerStyle(key: String) = save { preferences.setVisualizerStyle(key) }
    fun setVisualizerSensitivity(value: Float) = save { preferences.setVisualizerSensitivity(value) }
    fun setVisualizerSmoothing(value: Float) = save { preferences.setVisualizerSmoothing(value) }
    fun setVisualizerBars(count: Int) = save { preferences.setVisualizerBars(count) }
    fun setVisualizerRainbow(on: Boolean) = save { preferences.setVisualizerRainbow(on) }
    fun setVisualizerDelayMs(ms: Int) = save { preferences.setVisualizerDelayMs(ms) }

    // Music home
    fun setCarouselStyle(style: CarouselStyle) = save { preferences.setCarouselStyle(style.key) }
    fun setCarouselSizePercent(percent: Int) = save { preferences.setCarouselSizePercent(percent) }

    fun setPauseFadeMs(ms: Int) = save { preferences.setPauseFadeMs(ms) }
    fun setTrackFadeSeconds(seconds: Int) = save { preferences.setTrackFadeSeconds(seconds) }
    fun setReplayGainMode(mode: GainMode) = save { preferences.setReplayGainMode(mode.key) }
    fun setCarouselSpacingDp(dp: Int) = save { preferences.setCarouselSpacingDp(dp) }
    fun setCarouselReflection(on: Boolean) = save { preferences.setCarouselReflection(on) }
    fun setCarouselSingleStep(on: Boolean) = save { preferences.setCarouselSingleStep(on) }

    // General
    fun setOpenLastMode(on: Boolean) = save { preferences.setOpenLastMode(on) }
    fun setDefaultMode(mode: AppMode) = save { preferences.setDefaultMode(mode) }

    // Music library. Changing the minimum length or the excluded folders triggers a rescan
    // from the repository, which watches those two settings.
    fun setMinTrackDurationSec(seconds: Int) = save { preferences.setMinTrackDurationSec(seconds) }
    fun excludeFolder(path: String) = save { preferences.addExcludedFolder(path) }
    fun includeFolder(path: String) = save { preferences.removeExcludedFolder(path) }
    fun unhide(trackId: Long) = save { repository.setHidden(trackId, false) }
    fun rescan() = save { repository.rescan() }
    fun clearSearchHistory() = save { repository.clearSearchHistory() }
    fun clearPlayHistory() = save { repository.clearPlayHistory() }

    // Video player
    fun setVideoResume(on: Boolean) = save { preferences.setVideoResume(on) }
    fun setVideoSkipSeconds(seconds: Int) = save { preferences.setVideoSkipSeconds(seconds) }
    fun setVideoControlsHideSeconds(seconds: Int) = save { preferences.setVideoControlsHideSeconds(seconds) }
    fun setVideoAutoPip(on: Boolean) = save { preferences.setVideoAutoPip(on) }
    fun setVideoGestureDoubleTap(on: Boolean) = save { preferences.setVideoGestureDoubleTap(on) }
    fun setVideoGestureSeek(on: Boolean) = save { preferences.setVideoGestureSeek(on) }
    fun setVideoGestureBrightness(on: Boolean) = save { preferences.setVideoGestureBrightness(on) }
    fun setVideoGestureVolume(on: Boolean) = save { preferences.setVideoGestureVolume(on) }
    fun setVideoGestureZoom(on: Boolean) = save { preferences.setVideoGestureZoom(on) }
    fun setVideoGestureHoldSpeed(on: Boolean) = save { preferences.setVideoGestureHoldSpeed(on) }
    fun setSubtitleTextScale(scale: Float) = save { preferences.setSubtitleTextScale(scale) }
    fun setSubtitleColor(key: String) = save { preferences.setSubtitleColor(key) }
    fun setSubtitleOutline(on: Boolean) = save { preferences.setSubtitleOutline(on) }
    fun setSubtitleBackgroundPercent(percent: Int) = save { preferences.setSubtitleBackgroundPercent(percent) }
    fun setSubtitleBottomPercent(percent: Int) = save { preferences.setSubtitleBottomPercent(percent) }
    fun includeVideoFolder(path: String) = save { preferences.setVideoFolderExcluded(path, false) }

    private fun save(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
