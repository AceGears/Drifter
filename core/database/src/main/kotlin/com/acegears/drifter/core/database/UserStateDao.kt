package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Everything the user decided about tracks: favourites, hidden, play history, searches. */
@Dao
abstract class UserStateDao {

    // Favourites

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE track_id = :trackId")
    abstract suspend fun removeFavorite(trackId: Long)

    @Query("SELECT track_id FROM favorites")
    abstract fun observeFavoriteIds(): Flow<List<Long>>

    // Hidden

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun hide(hidden: HiddenTrackEntity)

    @Query("DELETE FROM hidden_tracks WHERE track_id = :trackId")
    abstract suspend fun unhide(trackId: Long)

    // Play history. Two plain statements instead of an UPSERT clause: Android 8–10 ship an
    // SQLite older than 3.24.

    @Query("INSERT OR IGNORE INTO play_stats (track_id, play_count, last_played_at) VALUES (:trackId, 0, 0)")
    abstract suspend fun ensureStatRow(trackId: Long)

    @Query("UPDATE play_stats SET last_played_at = :atMs WHERE track_id = :trackId")
    abstract suspend fun touchLastPlayed(trackId: Long, atMs: Long)

    @Query("UPDATE play_stats SET play_count = play_count + 1 WHERE track_id = :trackId")
    abstract suspend fun incrementPlayCount(trackId: Long)

    @Transaction
    open suspend fun markStarted(trackId: Long, atMs: Long) {
        ensureStatRow(trackId)
        touchLastPlayed(trackId, atMs)
    }

    @Transaction
    open suspend fun markCompleted(trackId: Long) {
        ensureStatRow(trackId)
        incrementPlayCount(trackId)
    }

    @Query("DELETE FROM play_stats")
    abstract suspend fun clearPlayHistory()

    // Search history

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun recordSearch(entry: SearchHistoryEntity)

    @Query("SELECT term FROM search_history ORDER BY used_at DESC LIMIT 12")
    abstract fun observeSearchHistory(): Flow<List<String>>

    @Query("DELETE FROM search_history")
    abstract suspend fun clearSearchHistory()
}
