package com.acegears.drifter.core.designsystem

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.acegears.drifter.core.common.TextFit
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

/** Room kept free either side of a tab's label, in dp: the item's own padding and a little more. */
private const val TAB_LABEL_MARGIN_DP = 12f

/**
 * The label under a tab. It follows the phone's font size setting only up to
 * [MAX_TAB_LABEL_SCALE]: four tabs share the width of the screen, and at the largest sizes a
 * two-word label would lose its second word ("Audio edit" and "Video edit" both shown as
 * a bare first word; found by `LargeTextTest`). On a narrow screen it steps down further,
 * as far as needed for the widest of [all] the labels to fit, so the tabs stay the same
 * size as each other (found by the same test on a 320 dp screen). Everything else in the
 * app scales fully.
 */
@Composable
fun TabLabel(text: String, all: List<String> = listOf(text)) {
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    val windowWidthPx = LocalWindowInfo.current.containerSize.width
    val scale = remember(density, style, all, windowWidthPx) {
        val capped = density.fontScale.coerceAtMost(MAX_TAB_LABEL_SCALE)
        val atCapped = Density(density.density, capped)
        val widest = all.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1, density = atCapped).size.width }
        val available = windowWidthPx.toFloat() / all.size.coerceAtLeast(1) - TAB_LABEL_MARGIN_DP * density.density
        TextFit.scale(capped, widest.toFloat(), available)
    }
    CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
        Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
