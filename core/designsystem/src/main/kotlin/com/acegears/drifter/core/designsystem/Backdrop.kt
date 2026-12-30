package com.acegears.drifter.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.acegears.drifter.core.common.BackdropCrop
import com.acegears.drifter.core.common.BackdropShade
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A picture of the user's, read for use as the background of the modes: itself, no larger
 * than a screen needs, and the colours of a small copy of it ([samples], with alpha), from
 * which the shade it needs is worked out. The file is only ever read.
 */
class BackdropPicture(val image: ImageBitmap, val samples: IntArray)

/**
 * Reads the picture at [uri] (a document the user chose, or a file) the right way up,
 * fitted into [longSidePx] each way. Null when it cannot be read: gone, access taken back,
 * or not a picture.
 */
suspend fun loadBackdrop(context: Context, uri: String, longSidePx: Int): BackdropPicture? = withContext(Dispatchers.IO) {
    try {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(longSidePx.coerceIn(MIN_LONG_SIDE, MAX_LONG_SIDE))
            // Its colours are read below, which a picture kept on the graphics chip does not allow.
            .allowHardware(false)
            .build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?: return@withContext null
        if (bitmap.width < 1 || bitmap.height < 1) return@withContext null
        val across = SAMPLES_ACROSS.coerceAtMost(bitmap.width)
        val down = (bitmap.height.toLong() * across / bitmap.width).toInt().coerceAtLeast(1)
        val small = if (across == bitmap.width) bitmap else Bitmap.createScaledBitmap(bitmap, across, down, true)
        val samples = IntArray(small.width * small.height)
        small.getPixels(samples, 0, small.width, 0, 0, small.width, small.height)
        if (small !== bitmap) small.recycle()
        BackdropPicture(bitmap.asImageBitmap(), samples)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Whatever the reason, the answer for the screen is the same: there is no picture to show.
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

/**
 * The name of the document at [uri] if it can still be read as a picture, for Settings to
 * say which picture is shown; null when it cannot (the same answer [loadBackdrop] gives,
 * found on a small copy).
 */
suspend fun backdropName(context: Context, uri: String): String? = withContext(Dispatchers.IO) {
    try {
        val parsed = Uri.parse(uri)
        val request = ImageRequest.Builder(context).data(uri).size(MIN_LONG_SIDE).allowHardware(false).build()
        if (SingletonImageLoader.get(context).execute(request) !is SuccessResult) return@withContext null
        val named = context.contentResolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
        named?.takeIf { it.isNotBlank() } ?: parsed.lastPathSegment?.takeIf { it.isNotBlank() } ?: "a picture"
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/** The picture at [uri] once it has been read; null before that, when there is none, and when it cannot be read. */
@Composable
fun rememberBackdrop(uri: String): BackdropPicture? {
    val context = LocalContext.current.applicationContext
    val picture by produceState<BackdropPicture?>(initialValue = null, uri) {
        value = null
        if (uri.isNotEmpty()) {
            val screen = context.resources.displayMetrics
            value = loadBackdrop(context, uri, maxOf(screen.widthPixels, screen.heightPixels))
        }
    }
    return picture
}

/**
 * How much of this theme's background colour must lie over a picture with these [samples]
 * for the theme's text and accent to stay readable on it (`BackdropShade`, tested). A part
 * of the picture that is see-through shows the background already and is counted so.
 */
fun ThemeSpec.backdropShade(samples: IntArray): Float {
    val behind = background.toArgb() and 0xFFFFFF
    val seen = IntArray(samples.size) { index ->
        val sample = samples[index]
        val alpha = sample ushr 24
        if (alpha == 255) sample and 0xFFFFFF else BackdropShade.shaded(sample and 0xFFFFFF, behind, 1f - alpha / 255f)
    }
    return BackdropShade.needed(behind, textPrimary.toArgb() and 0xFFFFFF, textSecondary.toArgb() and 0xFFFFFF, accent.toArgb() and 0xFFFFFF, seen)
}

/**
 * Draws [image] so that it fills this scope: its middle, cropped, never stretched; then
 * [background] over it at [shade] (0 leaves the picture as it is, 1 hides it).
 */
fun DrawScope.drawBackdrop(image: ImageBitmap, background: Color, shade: Float) {
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    if (width < 1 || height < 1) return
    val part = BackdropCrop.toFill(image.width, image.height, width, height)
    drawImage(
        image = image,
        srcOffset = IntOffset(part.left, part.top),
        srcSize = IntSize(part.width, part.height),
        dstSize = IntSize(width, height),
        filterQuality = FilterQuality.Medium,
    )
    val share = if (shade.isNaN()) 1f else shade.coerceIn(0f, 1f)
    if (share > 0f) drawRect(background.copy(alpha = share))
}

/**
 * The user's picture behind whatever is put over it, under as much of the theme's
 * background colour as the theme's words need. Until that has been worked out (and again
 * whenever the theme's colours change) the picture is hidden: never a moment of unreadable
 * text. It is decoration and has no place among what a screen reader reads.
 */
@Composable
fun BackdropLayer(picture: BackdropPicture, spec: ThemeSpec, modifier: Modifier = Modifier) {
    val shade by produceState(initialValue = 1f, picture, spec.background, spec.textPrimary, spec.textSecondary, spec.accent) {
        value = 1f
        value = withContext(Dispatchers.Default) { spec.backdropShade(picture.samples) }
    }
    Canvas(modifier = modifier) { drawBackdrop(picture.image, spec.background, shade) }
}

private const val SAMPLES_ACROSS = 256
private const val MIN_LONG_SIDE = 64
private const val MAX_LONG_SIDE = 1600
