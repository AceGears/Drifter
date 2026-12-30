package com.acegears.drifter.media.library

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.model.Video
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface StillResult {
    /** [where] is the folder as a user would name it; [inLibrary] is false where Android keeps it out of the gallery. */
    data class Saved(val uri: String, val name: String, val where: String, val width: Int, val height: Int, val inLibrary: Boolean) : StillResult

    data class Failed(val message: String) : StillResult
}

/**
 * Saves the picture a video shows at a moment as a new JPEG file. The picture is read from the
 * video file itself, at the file's own size and the right way up, not copied off the screen;
 * the video is only read. The new file goes to Pictures/Drifter (Android 10 and later, where
 * Android picks a free name if one is taken), or before that to Drifter's own folder on shared
 * storage. Nothing is overwritten.
 */
@Singleton
class VideoStills @Inject constructor(@param:ApplicationContext private val context: Context) {

    suspend fun save(video: Video, positionMs: Long): StillResult = withContext(Dispatchers.IO) {
        val picture = frame(video, positionMs)
            ?: return@withContext StillResult.Failed("The picture could not be read from the video at this moment.")
        try {
            val name = FileNames.still(video.title, positionMs)
            toPictures(picture, name)
        } finally {
            picture.recycle()
        }
    }

    private fun frame(video: Video, positionMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(video.uri))
            // The frame at the moment, not the nearest one a decoder can start from.
            retriever.getFrameAtTime(positionMs.coerceAtLeast(0) * 1_000, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            // What the retriever throws for a file it cannot open or decode.
            null
        } finally {
            try {
                retriever.release()
            } catch (_: IOException) {
                // Nothing to do: the picture, if there is one, is already read.
            }
        }
    }

    private fun toPictures(picture: Bitmap, name: String): StillResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return toOwnFolder(picture, name)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
            // Hidden from other apps until it is complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        var created: Uri? = null
        val failed = {
            // The half-written entry this save itself created is removed again.
            created?.let(::discard)
            StillResult.Failed("The picture could not be saved to $FOLDER. Check free storage.")
        }
        return try {
            val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: return StillResult.Failed("Android would not create the file in $FOLDER.")
            created = uri
            val stream = resolver.openOutputStream(uri) ?: throw IOException("No output stream")
            val written = stream.use { picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            if (!written) return failed()
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val saved = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: "$name.jpg"
            StillResult.Saved(uri.toString(), saved, FOLDER, picture.width, picture.height, inLibrary = true)
        } catch (_: IOException) {
            failed()
        } catch (_: SecurityException) {
            failed()
        } catch (_: IllegalArgumentException) {
            failed()
        } catch (_: IllegalStateException) {
            failed()
        }
    }

    private fun discard(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (_: SecurityException) {
            // The entry is this app's own and still pending; Android clears pending entries left behind.
        } catch (_: IllegalArgumentException) {
            // As above.
        }
    }

    /** Before Android 10 an app cannot add to Pictures without a storage permission, which Drifter does not ask for. */
    private fun toOwnFolder(picture: Bitmap, name: String): StillResult {
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: return StillResult.Failed("This phone's shared storage cannot be reached right now.")
        val file = File(folder, FileNames.unique(name, "jpg", folder.list().orEmpty().toSet()))
        return try {
            val written = file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            if (written) {
                StillResult.Saved(Uri.fromFile(file).toString(), file.name, "Drifter's own Pictures folder", picture.width, picture.height, inLibrary = false)
            } else {
                file.delete()
                StillResult.Failed("The picture could not be saved. Check free storage.")
            }
        } catch (_: IOException) {
            file.delete()
            StillResult.Failed("The picture could not be saved. Check free storage.")
        }
    }

    private companion object {
        const val MIME = "image/jpeg"
        const val QUALITY = 95
        val FOLDER: String = Environment.DIRECTORY_PICTURES + "/Drifter"
    }
}
