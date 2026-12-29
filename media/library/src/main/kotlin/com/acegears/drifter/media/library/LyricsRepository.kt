package com.acegears.drifter.media.library

import android.content.Context
import android.net.Uri
import com.acegears.drifter.core.database.LyricsDao
import com.acegears.drifter.core.database.LyricsEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class LyricsSource(val key: String) {
    EMBEDDED("embedded"),
    IMPORTED("imported"),
    EDITED("edited"),
    ;

    companion object {
        fun fromKey(key: String): LyricsSource = entries.firstOrNull { it.key == key } ?: EDITED
    }
}

data class StoredLyrics(val trackId: Long, val text: String, val source: LyricsSource, val offsetMs: Long)

/**
 * Lyrics for tracks. They are kept in Drifter's own database; the audio files are never
 * written to.
 */
@Singleton
class LyricsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: LyricsDao,
) {
    fun observe(trackId: Long): Flow<StoredLyrics?> = dao.observe(trackId).map { row ->
        row?.let { StoredLyrics(it.trackId, it.text, LyricsSource.fromKey(it.source), it.offsetMs) }
    }

    /** Remembers lyrics found inside the file, unless the track already has some. */
    suspend fun storeEmbedded(trackId: Long, text: String) {
        if (trackId < 0 || text.isBlank()) return
        dao.putIfAbsent(LyricsEntity(trackId, text.take(MAX_CHARS), LyricsSource.EMBEDDED.key, 0))
    }

    /** Saves text the user typed or pasted. The timing correction is kept. */
    suspend fun saveEdited(trackId: Long, text: String) {
        if (trackId < 0) return
        if (text.isBlank()) {
            dao.delete(trackId)
            return
        }
        val offset = dao.find(trackId)?.offsetMs ?: 0
        dao.put(LyricsEntity(trackId, text.take(MAX_CHARS), LyricsSource.EDITED.key, offset))
    }

    /** Reads an .lrc or .txt document the user picked. Returns the number of characters stored. */
    @Throws(IOException::class)
    suspend fun importFrom(trackId: Long, document: Uri): Int = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(document)
            ?: throw IOException("Could not open the lyrics file")
        val bytes = stream.use { input ->
            val buffer = ByteArray(MAX_BYTES + 1)
            var read = 0
            while (read < buffer.size) {
                val count = input.read(buffer, read, buffer.size - read)
                if (count < 0) break
                read += count
            }
            if (read > MAX_BYTES) throw IOException("Lyrics file is larger than 1 MB")
            buffer.copyOf(read)
        }
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        if (text.isBlank()) throw IOException("The file has no text")
        dao.put(LyricsEntity(trackId, text.take(MAX_CHARS), LyricsSource.IMPORTED.key, 0))
        text.length
    }

    suspend fun setOffset(trackId: Long, offsetMs: Long) = dao.setOffset(trackId, offsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS))

    suspend fun delete(trackId: Long) = dao.delete(trackId)

    private companion object {
        const val MAX_BYTES = 1024 * 1024
        const val MAX_CHARS = 200_000
        const val MAX_OFFSET_MS = 60_000L
    }
}
