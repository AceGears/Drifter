package com.acegears.drifter.core.designsystem

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.acegears.drifter.core.model.AppMode

/** Display name of a primary mode. */
val AppMode.label: String
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> "Music Player"
        AppMode.MUSIC_EDITOR -> "Music Editor"
        AppMode.VIDEO_PLAYER -> "Video Player"
        AppMode.VIDEO_EDITOR -> "Video Editor"
    }

/** Short label used under the navigation icons. */
val AppMode.shortLabel: String
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> "Music"
        AppMode.MUSIC_EDITOR -> "Audio edit"
        AppMode.VIDEO_PLAYER -> "Video"
        AppMode.VIDEO_EDITOR -> "Video edit"
    }

val AppMode.icon: ImageVector
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> DrifterIcons.ModeMusic
        AppMode.MUSIC_EDITOR -> DrifterIcons.ModeMusicEdit
        AppMode.VIDEO_PLAYER -> DrifterIcons.ModeVideo
        AppMode.VIDEO_EDITOR -> DrifterIcons.ModeVideoEdit
    }

/** The most a tab's label grows with the phone's font size. */
private const val MAX_TAB_LABEL_SCALE = 1.3f

/**
 * The label under a tab's icon. It follows the phone's font size only up to
 * [MAX_TAB_LABEL_SCALE]: four tabs share the width of the screen, and at the largest sizes a
 * label that kept growing lost its second word ("Audio edit" and "Video edit" both became
 * a bare first word; found by `LargeTextTest`). Everything else in the app scales fully.
 */
@Composable
fun TabLabel(text: String) {
    val density = LocalDensity.current
    val capped = remember(density) { Density(density.density, density.fontScale.coerceAtMost(MAX_TAB_LABEL_SCALE)) }
    CompositionLocalProvider(LocalDensity provides capped) {
        Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
