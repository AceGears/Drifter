package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** The details of tracks the user edited: one row a track, replaced whole when edited again. */
@Dao
interface TrackEditDao {

    @Query("SELECT * FROM track_edits")
    suspend fun all(): List<TrackEditEntity>

    @Query("SELECT * FROM track_edits WHERE track_id = :trackId")
    suspend fun find(trackId: Long): TrackEditEntity?

    @Query("SELECT track_id FROM track_edits")
    fun observeIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(edit: TrackEditEntity)

    @Query("DELETE FROM track_edits WHERE track_id = :trackId")
    suspend fun delete(trackId: Long)
}
