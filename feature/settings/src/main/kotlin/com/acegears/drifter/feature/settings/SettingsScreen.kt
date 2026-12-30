package com.acegears.drifter.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.common.TextSize
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.CarouselStyle
import com.acegears.drifter.media.dsp.GainMode
import com.acegears.drifter.media.dsp.TrackFades
import com.acegears.drifter.media.library.ScanState

/** The settings screen. Every control here changes real behaviour and is saved at once. */
@Composable
fun SettingsScreen(
    versionName: String,
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenExports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SettingsViewModel = viewModel()
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val hidden by viewModel.hiddenTracks.collectAsStateWithLifecycle()
    val trackCount by viewModel.trackCount.collectAsStateWithLifecycle()
    var pickingFolder by rememberSaveable { mutableStateOf(false) }
    var confirmClearPlays by rememberSaveable { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            val loaded = prefs
            if (loaded != null) {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
                    appearance(loaded, viewModel)
                    personalise(loaded, viewModel)
                    visualizer(loaded, viewModel)
                    performance(loaded, viewModel)
                    general(loaded, viewModel)
                    carousel(loaded, viewModel)
                    item(key = "player-header") { SectionHeader("Music player") }
                    item(key = "track-fade") {
                        StepSliderRow(
                            title = "Fade between tracks",
                            value = loaded.trackFadeSeconds,
                            range = 0..TrackFades.MAX_SECONDS,
                            step = 1,
                            valueText = { if (it == 0) "Off" else if (it == 1) "1 second" else "$it seconds" },
                            onChange = viewModel::setTrackFadeSeconds,
                        )
                    }
                    item(key = "track-fade-note") {
                        InfoRow(
                            title = "How the fade works",
                            subtitle = "A track played to its end goes down over these seconds and the next comes up. " +
                                "A track you choose or skip to starts at full loudness. The two are not heard at once.",
                        )
                    }
                    item(key = "equalizer") {
                        ActionRow(
                            title = "Equalizer and audio enhancement",
                            subtitle = "10-band equalizer, presets, bass, treble, balance, stereo width",
                            actionLabel = "Open",
                            onAction = onOpenEqualizer,
                        )
                    }
                    loudness(loaded, viewModel)
                    library(
                        prefs = loaded,
                        viewModel = viewModel,
                        scanState = scanState,
                        trackCount = trackCount,
                        hidden = hidden.map { it.id to it.title },
                        onPickFolder = { pickingFolder = true },
                        onClearPlays = { confirmClearPlays = true },
                    )
                    video(loaded, viewModel)
                    item(key = "exports-header") { SectionHeader("Exports and projects") }
                    item(key = "exports") {
                        ActionRow(
                            title = "Exports and saved projects",
                            subtitle = "Progress, history, saved projects and the storage they use",
                            actionLabel = "Open",
                            onAction = onOpenExports,
                        )
                    }
                    item(key = "widgets-header") { SectionHeader("Home-screen widget") }
                    item(key = "widgets") {
                        InfoRow(
                            title = "Drifter player widget",
                            subtitle = "Add it from your home screen's widget list and resize it from 2 × 1 to 4 × 4. " +
                                "Each widget has its own settings: touch and hold the widget, then choose its settings.",
                        )
                    }
                    item(key = "about-header") { SectionHeader("About") }
                    item(key = "about") {
                        InfoRow(
                            title = "Drifter $versionName",
                            subtitle = "Works offline. No account, no ads, no analytics, no network permission.",
                        )
                    }
                }
            }
        }
    }

    if (pickingFolder) {
        FolderPickerDialog(
            folders = folders,
            onPick = { path ->
                pickingFolder = false
                viewModel.excludeFolder(path)
            },
            onDismiss = { pickingFolder = false },
        )
    }
    if (confirmClearPlays) {
        ConfirmDialog(
            title = "Clear play history?",
            body = "Recently played and Most played start again from empty. Your music is not affected.",
            confirmLabel = "Clear",
            onConfirm = {
                confirmClearPlays = false
                viewModel.clearPlayHistory()
            },
            onDismiss = { confirmClearPlays = false },
        )
    }
}

