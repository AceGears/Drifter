package com.acegears.drifter.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.acegears.drifter.core.common.SoundCovers
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The picture at [uri] (a document the user chose, or a file) as the JPEG that is kept as a
 * sound project's cover: the right way up, its longer side [SoundCovers.LONG_SIDE] points at
 * most and never made larger, on white where it was see-through (a JPEG has no see-through,
 * and it would come out black). The picture itself is only read. Null when it cannot be
 * read: gone, access taken back, or not a picture.
 *
 * Always a JPEG of Drifter's own making, whatever kind of file was chosen: its form is then
 * known, and its size bounded, for every kind of sound file it goes into.
 */
suspend fun makeCoverJpeg(context: Context, uri: String): ByteArray? = withContext(Dispatchers.IO) {
    try {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(SoundCovers.LONG_SIDE)
            // The size is the most it may be, not what it must be: asked for exactly (the
            // loader's own default), a small picture comes back enlarged to it.
            .precision(Precision.INEXACT)
            // It is drawn into memory below, which a picture kept on the graphics chip does not allow.
            .allowHardware(false)
            .build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?: return@withContext null
        val (width, height) = SoundCovers.fitted(bitmap.width, bitmap.height)
        if (width < 1 || height < 1) return@withContext null
        val flat = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flat)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        val out = ByteArrayOutputStream()
        val made = flat.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        flat.recycle()
        if (made) out.toByteArray() else null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Whatever the reason, the answer for the screen is the same: there is no picture to keep.
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

private const val JPEG_QUALITY = 90
