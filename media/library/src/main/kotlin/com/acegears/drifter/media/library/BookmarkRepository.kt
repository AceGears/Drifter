package com.acegears.drifter.media.library

import com.acegears.drifter.core.common.Bookmark
import com.acegears.drifter.core.common.Bookmarks
import com.acegears.drifter.core.database.BookmarkDao
import com.acegears.drifter.core.database.BookmarkEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Places in tracks the listener asked to keep. They are kept in Drifter's own database by
 * the track's id; the music files are never written to.
 */
@Singleton
class BookmarkRepository @Inject constructor(private val dao: BookmarkDao) {
    // One add at a time, so that two presses cannot both pass the same check.
    private val adding = Mutex()

    fun observe(trackId: Long): Flow<List<Bookmark>> = dao.observe(trackId).map { rows -> rows.map { it.toModel() } }

    /**
     * Keeps [positionMs] of the track, under [label] if one is given. Returns why not, in
     * words for the listener, when there is already a bookmark at that place or the track
     * has as many as it may; null when it was kept.
     */
    suspend fun add(trackId: Long, positionMs: Long, durationMs: Long, label: String): String? = adding.withLock {
        val place = Bookmarks.place(positionMs, durationMs)
        Bookmarks.refusal(dao.of(trackId).map { it.toModel() }, place)?.let { return@withLock it }
        dao.insert(BookmarkEntity(trackId = trackId, positionMs = place, label = Bookmarks.tidyLabel(label), createdAtMs = System.currentTimeMillis()))
        null
    }

    /** Gives a bookmark another name, tidied like a new one's; an empty name means it is called by its place again. */
    suspend fun rename(id: Long, label: String) = dao.rename(id, Bookmarks.tidyLabel(label))

    suspend fun remove(id: Long) = dao.delete(id)

    private fun BookmarkEntity.toModel() = Bookmark(id, trackId, positionMs, label, createdAtMs)
}