private fun LazyListScope.appearance(prefs: UserPreferences, viewModel: SettingsViewModel) {
    item(key = "appearance-header") { SectionHeader("Appearance") }
    item(key = "themes") {
        val selected = ThemeId.fromKey(prefs.themeKey)
        LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            items(ThemeCatalog.all, key = { it.id.storageKey }) { spec ->
                ThemeSwatch(
                    spec = spec,
                    selected = spec.id == selected,
                    onSelect = { viewModel.setTheme(spec.id.storageKey) },
                )
            }
        }
    }
    item(key = "light-in-light") {
        SwitchRow(
            title = "Follow the system's light mode",
            subtitle = "Use Pure Light whenever the system is in light mode",
            checked = prefs.lightThemeInLightMode,
            onChange = viewModel::setLightThemeInLightMode,
        )
    }
    item(key = "high-contrast") {
        SwitchRow(
            title = "High contrast",
            subtitle = "White or black text, stronger colours and outlines, on whichever theme is chosen",
            checked = prefs.highContrast,
            onChange = viewModel::setHighContrast,
        )
    }
    item(key = "theme-ambience") {
        SwitchRow(
            title = "Theme ambience",
            subtitle = "A faint moving background behind the four modes, in the themes that have one: Cybernetic, " +
                "Aurora, Oceanic, Ember, Celestial and Retro Vinyl. It stands still when animations are off, reduced " +
                "motion is on or the phone is saving battery, and is not drawn in high contrast.",
            checked = prefs.themeAmbience,
            onChange = viewModel::setThemeAmbience,
        )
    }
    item(key = "background-picture") { BackgroundPictureRow(highContrast = prefs.highContrast, viewModel = viewModel) }
    item(key = "text-size") {
        InfoRow(
            title = "Text size",
            subtitle = "Drifter's own, on top of the phone's font size; together never more than twice the normal " +
                "size. Widgets and notifications keep the phone's size.",
        )
    }
    items(TextSize.STEPS, key = { "text-size-$it" }) { size ->
        RadioRow(
            label = TextSize.inWords(size),
            selected = TextSize.nearest(prefs.textSize) == size,
            enabled = true,
            onSelect = { viewModel.setTextSize(size) },
        )
    }
    savedLooks(prefs, viewModel)
    item(key = "nav-labels") {
        SwitchRow(
            title = "Navigation labels",
            subtitle = "Show the mode names under the bottom icons",
            checked = prefs.showNavLabels,
            onChange = viewModel::setShowNavLabels,
        )
    }
    item(key = "animations") {
        SwitchRow(
            title = "Animations",
            subtitle = "Turn off to remove all motion",
            checked = prefs.animationsEnabled,
            onChange = viewModel::setAnimationsEnabled,
        )
    }
    item(key = "reduced-motion") {
        SwitchRow(
            title = "Reduced motion",
            subtitle = "Keep fades, drop sliding between modes",
            checked = prefs.reducedMotion,
            enabled = prefs.animationsEnabled,
            onChange = viewModel::setReducedMotion,
        )
    }
    item(key = "haptics") {
        SwitchRow(
            title = "Haptic feedback",
            subtitle = "A light tick when you switch modes or tabs and use the player controls",
            checked = prefs.hapticsEnabled,
            onChange = viewModel::setHapticsEnabled,
        )
    }
}

