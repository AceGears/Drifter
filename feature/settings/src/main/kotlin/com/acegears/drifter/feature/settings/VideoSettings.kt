package com.acegears.drifter.feature.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import com.acegears.drifter.core.datastore.UserPreferences
import kotlin.math.roundToInt

private val SUBTITLE_COLORS = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan", "green" to "Green")

/** The Video Player's settings: playback, gestures, subtitle appearance and left-out folders. */
internal fun LazyListScope.video(prefs: UserPreferences, viewModel: SettingsViewModel) {
    item(key = "video-header") { SectionHeader("Video player") }
    item(key = "video-resume") {
        SwitchRow(
            title = "Continue where I stopped",
            subtitle = "A video opens at the position you left it",
            checked = prefs.videoResume,
            onChange = viewModel::setVideoResume,
        )
    }
    item(key = "video-skip") {
        StepSliderRow(
            title = "Skip buttons and double tap",
            value = prefs.videoSkipSeconds,
            range = 5..30,
            step = 5,
            valueText = { "$it seconds" },
            onChange = viewModel::setVideoSkipSeconds,
        )
    }
    item(key = "video-hide") {
        StepSliderRow(
            title = "Hide the controls after",
            value = prefs.videoControlsHideSeconds,
            range = 2..10,
            step = 1,
            valueText = { "$it seconds" },
            onChange = viewModel::setVideoControlsHideSeconds,
        )
    }
    item(key = "video-pip") {
        SwitchRow(
            title = "Picture in picture when leaving",
            subtitle = "Going home while a video plays keeps it in a small floating window",
            checked = prefs.videoAutoPip,
            onChange = viewModel::setVideoAutoPip,
        )
    }

    item(key = "video-gestures-header") { SectionHeader("Video gestures") }
    item(key = "video-g-double") {
        SwitchRow(
            title = "Double tap",
            subtitle = "Left and right skip, the middle plays or pauses. Off makes a single tap respond faster",
            checked = prefs.videoGestureDoubleTap,
            onChange = viewModel::setVideoGestureDoubleTap,
        )
    }
    item(key = "video-g-seek") {
        SwitchRow("Swipe sideways to seek", "", prefs.videoGestureSeek, viewModel::setVideoGestureSeek)
    }
    item(key = "video-g-brightness") {
        SwitchRow("Swipe up or down on the left for brightness", "", prefs.videoGestureBrightness, viewModel::setVideoGestureBrightness)
    }
    item(key = "video-g-volume") {
        SwitchRow("Swipe up or down on the right for volume", "", prefs.videoGestureVolume, viewModel::setVideoGestureVolume)
    }
    item(key = "video-g-zoom") {
        SwitchRow("Pinch to zoom and move the picture", "", prefs.videoGestureZoom, viewModel::setVideoGestureZoom)
    }
    item(key = "video-g-hold") {
        SwitchRow("Press and hold for double speed", "", prefs.videoGestureHoldSpeed, viewModel::setVideoGestureHoldSpeed)
    }

    item(key = "subtitle-header") { SectionHeader("Video subtitles") }
    item(key = "subtitle-size") {
        StepSliderRow(
            title = "Text size",
            value = (prefs.subtitleTextScale * 100).roundToInt(),
            range = 60..250,
            step = 10,
            valueText = { "$it%" },
            onChange = { viewModel.setSubtitleTextScale(it / 100f) },
        )
    }
    items(SUBTITLE_COLORS, key = { "subtitle-color-${it.first}" }) { (key, label) ->
        RadioRow(label = "$label text", selected = prefs.subtitleColor == key, enabled = true, onSelect = { viewModel.setSubtitleColor(key) })
    }
    item(key = "subtitle-outline") {
        SwitchRow(
            title = "Dark outline",
            subtitle = "Keeps the text readable over bright pictures",
            checked = prefs.subtitleOutline,
            onChange = viewModel::setSubtitleOutline,
        )
    }
    item(key = "subtitle-background") {
        StepSliderRow(
            title = "Background behind the text",
            value = prefs.subtitleBackgroundPercent,
            range = 0..100,
            step = 10,
            valueText = { if (it == 0) "None" else "$it% dark" },
            onChange = viewModel::setSubtitleBackgroundPercent,
        )
    }
    item(key = "subtitle-bottom") {
        StepSliderRow(
            title = "Height above the bottom edge",
            value = prefs.subtitleBottomPercent,
            range = 0..40,
            step = 2,
            valueText = { "$it% of the screen" },
            onChange = viewModel::setSubtitleBottomPercent,
        )
    }

    item(key = "video-library-header") { SectionHeader("Video library") }
    if (prefs.videoExcludedFolders.isEmpty()) {
        item(key = "video-excluded-none") {
            InfoRow(
                title = "No folders are left out",
                subtitle = "To leave a folder out, open it under Videos, Folders and use its menu. Nothing is ever deleted.",
            )
        }
    } else {
        item(key = "video-excluded-title") {
            InfoRow(title = "Folders left out of the video library", subtitle = "Their videos are not listed. The files are untouched.")
        }
        items(prefs.videoExcludedFolders.sorted(), key = { "video-excluded-$it" }) { path ->
            ActionRow(title = path, subtitle = "", actionLabel = "Include again", indent = true, onAction = { viewModel.includeVideoFolder(path) })
        }
    }
}
