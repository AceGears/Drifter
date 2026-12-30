package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Video playlists. A playlist's videos are always written as a whole list ([setVideos]), so
 * their places are 0, 1, 2 … without gaps whatever was added, taken out or moved.
 */
@Dao
abstract class VideoPlaylistDao {

    @Query("SELECT * FROM video_playlists ORDER BY name COLLATE NOCASE, id")
    abstract fun observePlaylists(): Flow<List<VideoPlaylistEntity>>

    @Query("SELECT * FROM video_playlist_items ORDER BY playlist_id, position")
    abstract fun observeItems(): Flow<List<VideoPlaylistItemEntity>>

    @Query("SELECT name FROM video_playlists ORDER BY name COLLATE NOCASE, id")
    abstract suspend fun names(): List<String>

    @Query("SELECT name FROM video_playlists WHERE id = :playlistId")
    abstract suspend fun name(playlistId: Long): String?

    @Query("SELECT video_id FROM video_playlist_items WHERE playlist_id = :playlistId ORDER BY position")
    abstract suspend fun videoIds(playlistId: Long): List<Long>

    @Insert
    abstract suspend fun insert(playlist: VideoPlaylistEntity): Long

    @Insert
    protected abstract suspend fun insertItems(rows: List<VideoPlaylistItemEntity>)

    @Query("UPDATE video_playlists SET name = :name, updated_at = :nowMs WHERE id = :playlistId")
    abstract suspend fun rename(playlistId: Long, name: String, nowMs: Long)

    @Query("UPDATE video_playlists SET updated_at = :nowMs WHERE id = :playlistId")
    protected abstract suspend fun touch(playlistId: Long, nowMs: Long)

    @Query("DELETE FROM video_playlist_items WHERE playlist_id = :playlistId")
    protected abstract suspend fun deleteItems(playlistId: Long)

    @Query("DELETE FROM video_playlists WHERE id = :playlistId")
    protected abstract suspend fun deletePlaylistRow(playlistId: Long)

    /** Makes [videoIds], in that order, the playlist's videos. */
    @Transaction
    open suspend fun setVideos(playlistId: Long, videoIds: List<Long>, nowMs: Long) {
        deleteItems(playlistId)
        insertItems(videoIds.distinct().mapIndexed { position, videoId -> VideoPlaylistItemEntity(playlistId, videoId, position) })
        touch(playlistId, nowMs)
    }

    /** Deletes the playlist and its list. Never touches a video or what is remembered about one. */
    @Transaction
    open suspend fun delete(playlistId: Long) {
        deleteItems(playlistId)
        deletePlaylistRow(playlistId)
    }
}
