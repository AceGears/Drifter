package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LyricsDao {

    @Query("SELECT * FROM lyrics WHERE track_id = :trackId")
    abstract fun observe(trackId: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE track_id = :trackId")
    abstract suspend fun find(trackId: Long): LyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(lyrics: LyricsEntity)

    /** Stores [lyrics] only if the track has none, so nothing the user wrote is replaced. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun putIfAbsent(lyrics: LyricsEntity)

    @Query("UPDATE lyrics SET offset_ms = :offsetMs WHERE track_id = :trackId")
    abstract suspend fun setOffset(trackId: Long, offsetMs: Long)

    @Query("DELETE FROM lyrics WHERE track_id = :trackId")
    abstract suspend fun delete(trackId: Long)
}
