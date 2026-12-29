package com.acegears.drifter.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.core.designsystem.ThemeSpec
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.CarouselStyle
import com.acegears.drifter.core.model.Folder
import com.acegears.drifter.media.library.ScanState
import kotlin.math.roundToInt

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
                    general(loaded, viewModel)
                    carousel(loaded, viewModel)
                    item(key = "player-header") { SectionHeader("Music player") }
                    item(key = "equalizer") {
                        ActionRow(
                            title = "Equalizer and audio enhancement",
                            subtitle = "10-band equalizer, presets, bass, treble, balance, stereo width",
                            actionLabel = "Open",
                            onAction = onOpenEqualizer,
                        )
                    }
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

// Rows

@Composable
internal fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xl, bottom = Spacing.sm),
    )
}

@Composable
private fun RowText(title: String, subtitle: String, enabled: Boolean, modifier: Modifier = Modifier) {
    val alpha = if (enabled) 1f else 0.5f
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
internal fun InfoRow(title: String, subtitle: String) {
    RowText(
        title = title,
        subtitle = subtitle,
        enabled = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        RowText(title, subtitle, enabled, Modifier.weight(1f))
        // The whole row is the toggle; the switch itself is not separately focusable.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun RadioRow(label: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = Spacing.touchTarget)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        RowText(label, "", enabled)
    }
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    indent: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (indent) Spacing.touchTarget else 64.dp)
            .padding(start = if (indent) Spacing.xxl else Spacing.lg, end = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        RowText(title, subtitle, true, Modifier.weight(1f))
        TextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
    }
}

@Composable
private fun MinDurationRow(seconds: Int, onChange: (Int) -> Unit) {
    // Local while dragging; saved (and the library rescanned) only when the thumb is released.
    var dragging by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    val shown = dragging.roundToInt()
    val summary = if (shown == 0) "Off: every music file is included" else "Leave out files shorter than $shown seconds"
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        RowText("Minimum track length", summary, true)
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            onValueChangeFinished = { onChange(dragging.roundToInt()) },
            valueRange = 0f..120f,
            steps = 23,
            modifier = Modifier.semantics {
                contentDescription = "Minimum track length"
                stateDescription = summary
            },
        )
    }
}

/** A whole-number slider. The value is saved when the thumb is released. */
@Composable
internal fun StepSliderRow(
    title: String,
    value: Int,
    range: IntRange,
    step: Int,
    valueText: (Int) -> String,
    onChange: (Int) -> Unit,
) {
    var dragging by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val shown = (dragging / step).roundToInt() * step
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        RowText(title, valueText(shown), true)
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            onValueChangeFinished = { onChange(shown) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueText(shown)
            },
        )
    }
}

/** A miniature of a theme drawn in that theme's own colours, so choosing is a live preview. */
@Composable
private fun ThemeSwatch(spec: ThemeSpec, selected: Boolean, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(spec.cornerRadiusDp.coerceAtMost(16).dp)
    Column(
        modifier = Modifier
            .width(112.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Surface(
            color = spec.background,
            shape = shape,
            border = BorderStroke(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            ),
            modifier = Modifier.fillMaxWidth().height(84.dp),
        ) {
            Column(modifier = Modifier.padding(Spacing.sm), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(spec.accent))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(spec.accentSecondary))
                    if (selected) {
                        Icon(
                            imageVector = DrifterIcons.Check,
                            contentDescription = null,
                            tint = spec.textPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(22.dp).clip(shape).background(spec.surfaceRaised)) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 6.dp)
                            .width(44.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(spec.textPrimary),
                    )
                }
                Box(Modifier.width(60.dp).height(4.dp).clip(CircleShape).background(spec.textSecondary))
            }
        }
        Text(
            text = spec.id.displayName,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderPickerDialog(folders: List<Folder>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exclude a folder") },
        text = {
            if (folders.isEmpty()) {
                Text("There are no folders with music in the library to exclude.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(folders, key = { it.path }) { folder ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onPick(folder.path) }
                                .heightIn(min = Spacing.touchTarget)
                                .padding(vertical = Spacing.sm),
                        ) {
                            Text(folder.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = folder.path,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
