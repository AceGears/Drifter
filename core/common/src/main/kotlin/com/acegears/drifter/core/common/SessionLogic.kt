package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.RepeatMode

/**
 * What is playing, small enough to save on every change. Home-screen widgets draw from
 * this, so they can show the last track even when the player is not running.
 */
data class NowPlayingSnapshot(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val shuffle: Boolean,
    val repeatMode: RepeatMode,
) {
    /** How far through the track playback is, from 0 to 1. */
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** The same state, not playing: what is true after the player process has gone away. */
    fun paused(): NowPlayingSnapshot = copy(isPlaying = false)

    fun encode(): String = listOf(
        VERSION, trackId, clean(title), clean(artist), clean(album), clean(artworkUri),
        if (isPlaying) 1 else 0, positionMs, durationMs, if (shuffle) 1 else 0, repeatMode.name,
    ).joinToString(SEPARATOR.toString())

    companion object {
        private const val VERSION = "np1"

        // A control character that cannot occur in titles, so no escaping is needed.
        private const val SEPARATOR = '\u001F'

        private fun clean(text: String) = text.replace(SEPARATOR, ' ')

        fun decode(text: String): NowPlayingSnapshot? {
            val parts = text.split(SEPARATOR)
            if (parts.size != 11 || parts[0] != VERSION) return null
            return NowPlayingSnapshot(
                trackId = parts[1].toLongOrNull() ?: return null,
                title = parts[2],
                artist = parts[3],
                album = parts[4],
                artworkUri = parts[5],
                isPlaying = parts[6] == "1",
                positionMs = parts[7].toLongOrNull() ?: return null,
                durationMs = parts[8].toLongOrNull() ?: return null,
                shuffle = parts[9] == "1",
                repeatMode = RepeatMode.entries.firstOrNull { it.name == parts[10] } ?: return null,
            )
        }
    }
}

/** The top-level folders a car display or other media browser sees. */
enum class BrowseCategory(val title: String) {
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites"),
    RECENT("Recently played"),
}

sealed interface BrowseNode {
    data object Root : BrowseNode
    data class Category(val category: BrowseCategory) : BrowseNode
    data class Album(val id: Long) : BrowseNode
    data class Artist(val name: String) : BrowseNode
    data class Playlist(val id: Long) : BrowseNode
    data class Track(val id: Long) : BrowseNode
}

/** Media ids of the browse tree. A playable track's id is simply its library id. */
object BrowseIds {
    const val ROOT = "drifter_root"
    private const val CATEGORY = "cat:"
    private const val ALBUM = "album:"
    private const val ARTIST = "artist:"
    private const val PLAYLIST = "playlist:"

    fun category(category: BrowseCategory): String = CATEGORY + category.name.lowercase()
    fun album(id: Long): String = ALBUM + id
    fun artist(name: String): String = ARTIST + name
    fun playlist(id: Long): String = PLAYLIST + id

    fun parse(mediaId: String): BrowseNode? = when {
        mediaId == ROOT -> BrowseNode.Root
        mediaId.startsWith(CATEGORY) -> BrowseCategory.entries
            .firstOrNull { it.name.lowercase() == mediaId.substring(CATEGORY.length) }
            ?.let { BrowseNode.Category(it) }
        mediaId.startsWith(ALBUM) -> mediaId.substring(ALBUM.length).toLongOrNull()?.let { BrowseNode.Album(it) }
        mediaId.startsWith(ARTIST) -> BrowseNode.Artist(mediaId.substring(ARTIST.length))
        mediaId.startsWith(PLAYLIST) -> mediaId.substring(PLAYLIST.length).toLongOrNull()?.let { BrowseNode.Playlist(it) }
        else -> mediaId.toLongOrNull()?.takeIf { it >= 0 }?.let { BrowseNode.Track(it) }
    }
}
