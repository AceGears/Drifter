package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Each change is "make sure the row exists, then update one group of columns", so setting a
 * favourite never wipes a saved position and the reverse. (No SQL UPSERT: Android 8–10 ship
 * an SQLite that lacks it.)
 */
@Dao
abstract class VideoStateDao {

    @Query("SELECT * FROM video_state")
    abstract fun observeAll(): Flow<List<VideoStateEntity>>

    @Query("SELECT * FROM video_state WHERE video_id = :videoId")
    abstract suspend fun find(videoId: Long): VideoStateEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfAbsent(state: VideoStateEntity)

    @Query(
        "UPDATE video_state SET position_ms = :positionMs, duration_ms = :durationMs, " +
            "last_played_at = :playedAtMs, completed = :completed WHERE video_id = :videoId",
    )
    protected abstract suspend fun updateProgress(videoId: Long, positionMs: Long, durationMs: Long, playedAtMs: Long, completed: Boolean)

    @Query("UPDATE video_state SET favorite = :favorite WHERE video_id = :videoId")
    protected abstract suspend fun updateFavorite(videoId: Long, favorite: Boolean)

    @Query("UPDATE video_state SET hidden = :hidden WHERE video_id = :videoId")
    protected abstract suspend fun updateHidden(videoId: Long, hidden: Boolean)

    @Query("UPDATE video_state SET subtitle_uri = :uri WHERE video_id = :videoId")
    protected abstract suspend fun updateSubtitle(videoId: Long, uri: String)

    @Query("UPDATE video_state SET subtitle_delay_ms = :delayMs WHERE video_id = :videoId")
    protected abstract suspend fun updateSubtitleDelay(videoId: Long, delayMs: Long)

    @Transaction
    open suspend fun setSubtitleDelay(videoId: Long, delayMs: Long) {
        insertIfAbsent(VideoStateEntity(videoId))
        updateSubtitleDelay(videoId, delayMs)
    }

    @Transaction
    open suspend fun saveProgress(videoId: Long, positionMs: Long, durationMs: Long, playedAtMs: Long, completed: Boolean) {
        insertIfAbsent(VideoStateEntity(videoId))
        updateProgress(videoId, positionMs, durationMs, playedAtMs, completed)
    }

    @Transaction
    open suspend fun setFavorite(videoId: Long, favorite: Boolean) {
        insertIfAbsent(VideoStateEntity(videoId))
        updateFavorite(videoId, favorite)
    }

    @Transaction
    open suspend fun setHidden(videoId: Long, hidden: Boolean) {
        insertIfAbsent(VideoStateEntity(videoId))
        updateHidden(videoId, hidden)
    }

    @Transaction
    open suspend fun setSubtitle(videoId: Long, uri: String) {
        insertIfAbsent(VideoStateEntity(videoId))
        updateSubtitle(videoId, uri)
    }

    /** Forgets positions, "recently played" and "completed". Favourites and hidden flags stay. */
    @Query("UPDATE video_state SET position_ms = 0, last_played_at = 0, completed = 0")
    abstract suspend fun clearWatchHistory()
}
