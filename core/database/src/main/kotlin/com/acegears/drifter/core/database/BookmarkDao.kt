package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BookmarkDao {

    @Query("SELECT * FROM track_bookmarks WHERE track_id = :trackId ORDER BY position_ms ASC, created_at ASC, id ASC")
    abstract fun observe(trackId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM track_bookmarks WHERE track_id = :trackId ORDER BY position_ms ASC, created_at ASC, id ASC")
    abstract suspend fun of(trackId: Long): List<BookmarkEntity>

    @Insert
    abstract suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("UPDATE track_bookmarks SET label = :label WHERE id = :id")
    abstract suspend fun rename(id: Long, label: String)

    @Query("DELETE FROM track_bookmarks WHERE id = :id")
    abstract suspend fun delete(id: Long)
}