private fun LazyListScope.carousel(prefs: UserPreferences, viewModel: SettingsViewModel) {
    item(key = "carousel-header") { SectionHeader("Music home carousel") }
    item(key = "carousel-styles") {
        val selected = CarouselStyle.fromKey(prefs.carouselStyle)
        LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(CarouselStyle.entries, key = { it.key }) { style ->
                FilterChip(
                    selected = style == selected,
                    onClick = { viewModel.setCarouselStyle(style) },
                    label = { Text(style.label) },
                )
            }
        }
    }
    item(key = "carousel-size") {
        StepSliderRow(
            title = "Artwork size",
            value = prefs.carouselSizePercent,
            range = 50..90,
            step = 2,
            valueText = { "$it% of the space" },
            onChange = viewModel::setCarouselSizePercent,
        )
    }
    item(key = "carousel-spacing") {
        StepSliderRow(
            title = "Spacing",
            value = prefs.carouselSpacingDp,
            range = 0..40,
            step = 2,
            valueText = { if (it == 0) "None" else "$it dp between covers" },
            onChange = viewModel::setCarouselSpacingDp,
        )
    }
    item(key = "carousel-single-step") {
        SwitchRow(
            title = "One track per swipe",
            subtitle = "Off lets a fast swipe travel past several tracks",
            checked = prefs.carouselSingleStep,
            onChange = viewModel::setCarouselSingleStep,
        )
    }
    item(key = "carousel-reflection") {
        SwitchRow(
            title = "Reflection",
            subtitle = "A faded mirror image under the centred artwork",
            checked = prefs.carouselReflection,
            onChange = viewModel::setCarouselReflection,
        )
    }
}

/** Each mode's description says what it changes today: decoration only, never playback or exports. */
private fun LazyListScope.loudness(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val chosen = GainMode.fromKey(prefs.replayGainMode)
    item(key = "loudness-header") { SectionHeader("Loudness between tracks") }
    items(GainMode.entries, key = { "loudness-" + it.key }) { mode ->
        RadioRow(
            label = when (mode) {
                GainMode.OFF -> "As the files are"
                GainMode.TRACK -> "Every track equally loud"
                GainMode.ALBUM -> "Every album equally loud"
            },
            subtitle = when (mode) {
                GainMode.OFF -> "Nothing is turned up or down"
                GainMode.TRACK -> "For playlists and shuffle"
                GainMode.ALBUM -> "The tracks of an album keep their differences"
            },
            selected = chosen == mode,
            enabled = true,
            onSelect = { viewModel.setReplayGainMode(mode) },
        )
    }
    item(key = "loudness-note") {
        InfoRow(
            title = "Where the loudness comes from",
            subtitle = "From the ReplayGain figures a tagging program wrote into your files. Drifter measures " +
                "nothing and writes nothing: a file without figures plays as it is. Nothing is turned up past full scale.",
        )
    }
}

private fun LazyListScope.performance(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val chosen = PerformanceMode.fromKey(prefs.performanceMode)
    item(key = "performance-header") { SectionHeader("Performance") }
    items(PerformanceMode.entries, key = { "performance-" + it.key }) { mode ->
        RadioRow(
            label = mode.label(),
            subtitle = mode.summary(),
            selected = chosen == mode,
            enabled = true,
            onSelect = { viewModel.setPerformanceMode(mode) },
        )
    }
    item(key = "performance-note") {
        InfoRow(
            title = "Always",
            subtitle = "Visualizers and movement stop when the phone's own battery saver is on or Android reports " +
                "the phone as hot, whichever mode is chosen. Heat is reported from Android 10.",
        )
    }
}

private fun PerformanceMode.label(): String = when (this) {
    PerformanceMode.AUTOMATIC -> "Automatic"
    PerformanceMode.BATTERY_SAVER -> "Battery saver"
    PerformanceMode.BALANCED -> "Balanced"
    PerformanceMode.HIGH_PERFORMANCE -> "High performance"
}

private fun PerformanceMode.summary(): String = when (this) {
    PerformanceMode.AUTOMATIC ->
        "Full visualizers; they pause during exports and recordings, and run at half rate when the phone is warm"
    PerformanceMode.BATTERY_SAVER -> "No visualizers; fades instead of movement"
    PerformanceMode.BALANCED -> "Visualizers at half the screen's rate; they pause during exports and recordings"
    PerformanceMode.HIGH_PERFORMANCE ->
        "Full visualizers, also during exports and recordings; half rate when the phone is warm"
}

