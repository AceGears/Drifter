package com.acegears.drifter.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.CarouselStyle
import com.acegears.drifter.media.dsp.GainMode
import com.acegears.drifter.media.library.ScanState

/** The music home's carousel. */
internal fun SettingsList.carousel(prefs: UserPreferences, viewModel: SettingsViewModel) {
    section("carousel-header", "Music home carousel")
    row(key = "carousel-styles", find = "Style " + CarouselStyle.entries.joinToString(" ") { it.label }) {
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
    stepSliderRow(
        key = "carousel-size",
        title = "Artwork size",
        value = prefs.carouselSizePercent,
        range = 50..90,
        step = 2,
        valueText = { "$it% of the space" },
        onChange = viewModel::setCarouselSizePercent,
    )
    stepSliderRow(
        key = "carousel-spacing",
        title = "Spacing",
        value = prefs.carouselSpacingDp,
        range = 0..40,
        step = 2,
        valueText = { if (it == 0) "None" else "$it dp between covers" },
        onChange = viewModel::setCarouselSpacingDp,
    )
    switchRow(
        key = "carousel-single-step",
        title = "One track per swipe",
        subtitle = "Off lets a fast swipe travel past several tracks",
        checked = prefs.carouselSingleStep,
        onChange = viewModel::setCarouselSingleStep,
    )
    switchRow(
        key = "carousel-reflection",
        title = "Reflection",
        subtitle = "A faded mirror image under the centred artwork",
        checked = prefs.carouselReflection,
        onChange = viewModel::setCarouselReflection,
    )
}

internal fun SettingsList.loudness(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val chosen = GainMode.fromKey(prefs.replayGainMode)
    section("loudness-header", "Loudness between tracks")
    together("ReplayGain volume") {
        rows(GainMode.entries, key = { "loudness-" + it.key }, find = { it.label() + " " + it.summary() }) { mode ->
            RadioRow(
                label = mode.label(),
                subtitle = mode.summary(),
                selected = chosen == mode,
                enabled = true,
                onSelect = { viewModel.setReplayGainMode(mode) },
            )
        }
        infoRow(
            key = "loudness-note",
            title = "Where the loudness comes from",
            subtitle = "From the ReplayGain figures a tagging program wrote into your files. Drifter measures " +
                "nothing and writes nothing: a file without figures plays as it is. Nothing is turned up past full scale.",
        )
    }
}

private fun GainMode.label(): String = when (this) {
    GainMode.OFF -> "As the files are"
    GainMode.TRACK -> "Every track equally loud"
    GainMode.ALBUM -> "Every album equally loud"
}

private fun GainMode.summary(): String = when (this) {
    GainMode.OFF -> "Nothing is turned up or down"
    GainMode.TRACK -> "For playlists and shuffle"
    GainMode.ALBUM -> "The tracks of an album keep their differences"
}

internal fun SettingsList.library(
    prefs: UserPreferences,
    viewModel: SettingsViewModel,
    scanState: ScanState,
    trackCount: Int,
    hidden: List<Pair<Long, String>>,
    onPickFolder: () -> Unit,
    onClearPlays: () -> Unit,
) {
    section("library-header", "Music library")
    actionRow(
        key = "scan",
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
    row(key = "min-duration", find = "Minimum track length shortest duration seconds") {
        MinDurationRow(seconds = prefs.minTrackDurationSec, onChange = viewModel::setMinTrackDurationSec)
    }
    together {
        actionRow(
            key = "excluded-title",
            title = "Excluded folders",
            subtitle = if (prefs.excludedFolders.isEmpty()) {
                "Music in an excluded folder, and its subfolders, is left out of the library"
            } else {
                "${prefs.excludedFolders.size} excluded"
            },
            actionLabel = "Add",
            onAction = onPickFolder,
        )
        rows(prefs.excludedFolders.sorted(), key = { "excluded-$it" }, find = { it }) { path ->
            ActionRow(title = path, subtitle = "", actionLabel = "Include again", indent = true, onAction = { viewModel.includeFolder(path) })
        }
    }
    together {
        infoRow(
            key = "hidden-title",
            title = "Hidden tracks",
            subtitle = if (hidden.isEmpty()) "None. Hide a track from its menu in the library." else "${hidden.size} hidden",
        )
        rows(hidden, key = { "hidden-${it.first}" }, find = { it.second }) { (id, title) ->
            ActionRow(title = title, subtitle = "", actionLabel = "Show again", indent = true, onAction = { viewModel.unhide(id) })
        }
    }
    actionRow(
        key = "clear-search",
        title = "Search history",
        subtitle = "Forget the searches shown on the search screen",
        actionLabel = "Clear",
        onAction = viewModel::clearSearchHistory,
    )
    actionRow(
        key = "clear-plays",
        title = "Play history",
        subtitle = "Reset Recently played and Most played",
        actionLabel = "Clear",
        onAction = onClearPlays,
    )
}
