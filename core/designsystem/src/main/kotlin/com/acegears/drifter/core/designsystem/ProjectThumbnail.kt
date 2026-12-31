package com.acegears.drifter.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.ProjectPicture
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The small picture beside a saved project: a still of its first clip, the cover of the
 * song it was made from, or, where there is neither or the source has gone, [fallback].
 * It is decoration: the row says the project's name. The picture is fitted, never cropped.
 */
@Composable
fun ProjectThumbnail(picture: ProjectPicture, fallback: ImageVector, modifier: Modifier = Modifier) {
    when (picture) {
        is ProjectPicture.Cover -> Artwork(uri = picture.address, contentDescription = null, modifier = modifier, fallback = fallback)
        is ProjectPicture.Still -> {
            val context = LocalContext.current.applicationContext
            val side = with(LocalDensity.current) { THUMBNAIL_SIDE.roundToPx() }
            val still by produceState<ImageBitmap?>(initialValue = null, picture, side) {
                value = projectStill(context, picture.uri, picture.atMs, side)?.asImageBitmap()
            }
            Plate(fallback = fallback, picture = still, modifier = modifier)
        }
        ProjectPicture.None -> Plate(fallback = fallback, picture = null, modifier = modifier)
    }
}

@Composable
private fun Plate(fallback: ImageVector, picture: ImageBitmap?, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (picture == null) {
            Icon(
                imageVector = fallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxSize(0.45f),
            )
        } else {
            Image(bitmap = picture, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The largest a project's picture is drawn; stills are read no larger. */
private val THUMBNAIL_SIDE = 56.dp

/** A few dozen small stills; what does not fit is read again when it is next shown. */
private val stills = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

/** Two files open at a time: a list of projects must not open a dozen videos at once. */
private val readers = Semaphore(2)

/**
 * The picture of the video at [uri] nearest [atMs] that a decoder can start from, no larger
 * than [sidePx] either way and in the video's own shape, or null when the file has gone or
 * cannot be read. The video is only read.
 */
suspend fun projectStill(context: Context, uri: String, atMs: Long, sidePx: Int): Bitmap? {
    val key = "$uri@$atMs/$sidePx"
    stills.get(key)?.let { return it }
    val still = readers.withPermit { withContext(Dispatchers.IO) { readStill(context, Uri.parse(uri), atMs, sidePx) } } ?: return null
    stills.put(key, still)
    return still
}

private fun readStill(context: Context, uri: Uri, atMs: Long, sidePx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val atUs = atMs.coerceAtLeast(0) * 1_000
        val read: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, sidePx, sidePx)
        } else {
            retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
        val frame = read ?: return null
        // Android 8.0 gives the frame at the file's size, and later versions may give it larger than asked.
        val longest = maxOf(frame.width, frame.height)
        if (longest <= sidePx) {
            frame
        } else {
            val width = (frame.width.toLong() * sidePx / longest).toInt().coerceAtLeast(1)
            val height = (frame.height.toLong() * sidePx / longest).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(frame, width, height, true).also { if (it !== frame) frame.recycle() }
        }
    } catch (_: RuntimeException) {
        // What the retriever throws for a file it cannot open or decode: a source that has gone, or one it cannot read.
        null
    } finally {
        try {
            retriever.release()
        } catch (_: IOException) {
            // Nothing to do: the picture, if there is one, is already read.
        }
    }
}
