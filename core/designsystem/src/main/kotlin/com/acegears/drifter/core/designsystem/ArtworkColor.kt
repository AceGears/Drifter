package com.acegears.drifter.core.designsystem

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.acegears.drifter.core.common.AccentColors
import com.acegears.drifter.core.common.DominantColor
import com.acegears.drifter.core.common.HighContrast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The accent colour suggested by a piece of artwork, already adjusted to be readable on
 * [background]. Null while loading, when there is no artwork, or when it cannot be read.
 */
@Composable
fun rememberArtworkAccent(uri: String, background: Color): Color? {
    val context = LocalContext.current.applicationContext
    val accent by produceState<Color?>(initialValue = null, uri, background) {
        value = if (uri.isEmpty()) null else artworkAccent(context, uri, background)
    }
    return accent
}

/**
 * The accent the picture at [uri] gives, readable on [background]; null when there is no
 * picture or it has no colour to take.
 */
suspend fun artworkAccent(context: Context, uri: String, background: Color): Color? = withContext(Dispatchers.Default) {
    // A thumbnail is plenty for choosing a colour, and it must be a software bitmap to read pixels.
    val request = ImageRequest.Builder(context)
        .data(uri)
        .size(SAMPLE_SIZE)
        .allowHardware(false)
        .build()
    val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        ?: return@withContext null
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val picked = DominantColor.pick(pixels) ?: return@withContext null
    val readable = DominantColor.readableOn(picked, background.toArgb() and 0xFFFFFF)
    Color(0xFF000000.toInt() or readable)
}

/** A text colour that reads well on top of [accent]. */
fun contentColorOn(accent: Color): Color = if (accent.luminance() > 0.35f) Color(0xFF14161A) else Color(0xFFFFFFFF)

/** This theme with its accent replaced, used by the Adaptive Artwork theme. */
fun ThemeSpec.withAccent(accent: Color): ThemeSpec = copy(accent = accent, onAccent = contentColorOn(accent))

private const val SAMPLE_SIZE = 48

/**
 * This theme with an accent colour the user chose ([rgb], without alpha). The colour is
 * adjusted only as far as needed to read on the theme's surfaces and to carry readable text;
 * the raised surface is the hardest of them, so what reads there reads everywhere.
 */
fun ThemeSpec.withChosenAccent(rgb: Int): ThemeSpec {
    val pair = AccentColors.derive(rgb, surfaceRaised.toArgb() and 0xFFFFFF)
    return copy(accent = Color(0xFF000000.toInt() or pair.accent), onAccent = Color(0xFF000000.toInt() or pair.onAccent))
}

/**
 * This theme in high contrast: text and outlines in pure white or black, and its surfaces
 * and accents pulled apart until each pair reads at seven to one (`HighContrast`, tested for
 * any colours). Secondary text takes the main text colour: dimmer text is what high
 * contrast is there to remove.
 */
fun ThemeSpec.highContrast(): ThemeSpec {
    fun Color.rgb(): Int = toArgb() and 0xFFFFFF
    fun Int.opaque(): Color = Color(0xFF000000.toInt() or this)
    val made = HighContrast.of(isDark, background.rgb(), surface.rgb(), surfaceRaised.rgb(), listOf(accent.rgb(), accentSecondary.rgb(), danger.rgb()))
    val text = made.text.opaque()
    return copy(
        background = made.background.opaque(),
        surface = made.surface.opaque(),
        surfaceRaised = made.surfaceRaised.opaque(),
        outline = text,
        textPrimary = text,
        textSecondary = text,
        accent = made.accents[0].accent.opaque(),
        onAccent = made.accents[0].onAccent.opaque(),
        accentSecondary = made.accents[1].accent.opaque(),
        danger = made.accents[2].accent.opaque(),
    )
}
