package com.acegears.drifter.feature.videoeditor

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the editor needs to know about a video file before it can become a clip. */
class SourceInfo(val name: String, val durationMs: Long, val width: Int, val height: Int)

/**
 * Looks at the video files a project refers to: their name, length and picture size, whether
 * they can still be read, and small stills for the timeline. Files are only ever read.
 */
@Singleton
class VideoSources @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val stills = object : LruCache<String, Bitmap>(STILL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    // Reading a frame is slow and uses a decoder; two at a time is plenty for a timeline.
    private val frameReader = Dispatchers.IO.limitedParallelism(2)

    /** Name, length and picture size (as displayed, rotation applied); null when this is not a playable video. */
    suspend fun describe(uri: Uri): SourceInfo? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val hasPicture = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null
            if (duration <= 0 || !hasPicture) return@withContext null
            val rotated = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in listOf(90, 270)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            SourceInfo(nameOf(uri), duration, if (rotated) height else width, if (rotated) width else height)
        } catch (_: RuntimeException) {
            // MediaMetadataRetriever reports unreadable and unsupported files this way.
            null
        } finally {
            release(retriever)
        }
    }

    /**
     * How many pictures a second the file says it holds; 0 when it does not say or cannot be
     * read. It is the file's own figure for the whole of it: a video whose frames are not
     * evenly spaced (many phones record so) has no truer one. The file is only read.
     */
    suspend fun frameRate(uri: String): Float = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(uri), null)
            (0 until extractor.trackCount)
                .map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.let(::statedRate) ?: 0f
        } catch (_: IOException) {
            0f
        } catch (_: RuntimeException) {
            // An address that cannot be opened, access that was taken away, a file the extractor cannot read.
            0f
        } finally {
            extractor.release()
        }
    }

    private fun statedRate(format: MediaFormat): Float {
        if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return 0f
        // A whole number in most containers' formats, a fraction in some.
        return try {
            format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
        } catch (_: ClassCastException) {
            format.getFloat(MediaFormat.KEY_FRAME_RATE)
        }
    }

    suspend fun canRead(uri: String): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /** Keeps read access to a picked file after a restart, so its project can be reopened. Nothing is copied. */
    fun keepAccess(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Access lasts for this session only; the project will say the file is unavailable later.
        }
    }

    /** A small still of the frame nearest [atMs], no taller than [heightPx]; null when one cannot be made. Kept in memory only. */
    suspend fun still(uri: String, atMs: Long, heightPx: Int): Bitmap? {
        val key = "$uri@$atMs/$heightPx"
        stills.get(key)?.let { return it }
        val bitmap = withContext(frameReader) { readStill(Uri.parse(uri), atMs, heightPx) } ?: return null
        stills.put(key, bitmap)
        return bitmap
    }

    private fun readStill(uri: Uri, atMs: Long, heightPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val atUs = atMs * 1000
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, heightPx * 2, heightPx)
            } else {
                val frame = retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
                if (frame.height <= heightPx) {
                    frame
                } else {
                    val width = (frame.width.toLong() * heightPx / frame.height).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(frame, width, heightPx, true).also { if (it !== frame) frame.recycle() }
                }
            }
        } catch (_: RuntimeException) {
            null
        } finally {
            release(retriever)
        }
    }

    private fun nameOf(uri: Uri): String {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        return name ?: uri.lastPathSegment ?: "Video"
    }

    private fun release(retriever: MediaMetadataRetriever) {
        try {
            retriever.release()
        } catch (_: IOException) {
            // Nothing to do: the retriever is being thrown away.
        }
    }

    private companion object {
        const val STILL_CACHE_BYTES = 12 * 1024 * 1024
    }
}
