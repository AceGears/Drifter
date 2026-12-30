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

/** The looks the music home carousel can take. [key] is what gets saved; never rename one. */
enum class CarouselStyle(val key: String, val label: String) {
    CENTERED_CLASSIC("centered_classic", "Centered Classic"),
    FLOATING("floating", "Floating Artwork"),
    PERSPECTIVE_3D("perspective_3d", "3D Perspective"),
    COVER_FLOW("cover_flow", "Cover Flow"),
    VERTICAL("vertical", "Vertical Carousel"),
    DIAGONAL("diagonal", "Diagonal Carousel"),
    ROTATING_VINYL("rotating_vinyl", "Rotating Vinyl"),
    HALF_VINYL("half_vinyl", "Half-Exposed Vinyl"),
    CYBERNETIC("cybernetic", "Cybernetic Display"),
    MINIMALIST("minimalist", "Minimalist Artwork"),
    ;

    companion object {
        fun fromKey(key: String?): CarouselStyle = entries.firstOrNull { it.key == key } ?: CENTERED_CLASSIC
    }
}

/** Identifies a group of tracks that can be opened as a list. */
enum class CollectionKind { ALBUM, ARTIST, GENRE, FOLDER, PLAYLIST }

data class CollectionRef(val kind: CollectionKind, val key: String, val title: String)

/** One video file listed by MediaStore. [width] and [height] are 0 when the system does not know them. */
data class Video(
    val id: Long,
    val uri: String,
    val title: String,
    val fileName: String,
    val folderPath: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
)

/** What Drifter remembers about a video. It lives apart from the file and never changes it. */
data class VideoState(
    val videoId: Long,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val lastPlayedAtMs: Long = 0,
    val completed: Boolean = false,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
    /** A subtitle file the user chose for this video, as a document URI; empty when none. */
    val subtitleUri: String = "",
    /** How much later (negative: earlier) that file's subtitles are shown, in milliseconds. */
    val subtitleDelayMs: Long = 0,
)

/** A named list of videos in the order the user gave them, by video id. */
data class VideoPlaylist(val id: Long, val name: String, val videoIds: List<Long>)

data class VideoFolder(val path: String, val videoCount: Int) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
}

enum class VideoSort(val label: String) {
    NAME("Name"),
    DATE_ADDED("Date added"),
    DURATION("Duration"),
    RESOLUTION("Resolution"),
    SIZE("Size"),
}
