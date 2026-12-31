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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.common.SettingsSearch
import com.acegears.drifter.core.common.TextSize
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.media.dsp.PlayFade
import com.acegears.drifter.media.dsp.TrackFades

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
    // Not saved with the screen: what is looked for is forgotten when Settings is left.
    var typed by remember { mutableStateOf("") }
    val allState = rememberLazyListState()
    val foundState = remember(typed) { LazyListState() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            val loaded = prefs
            if (loaded != null) {
                SettingsSearchField(typed = typed, onChange = { typed = it })
                val list = SettingsList(typed).apply {
                    appearance(loaded, viewModel)
                    personalise(loaded, viewModel)
                    visualizer(loaded, viewModel)
                    performance(loaded, viewModel)
                    general(loaded, viewModel)
                    carousel(loaded, viewModel)
                    player(loaded, viewModel, onOpenEqualizer)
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
                    theRest(versionName, onOpenExports)
                }
                if (list.found == 0) {
                    MessagePanel(
                        icon = DrifterIcons.Search,
                        title = "Nothing found",
                        body = SettingsSearch.nothingFound(typed),
                        actions = { TextButton(onClick = { typed = "" }) { Text("Show all settings") } },
                    )
                } else {
                    // A search's results start at their top; the whole list keeps its place for when the search is cleared.
                    val searching = SettingsSearch.terms(typed).isNotEmpty()
                    LazyColumn(
                        state = if (searching) foundState else allState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = Spacing.xxl),
                    ) {
                        list.into(this)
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

/** The music player's own settings that have no section of their own elsewhere. */
private fun SettingsList.player(prefs: UserPreferences, viewModel: SettingsViewModel, onOpenEqualizer: () -> Unit) {
    section("player-header", "Music player")
    together {
        stepSliderRow(
            key = "track-fade",
            title = "Fade between tracks",
            value = prefs.trackFadeSeconds,
            range = 0..TrackFades.MAX_SECONDS,
            step = 1,
            valueText = { if (it == 0) "Off" else if (it == 1) "1 second" else "$it seconds" },
            onChange = viewModel::setTrackFadeSeconds,
        )
        infoRow(
            key = "track-fade-note",
            title = "How the fade works",
            subtitle = "A track played to its end goes down over these seconds and the next comes up. " +
                "A track you choose or skip to starts at full loudness. The two are not heard at once.",
        )
    }
    together {
        stepSliderRow(
            key = "pause-fade",
            title = "Fade at pause and play",
            value = prefs.pauseFadeMs,
            range = 0..PlayFade.MAX_MS,
            step = PlayFade.STEP_MS,
            valueText = { PlayFade.inWords(it) },
            onChange = viewModel::setPauseFadeMs,
        )
        infoRow(
            key = "pause-fade-note",
            title = "How the fade at pause works",
            subtitle = "When you pause, the sound goes down over this time before the music stops, and when you play " +
                "again it comes up. A track you choose starts at full loudness, and when another app takes the " +
                "sound or headphones are unplugged the music stops at once.",
        )
    }
    actionRow(
        key = "equalizer",
        title = "Equalizer and audio enhancement",
        subtitle = "10-band equalizer, presets, bass, treble, balance, stereo width",
        actionLabel = "Open",
        onAction = onOpenEqualizer,
    )
}

private fun SettingsList.theRest(versionName: String, onOpenExports: () -> Unit) {
    section("exports-header", "Exports and projects")
    actionRow(
        key = "exports",
        title = "Exports and saved projects",
        subtitle = "Progress, history, saved projects and the storage they use",
        actionLabel = "Open",
        onAction = onOpenExports,
    )
    section("widgets-header", "Home-screen widget")
    infoRow(
        key = "widgets",
        title = "Drifter player widget",
        subtitle = "Add it from your home screen's widget list and resize it from 2 × 1 to 4 × 4. " +
            "Each widget has its own settings: touch and hold the widget, then choose its settings.",
    )
    section("about-header", "About")
    infoRow(
        key = "about",
        title = "Drifter $versionName",
        subtitle = "Works offline. No account, no ads, no analytics, no network permission.",
    )
}

private fun SettingsList.appearance(prefs: UserPreferences, viewModel: SettingsViewModel) {
    section("appearance-header", "Appearance")
    row(key = "themes", find = "Theme " + ThemeCatalog.all.joinToString(" ") { it.id.displayName + " " + it.id.tagline }) {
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
    switchRow(
        key = "light-in-light",
        title = "Follow the system's light mode",
        subtitle = "Use Pure Light whenever the system is in light mode",
        checked = prefs.lightThemeInLightMode,
        onChange = viewModel::setLightThemeInLightMode,
    )
    switchRow(
        key = "high-contrast",
        title = "High contrast",
        subtitle = "White or black text, stronger colours and outlines, on whichever theme is chosen",
        checked = prefs.highContrast,
        onChange = viewModel::setHighContrast,
    )
    switchRow(
        key = "theme-ambience",
        title = "Theme ambience",
        subtitle = "A faint moving background behind the four modes, in the themes that have one: Cybernetic, " +
            "Aurora, Oceanic, Ember, Celestial and Retro Vinyl. It stands still when animations are off, reduced " +
            "motion is on or the phone is saving battery, and is not drawn in high contrast.",
        checked = prefs.themeAmbience,
        onChange = viewModel::setThemeAmbience,
    )
    row(key = "background-picture", find = "Background picture image photo wallpaper") {
        BackgroundPictureRow(highContrast = prefs.highContrast, viewModel = viewModel)
    }
    together {
        infoRow(
            key = "text-size",
            title = "Text size",
            subtitle = "Drifter's own, on top of the phone's font size; together never more than twice the normal " +
                "size. Widgets and notifications keep the phone's size.",
        )
        rows(TextSize.STEPS, key = { "text-size-$it" }, find = { TextSize.inWords(it) }) { size ->
            RadioRow(
                label = TextSize.inWords(size),
                selected = TextSize.nearest(prefs.textSize) == size,
                enabled = true,
                onSelect = { viewModel.setTextSize(size) },
            )
        }
    }
    savedLooks(prefs, viewModel)
    switchRow(
        key = "nav-labels",
        title = "Navigation labels",
        subtitle = "Show the mode names under the bottom icons",
        checked = prefs.showNavLabels,
        onChange = viewModel::setShowNavLabels,
    )
    switchRow(
        key = "animations",
        title = "Animations",
        subtitle = "Turn off to remove all motion",
        checked = prefs.animationsEnabled,
        onChange = viewModel::setAnimationsEnabled,
    )
    switchRow(
        key = "reduced-motion",
        title = "Reduced motion",
        subtitle = "Keep fades, drop sliding between modes",
        checked = prefs.reducedMotion,
        enabled = prefs.animationsEnabled,
        onChange = viewModel::setReducedMotion,
    )
    switchRow(
        key = "haptics",
        title = "Haptic feedback",
        subtitle = "A light tick when you switch modes or tabs and use the player controls",
        checked = prefs.hapticsEnabled,
        onChange = viewModel::setHapticsEnabled,
    )
}

/** Each mode's description says what it changes today: decoration only, never playback or exports. */
private fun SettingsList.performance(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val chosen = PerformanceMode.fromKey(prefs.performanceMode)
    section("performance-header", "Performance")
    together("Mode battery heat") {
        rows(PerformanceMode.entries, key = { "performance-" + it.key }, find = { it.label() + " " + it.summary() }) { mode ->
            RadioRow(
                label = mode.label(),
                subtitle = mode.summary(),
                selected = chosen == mode,
                enabled = true,
                onSelect = { viewModel.setPerformanceMode(mode) },
            )
        }
        infoRow(
            key = "performance-note",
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

private fun SettingsList.general(prefs: UserPreferences, viewModel: SettingsViewModel) {
    section("general-header", "General")
    switchRow(
        key = "open-last",
        title = "Open where I left off",
        subtitle = "Start in the mode that was open last time",
        checked = prefs.openLastMode,
        onChange = viewModel::setOpenLastMode,
    )
    together {
        infoRow(
            key = "default-mode-title",
            title = "Start in",
            subtitle = if (prefs.openLastMode) "Turn off \"Open where I left off\" to choose" else "The mode shown when Drifter opens",
        )
        rows(AppMode.entries, key = { "mode-" + it.name }, find = { it.label }) { mode ->
            RadioRow(
                label = mode.label,
                selected = prefs.defaultMode == mode,
                enabled = !prefs.openLastMode,
                onSelect = { viewModel.setDefaultMode(mode) },
            )
        }
    }
}
