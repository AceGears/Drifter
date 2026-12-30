package com.acegears.drifter.media.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.acegears.drifter.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the device's audio files from MediaStore. Files are never copied: a [Track] carries
 * the content URI of the original file.
 */
@Singleton
class MediaStoreAudioSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    val collectionUri: Uri
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    fun hasPermission(): Boolean =
        context.checkSelfPermission(REQUIRED_PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Returns every music file MediaStore knows about, or null when the library could not be
     * read (permission missing, provider failure). Null must never be treated as "empty".
     */
    suspend fun load(): List<Track>? = query("${MediaStore.Audio.Media.IS_MUSIC} != 0", null)

    /**
     * What Android's library says about one file now: the file's own details, with nothing of
     * Drifter's laid over them. Null when the file is not there or the library cannot be read.
     */
    suspend fun loadOne(trackId: Long): Track? =
        query("${MediaStore.Audio.Media._ID} = ?", arrayOf(trackId.toString()))?.firstOrNull()

    /** What Android's library says now about the files of one album; null when the library cannot be read. */
    suspend fun loadAlbum(albumId: Long): List<Track>? =
        query("${MediaStore.Audio.Media.ALBUM_ID} = ? AND ${MediaStore.Audio.Media.IS_MUSIC} != 0", arrayOf(albumId.toString()))

    private suspend fun query(selection: String, arguments: Array<String>?): List<Track>? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.COMPOSER)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(COLUMN_DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(COLUMN_RELATIVE_PATH)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(COLUMN_ALBUM_ARTIST)
                add(COLUMN_GENRE)
                add(COLUMN_BITRATE)
                add(COLUMN_DISC_NUMBER)
            }
        }.toTypedArray()
        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                arguments,
                null,
            )?.use { cursor -> readAll(cursor) }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            // A device whose provider rejects one of the columns.
            null
        }
    }

    private fun readAll(cursor: Cursor): List<Track> {
        val id = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
        val title = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
        val albumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
        val composer = cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER)
        val trackNo = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
        val year = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
        val duration = cursor.getColumnIndex(COLUMN_DURATION)
        val size = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val mime = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val data = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
        val displayName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        val added = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
        val modified = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
        val relativePath = cursor.getColumnIndex(COLUMN_RELATIVE_PATH)
        val albumArtist = cursor.getColumnIndex(COLUMN_ALBUM_ARTIST)
        val genre = cursor.getColumnIndex(COLUMN_GENRE)
        val bitrate = cursor.getColumnIndex(COLUMN_BITRATE)
        val disc = cursor.getColumnIndex(COLUMN_DISC_NUMBER)
        val storageRoot = Environment.getExternalStorageDirectory().path

        val tracks = ArrayList<Track>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            val trackId = cursor.long(id)
            val path = cursor.text(data)
            val fileName = cursor.text(displayName).ifEmpty { path.substringAfterLast('/') }
            val folder = when {
                path.contains('/') -> path.substringBeforeLast('/')
                else -> (storageRoot + "/" + cursor.text(relativePath)).trimEnd('/')
            }
            // Before Android 11 the TRACK column packs the disc number as thousands.
            val rawTrack = cursor.long(trackNo).toInt()
            val discFromColumn = cursor.text(disc).substringBefore('/').trim().toIntOrNull() ?: 0
            tracks += Track(
                id = trackId,
                uri = ContentUris.withAppendedId(collectionUri, trackId).toString(),
                title = cursor.text(title).ifBlank { fileName.substringBeforeLast('.') },
                artist = known(cursor.text(artist)),
                album = known(cursor.text(album)),
                albumArtist = known(cursor.text(albumArtist)),
                genre = known(cursor.text(genre)),
                composer = known(cursor.text(composer)),
                albumId = cursor.long(albumId),
                durationMs = cursor.long(duration),
                trackNumber = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack,
                discNumber = if (discFromColumn > 0) discFromColumn else rawTrack / 1000,
                year = cursor.long(year).toInt(),
                sizeBytes = cursor.long(size),
                mimeType = cursor.text(mime),
                folderPath = folder,
                fileName = fileName,
                dateAddedSec = cursor.long(added),
                dateModifiedSec = cursor.long(modified),
                bitrate = cursor.long(bitrate).toInt(),
                artworkUri = "",
            )
        }
        return tracks
    }

    private fun known(value: String): String = if (value == MediaStore.UNKNOWN_STRING) "" else value.trim()

    private fun Cursor.text(index: Int): String = if (index < 0 || isNull(index)) "" else getString(index).orEmpty()

    private fun Cursor.long(index: Int): Long = if (index < 0 || isNull(index)) 0L else getLong(index)

    companion object {
        val REQUIRED_PERMISSION: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

        // Column names spelled out because their SDK constants are newer than minSdk, although
        // the columns themselves exist (or are skipped by the version checks above).
        private const val COLUMN_DURATION = "duration"
        private const val COLUMN_RELATIVE_PATH = "relative_path"
        private const val COLUMN_ALBUM_ARTIST = "album_artist"
        private const val COLUMN_GENRE = "genre"
        private const val COLUMN_BITRATE = "bitrate"
        private const val COLUMN_DISC_NUMBER = "disc_number"
    }
}