private fun LazyListScope.general(prefs: UserPreferences, viewModel: SettingsViewModel) {
    item(key = "general-header") { SectionHeader("General") }
    item(key = "open-last") {
        SwitchRow(
            title = "Open where I left off",
            subtitle = "Start in the mode that was open last time",
            checked = prefs.openLastMode,
            onChange = viewModel::setOpenLastMode,
        )
    }
    item(key = "default-mode-title") {
        InfoRow(
            title = "Start in",
            subtitle = if (prefs.openLastMode) "Turn off \"Open where I left off\" to choose" else "The mode shown when Drifter opens",
        )
    }
    items(AppMode.entries, key = { "mode-" + it.name }) { mode ->
        RadioRow(
            label = mode.label,
            selected = prefs.defaultMode == mode,
            enabled = !prefs.openLastMode,
            onSelect = { viewModel.setDefaultMode(mode) },
        )
    }
}

private fun LazyListScope.library(
    prefs: UserPreferences,
    viewModel: SettingsViewModel,
    scanState: ScanState,
    trackCount: Int,
    hidden: List<Pair<Long, String>>,
    onPickFolder: () -> Unit,
    onClearPlays: () -> Unit,
) {
    item(key = "library-header") { SectionHeader("Music library") }
    item(key = "scan") {
        ActionRow(
            title = "Scan library now",
            subtitle = when (scanState) {
                ScanState.Idle -> "$trackCount tracks in the library"
                ScanState.Scanning -> "Scanning…"
                is ScanState.Done -> "${scanState.total} tracks  ·  ${scanState.changed} updated, ${scanState.removed} removed in the last scan"
                ScanState.NoAccess -> "Drifter does not have permission to read your music"
                is ScanState.Failed -> "Last scan failed: ${scanState.reason}"
            },
            actionLabel = "Scan",
            enabled = scanState != ScanState.Scanning && viewModel.hasLibraryAccess(),
            onAction = viewModel::rescan,
        )
    }
    item(key = "min-duration") {
        MinDurationRow(seconds = prefs.minTrackDurationSec, onChange = viewModel::setMinTrackDurationSec)
    }
    item(key = "excluded-title") {
        ActionRow(
            title = "Excluded folders",
            subtitle = if (prefs.excludedFolders.isEmpty()) {
                "Music in an excluded folder, and its subfolders, is left out of the library"
            } else {
                "${prefs.excludedFolders.size} excluded"
            },
            actionLabel = "Add",
            onAction = onPickFolder,
        )
    }
    items(prefs.excludedFolders.sorted(), key = { "excluded-$it" }) { path ->
        ActionRow(title = path, subtitle = "", actionLabel = "Include again", indent = true, onAction = { viewModel.includeFolder(path) })
    }
    item(key = "hidden-title") {
        InfoRow(
            title = "Hidden tracks",
            subtitle = if (hidden.isEmpty()) "None. Hide a track from its menu in the library." else "${hidden.size} hidden",
        )
    }
    items(hidden, key = { "hidden-${it.first}" }) { (id, title) ->
        ActionRow(title = title, subtitle = "", actionLabel = "Show again", indent = true, onAction = { viewModel.unhide(id) })
    }
    item(key = "clear-search") {
        ActionRow(
            title = "Search history",
            subtitle = "Forget the searches shown on the search screen",
            actionLabel = "Clear",
            onAction = viewModel::clearSearchHistory,
        )
    }
    item(key = "clear-plays") {
        ActionRow(
            title = "Play history",
            subtitle = "Reset Recently played and Most played",
            actionLabel = "Clear",
            onAction = onClearPlays,
        )
    }
}
