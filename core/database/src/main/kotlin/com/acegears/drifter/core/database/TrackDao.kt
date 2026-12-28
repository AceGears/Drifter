package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TrackDao {

    // Sync

    @Query("SELECT id, date_modified, size_bytes FROM tracks")
    abstract suspend fun stamps(): List<StampRow>

    @Query("SELECT id FROM tracks")
    abstract suspend fun allIds(): List<Long>

    @Upsert
    abstract suspend fun upsert(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM tracks")
    abstract fun observeCount(): Flow<Int>

    // Lists

    @Query("$VISIBLE ORDER BY t.sort_title, t.id")
    abstract fun observeVisible(): Flow<List<TrackEntity>>

    @Query("$VISIBLE ORDER BY t.sort_title, t.id")
    abstract suspend fun visible(): List<TrackEntity>

    @Query("$VISIBLE ORDER BY t.date_added DESC, t.id DESC LIMIT :limit")
    abstract fun observeRecentlyAdded(limit: Int): Flow<List<TrackEntity>>

    @Query(
        "SELECT t.* FROM tracks t INNER JOIN play_stats p ON p.track_id = t.id " +
            "WHERE p.last_played_at > 0 ORDER BY p.last_played_at DESC LIMIT :limit",
    )
    abstract fun observeRecentlyPlayed(limit: Int): Flow<List<TrackEntity>>

    @Query(
        "SELECT t.* FROM tracks t INNER JOIN play_stats p ON p.track_id = t.id " +
            "WHERE p.play_count > 0 ORDER BY p.play_count DESC, p.last_played_at DESC LIMIT :limit",
    )
    abstract fun observeMostPlayed(limit: Int): Flow<List<TrackEntity>>

    @Query("SELECT t.* FROM tracks t INNER JOIN favorites f ON f.track_id = t.id ORDER BY f.added_at DESC")
    abstract fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT t.* FROM tracks t INNER JOIN hidden_tracks h ON h.track_id = t.id ORDER BY t.sort_title")
    abstract fun observeHidden(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    abstract suspend fun byIds(ids: List<Long>): List<TrackEntity>

    // Groups

    @Query(
        "SELECT t.album_id AS id, MIN(t.album) AS title, " +
            "CASE WHEN MAX(t.album_artist) != '' THEN MAX(t.album_artist) ELSE MIN(t.artist) END AS artist, " +
            "COUNT(*) AS trackCount, MAX(t.year) AS year " +
            "FROM tracks t WHERE t.id NOT IN (SELECT track_id FROM hidden_tracks) " +
            "GROUP BY t.album_id ORDER BY MIN(t.album) COLLATE NOCASE",
    )
    abstract fun observeAlbums(): Flow<List<AlbumRow>>

    @Query(
        "SELECT t.artist AS name, COUNT(DISTINCT t.album_id) AS albumCount, COUNT(*) AS trackCount " +
            "FROM tracks t WHERE t.id NOT IN (SELECT track_id FROM hidden_tracks) " +
            "GROUP BY t.artist ORDER BY t.artist COLLATE NOCASE",
    )
    abstract fun observeArtists(): Flow<List<ArtistRow>>

    @Query(
        "SELECT t.genre AS name, COUNT(*) AS trackCount " +
            "FROM tracks t WHERE t.id NOT IN (SELECT track_id FROM hidden_tracks) AND t.genre != '' " +
            "GROUP BY t.genre ORDER BY t.genre COLLATE NOCASE",
    )
    abstract fun observeGenres(): Flow<List<NameCountRow>>

    @Query(
        "SELECT t.folder_path AS name, COUNT(*) AS trackCount " +
            "FROM tracks t WHERE t.id NOT IN (SELECT track_id FROM hidden_tracks) " +
            "GROUP BY t.folder_path ORDER BY t.folder_path COLLATE NOCASE",
    )
    abstract fun observeFolders(): Flow<List<NameCountRow>>

    // Group members

    @Query("$VISIBLE AND t.album_id = :albumId ORDER BY t.disc_number, t.track_number, t.sort_title")
    abstract fun observeAlbumTracks(albumId: Long): Flow<List<TrackEntity>>

    @Query("$VISIBLE AND t.artist = :artist ORDER BY t.album COLLATE NOCASE, t.disc_number, t.track_number, t.sort_title")
    abstract fun observeArtistTracks(artist: String): Flow<List<TrackEntity>>

    @Query("$VISIBLE AND t.genre = :genre ORDER BY t.sort_title")
    abstract fun observeGenreTracks(genre: String): Flow<List<TrackEntity>>

    @Query("$VISIBLE AND t.folder_path = :folderPath ORDER BY t.file_name COLLATE NOCASE")
    abstract fun observeFolderTracks(folderPath: String): Flow<List<TrackEntity>>

    // Search. [pattern] must already be escaped with '\' and wrapped in '%'.

    @Query(
        "$VISIBLE AND (t.title LIKE :pattern ESCAPE '\\' OR t.artist LIKE :pattern ESCAPE '\\' " +
            "OR t.album LIKE :pattern ESCAPE '\\' OR t.file_name LIKE :pattern ESCAPE '\\') " +
            "ORDER BY t.sort_title LIMIT 300",
    )
    abstract fun observeSearch(pattern: String): Flow<List<TrackEntity>>

    companion object {
        const val VISIBLE = "SELECT t.* FROM tracks t WHERE t.id NOT IN (SELECT track_id FROM hidden_tracks)"
    }
}
