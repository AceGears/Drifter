package com.acegears.drifter.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Mirror of one MediaStore audio row. Rewritten freely by library scans, so nothing the user
 * created is stored here; favourites, play counts, hidden flags and playlists have their own
 * tables keyed by track id and survive a rescan.
 */
@Entity(
    tableName = "tracks",
    indices = [
        Index("album_id"),
        Index("artist"),
        Index("genre"),
        Index("folder_path"),
        Index("date_added"),
        Index("sort_title"),
    ],
)
data class TrackEntity(
    @PrimaryKey val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String,
    val genre: String,
    val composer: String,
    @ColumnInfo(name = "album_id") val albumId: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "track_number") val trackNumber: Int,
    @ColumnInfo(name = "disc_number") val discNumber: Int,
    val year: Int,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "folder_path") val folderPath: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "date_added") val dateAddedSec: Long,
    @ColumnInfo(name = "date_modified") val dateModifiedSec: Long,
    val bitrate: Int,
    @ColumnInfo(name = "sort_title") val sortTitle: String,
)

/**
 * What the user changed about how a track is shown; a null column is "as the file says".
 * Laid over the file's own details whenever the track's row in `tracks` is written, and
 * kept here so that a rescan never loses it. The file itself is never written.
 */
@Entity(tableName = "track_edits")
data class TrackEditEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    val title: String?,
    val artist: String?,
    @ColumnInfo(name = "album_artist") val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    @ColumnInfo(name = "track_number") val trackNumber: Int?,
)

/**
 * The name the user gave a whole album, by Android's album id. Laid over the album name of
 * every track of that album where track rows are written, like [TrackEditEntity].
 */
@Entity(tableName = "album_edits")
data class AlbumEditEntity(
    @PrimaryKey @ColumnInfo(name = "album_id") val albumId: Long,
    val title: String,
)

/**
 * A place in a track the listener asked to keep, with a name if one was given. Keyed by an
 * id of its own and found by the track's id, like the rest of what the user did: a rescan
 * or a file that is away for a while does not remove it.
 */
@Entity(tableName = "track_bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    val label: String,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "added_at") val addedAtMs: Long,
)

@Entity(tableName = "hidden_tracks")
data class HiddenTrackEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
)

@Entity(tableName = "play_stats")
data class PlayStatEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
    @ColumnInfo(name = "last_played_at") val lastPlayedAtMs: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAtMs: Long,
)

@Entity(tableName = "playlist_tracks", indices = [Index("playlist_id"), Index("track_id")])
data class PlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "track_id") val trackId: Long,
    val position: Int,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val term: String,
    @ColumnInfo(name = "used_at") val usedAtMs: Long,
)

/** Lyrics the user imported or wrote, or that were found inside the audio file. */
@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    val text: String,
    /** One of "embedded", "imported", "edited". */
    val source: String,
    /** The listener's timing correction for synchronised lyrics. */
    @ColumnInfo(name = "offset_ms") val offsetMs: Long,
)

// Query result shapes

data class StampRow(
    val id: Long,
    @ColumnInfo(name = "date_modified") val dateModifiedSec: Long,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
)

data class AlbumRow(val id: Long, val title: String, val artist: String, val trackCount: Int, val year: Int)

data class ArtistRow(val name: String, val albumCount: Int, val trackCount: Int)

data class NameCountRow(val name: String, val trackCount: Int)

data class PlaylistRow(val id: Long, val name: String, val createdAt: Long, val updatedAt: Long, val trackCount: Int)

/**
 * What the user did with a video: where they stopped, whether they finished it, favourite and
 * hidden flags, and a subtitle file they chose for it. Keyed by MediaStore video id; the
 * video list itself is read from MediaStore and not stored.
 */
@Entity(tableName = "video_state")
data class VideoStateEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: Long,
    @ColumnInfo(name = "position_ms") val positionMs: Long = 0,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0,
    @ColumnInfo(name = "last_played_at") val lastPlayedAtMs: Long = 0,
    val completed: Boolean = false,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
    @ColumnInfo(name = "subtitle_uri") val subtitleUri: String = "",
    /** How much later (or, negative, earlier) the chosen subtitle file is shown for this video. */
    @ColumnInfo(name = "subtitle_delay_ms", defaultValue = "0") val subtitleDelayMs: Long = 0,
)

/** A list of videos the user put together and named. Its videos are in `video_playlist_items`. */
@Entity(tableName = "video_playlists")
data class VideoPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAtMs: Long,
)

/**
 * One video's place in one playlist. Keyed by MediaStore video id, like `video_state`: a
 * video that is not on the phone for a while keeps its place.
 */
@Entity(tableName = "video_playlist_items", primaryKeys = ["playlist_id", "video_id"])
data class VideoPlaylistItemEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "video_id") val videoId: Long,
    val position: Int,
)

/**
 * One export: what was asked for (the project as it was at that moment, as text), where it
 * was to be saved, and how it ended. The request is kept so an export that was interrupted
 * or failed can be run again.
 */
@Entity(tableName = "exports")
data class ExportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** "VIDEO" or "AUDIO": which player opens the result. */
    val kind: String,
    @ColumnInfo(name = "project_json") val projectJson: String,
    /** A document the user chose to save into, or empty for Drifter's folder in Movies or Music. */
    @ColumnInfo(name = "destination_uri") val destinationUri: String,
    /** QUEUED, RUNNING, DONE, FAILED, CANCELLED or INTERRUPTED. */
    val status: String,
    val message: String = "",
    @ColumnInfo(name = "output_uri") val outputUri: String = "",
    @ColumnInfo(name = "output_name") val outputName: String = "",
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long = 0,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0,
    @ColumnInfo(name = "created_at") val createdAtMs: Long,
    @ColumnInfo(name = "finished_at") val finishedAtMs: Long = 0,
)
