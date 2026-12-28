package com.acegears.drifter.core.model

/**
 * One audio file in the device library. Unknown text fields are empty strings and unknown
 * numbers are 0, so the type has no nullable members and sorts predictably.
 */
data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val composer: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNumber: Int,
    val discNumber: Int,
    val year: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val folderPath: String,
    val fileName: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val bitrate: Int,
    val artworkUri: String,
)

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val trackCount: Int,
    val year: Int,
    val artworkUri: String,
)

data class Artist(val name: String, val albumCount: Int, val trackCount: Int)

data class Genre(val name: String, val trackCount: Int)

data class Folder(val path: String, val trackCount: Int) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
}

data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

enum class RepeatMode { OFF, ALL, ONE }

enum class TrackSort { TITLE, ARTIST, ALBUM, DATE_ADDED, DURATION }

/** The four primary modes, in bottom-bar order. */
enum class AppMode { MUSIC_PLAYER, MUSIC_EDITOR, VIDEO_PLAYER, VIDEO_EDITOR }

/** Identifies a group of tracks that can be opened as a list. */
enum class CollectionKind { ALBUM, ARTIST, GENRE, FOLDER, PLAYLIST }

data class CollectionRef(val kind: CollectionKind, val key: String, val title: String)
