package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class PlaylistDao {

    @Query(
        "SELECT p.id AS id, p.name AS name, p.created_at AS createdAt, p.updated_at AS updatedAt, " +
            "(SELECT COUNT(*) FROM playlist_tracks pt INNER JOIN tracks t ON t.id = pt.track_id " +
            "WHERE pt.playlist_id = p.id) AS trackCount " +
            "FROM playlists p ORDER BY p.name COLLATE NOCASE",
    )
    abstract fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query("SELECT name FROM playlists WHERE id = :playlistId")
    abstract suspend fun name(playlistId: Long): String?

    @Query(
        "SELECT t.* FROM playlist_tracks pt INNER JOIN tracks t ON t.id = pt.track_id " +
            "WHERE pt.playlist_id = :playlistId ORDER BY pt.position, pt.id",
    )
    abstract fun observeTracks(playlistId: Long): Flow<List<TrackEntity>>

    @Query(
        "SELECT t.* FROM playlist_tracks pt INNER JOIN tracks t ON t.id = pt.track_id " +
            "WHERE pt.playlist_id = :playlistId ORDER BY pt.position, pt.id",
    )
    abstract suspend fun tracks(playlistId: Long): List<TrackEntity>

    @Insert
    abstract suspend fun insert(playlist: PlaylistEntity): Long

    @Insert
    abstract suspend fun insertTracks(rows: List<PlaylistTrackEntity>)

    @Query("UPDATE playlists SET name = :name, updated_at = :nowMs WHERE id = :playlistId")
    abstract suspend fun rename(playlistId: Long, name: String, nowMs: Long)

    @Query("UPDATE playlists SET updated_at = :nowMs WHERE id = :playlistId")
    abstract suspend fun touch(playlistId: Long, nowMs: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlist_id = :playlistId")
    abstract suspend fun lastPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId AND track_id = :trackId")
    abstract suspend fun deleteTrackRows(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId")
    abstract suspend fun deleteAllTrackRows(playlistId: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    abstract suspend fun deletePlaylistRow(playlistId: Long)

    @Transaction
    open suspend fun appendTracks(playlistId: Long, trackIds: List<Long>, nowMs: Long) {
        if (trackIds.isEmpty()) return
        val start = lastPosition(playlistId) + 1
        insertTracks(
            trackIds.mapIndexed { offset, trackId ->
                PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = start + offset)
            },
        )
        touch(playlistId, nowMs)
    }

    @Transaction
    open suspend fun removeTrack(playlistId: Long, trackId: Long, nowMs: Long) {
        deleteTrackRows(playlistId, trackId)
        touch(playlistId, nowMs)
    }

    /** Deletes the playlist and its membership rows. Never touches the tracks themselves. */
    @Transaction
    open suspend fun delete(playlistId: Long) {
        deleteAllTrackRows(playlistId)
        deletePlaylistRow(playlistId)
    }
}
