package com.acegears.drifter.feature.settings

import com.acegears.drifter.core.datastore.UserPreferences
import kotlin.math.roundToInt

private val SUBTITLE_COLORS = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan", "green" to "Green")

/** The Video Player's settings: playback, gestures, subtitle appearance and left-out folders. */
internal fun SettingsList.video(prefs: UserPreferences, viewModel: SettingsViewModel) {
    section("video-header", "Video player")
    switchRow(
        key = "video-resume",
        title = "Continue where I stopped",
        subtitle = "A video opens at the position you left it",
        checked = prefs.videoResume,
        onChange = viewModel::setVideoResume,
    )
    stepSliderRow(
        key = "video-skip",
        title = "Skip buttons and double tap",
        value = prefs.videoSkipSeconds,
        range = 5..30,
        step = 5,
        valueText = { "$it seconds" },
        onChange = viewModel::setVideoSkipSeconds,
    )
    stepSliderRow(
        key = "video-hide",
        title = "Hide the controls after",
        value = prefs.videoControlsHideSeconds,
        range = 2..10,
        step = 1,
        valueText = { "$it seconds" },
        onChange = viewModel::setVideoControlsHideSeconds,
    )
    switchRow(
        key = "video-pip",
        title = "Picture in picture when leaving",
        subtitle = "Going home while a video plays keeps it in a small floating window",
        checked = prefs.videoAutoPip,
        onChange = viewModel::setVideoAutoPip,
    )

    section("video-gestures-header", "Video gestures")
    switchRow(
        key = "video-g-double",
        title = "Double tap",
        subtitle = "Left and right skip, the middle plays or pauses. Off makes a single tap respond faster",
        checked = prefs.videoGestureDoubleTap,
        onChange = viewModel::setVideoGestureDoubleTap,
    )
    switchRow("video-g-seek", "Swipe sideways to seek", "", prefs.videoGestureSeek, viewModel::setVideoGestureSeek)
    switchRow("video-g-brightness", "Swipe up or down on the left for brightness", "", prefs.videoGestureBrightness, viewModel::setVideoGestureBrightness)
    switchRow("video-g-volume", "Swipe up or down on the right for volume", "", prefs.videoGestureVolume, viewModel::setVideoGestureVolume)
    switchRow("video-g-zoom", "Pinch to zoom and move the picture", "", prefs.videoGestureZoom, viewModel::setVideoGestureZoom)
    switchRow("video-g-hold", "Press and hold for double speed", "", prefs.videoGestureHoldSpeed, viewModel::setVideoGestureHoldSpeed)

    section("subtitle-header", "Video subtitles")
    stepSliderRow(
        key = "subtitle-size",
        title = "Text size",
        value = (prefs.subtitleTextScale * 100).roundToInt(),
        range = 60..250,
        step = 10,
        valueText = { "$it%" },
        onChange = { viewModel.setSubtitleTextScale(it / 100f) },
    )
    rows(SUBTITLE_COLORS, key = { "subtitle-color-${it.first}" }, find = { "${it.second} text colour" }) { (key, label) ->
        RadioRow(label = "$label text", selected = prefs.subtitleColor == key, enabled = true, onSelect = { viewModel.setSubtitleColor(key) })
    }
    switchRow(
        key = "subtitle-outline",
        title = "Dark outline",
        subtitle = "Keeps the text readable over bright pictures",
        checked = prefs.subtitleOutline,
        onChange = viewModel::setSubtitleOutline,
    )
    stepSliderRow(
        key = "subtitle-background",
        title = "Background behind the text",
        value = prefs.subtitleBackgroundPercent,
        range = 0..100,
        step = 10,
        valueText = { if (it == 0) "None" else "$it% dark" },
        onChange = viewModel::setSubtitleBackgroundPercent,
    )
    stepSliderRow(
        key = "subtitle-bottom",
        title = "Height above the bottom edge",
        value = prefs.subtitleBottomPercent,
        range = 0..40,
        step = 2,
        valueText = { "$it% of the screen" },
        onChange = viewModel::setSubtitleBottomPercent,
    )

    section("video-library-header", "Video library")
    if (prefs.videoExcludedFolders.isEmpty()) {
        infoRow(
            key = "video-excluded-none",
            title = "No folders are left out",
            subtitle = "To leave a folder out, open it under Videos, Folders and use its menu. Nothing is ever deleted.",
        )
    } else {
        together {
            infoRow(key = "video-excluded-title", title = "Folders left out of the video library", subtitle = "Their videos are not listed. The files are untouched.")
            rows(prefs.videoExcludedFolders.sorted(), key = { "video-excluded-$it" }, find = { it }) { path ->
                ActionRow(title = path, subtitle = "", actionLabel = "Include again", indent = true, onAction = { viewModel.includeVideoFolder(path) })
            }
        }
    }
}
