package com.acegears.drifter.media.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PublishResult {
    data class Saved(val uri: String, val name: String, val sizeBytes: Long) : PublishResult
    data class Failed(val message: String) : PublishResult
}

/**
 * Puts a finished export where the user can find it. It only ever creates a new file: either
 * the document the user made with the system's "save as" picker, or a new entry in Drifter's
 * folder under Movies or Music, where Android itself picks a free name if one is taken.
 */
class MediaOutput @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** True when Drifter can save into its own Movies/Music folder without the user choosing a place. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
    val hasDefaultLocation: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** "Movies/Drifter" or "Music/Drifter", for showing to the user. */
    fun defaultFolder(isVideo: Boolean): String =
        (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC) + "/" + FOLDER

    /** [mimeType] is the kind of file being saved, for example "video/mp4" or "audio/x-wav". */
    suspend fun publish(file: File, fileName: String, isVideo: Boolean, mimeType: String, destination: Uri?): PublishResult =
        withContext(Dispatchers.IO) {
            when {
                destination != null -> toDocument(file, destination, fileName)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> toMediaStore(file, fileName, isVideo, mimeType)
                else -> PublishResult.Failed("On this Android version, choose where to save the file.")
            }
        }

    private fun toDocument(file: File, destination: Uri, fallbackName: String): PublishResult = try {
        val resolver = context.contentResolver
        // "wt": the document was created empty for this export a moment ago; write it from the start.
        val stream = resolver.openOutputStream(destination, "wt")
        if (stream == null) {
            PublishResult.Failed("The place chosen for the file could not be opened.")
        } else {
            stream.use { out -> file.inputStream().use { it.copyTo(out, COPY_BUFFER) } }
            val name = resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: fallbackName
            PublishResult.Saved(destination.toString(), name, file.length())
        }
    } catch (_: IOException) {
        PublishResult.Failed("The file could not be written to the place chosen. Check free storage.")
    } catch (_: SecurityException) {
        PublishResult.Failed("Drifter no longer has access to the place chosen for the file.")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun toMediaStore(file: File, fileName: String, isVideo: Boolean, mimeType: String): PublishResult {
        val resolver = context.contentResolver
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, defaultFolder(isVideo))
            // Hidden from other apps until it is complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        var created: Uri? = null
        // On any failure: remove the half-written entry this export itself created, and say so.
        val failed = {
            created?.let(::discard)
            PublishResult.Failed("The file could not be saved to ${defaultFolder(isVideo)}. Check free storage.")
        }
        return try {
            val uri = resolver.insert(collection, values)
                ?: return PublishResult.Failed("Android would not create the file in ${defaultFolder(isVideo)}.")
            created = uri
            val stream = resolver.openOutputStream(uri) ?: throw IOException("No output stream")
            stream.use { out -> file.inputStream().use { it.copyTo(out, COPY_BUFFER) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) askForScan(uri, mimeType)
            val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: fileName
            PublishResult.Saved(uri.toString(), name, file.length())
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

    /**
     * Android 10 does not read a new file's length and picture size when it is published
     * (found by the emulator test: a saved video was listed as 0:00 long). Asking for a
     * scan fills them in a moment later. Android 11 and later scan on publishing.
     */
    @Suppress("DEPRECATION") // The path column is the only way to name the file to the scanner.
    private fun askForScan(uri: Uri, mimeType: String) {
        val path = try {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        // Without a path the file is saved all the same; only its listed length may be missing.
        if (!path.isNullOrEmpty()) MediaScannerConnection.scanFile(context, arrayOf(path), arrayOf(mimeType), null)
    }

    private fun discard(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (_: SecurityException) {
            // Android already took the entry away; there is nothing left to remove.
        } catch (_: IllegalArgumentException) {
            // The same: the entry no longer exists.
        }
    }

    private companion object {
        const val FOLDER = "Drifter"
        const val COPY_BUFFER = 256 * 1024
    }
}
