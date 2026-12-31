package com.acegears.drifter.core.common

/**
 * Where a picture for a track or an album is found, as one address.
 *
 * Android keeps one picture an album ([ofAlbum]). A track's own cover is in its file, and
 * the tracks of one album need not share one: a folder of songs without an album tag is one
 * album to Android. So a track's address is its album's **with the track named in it**
 * ([ofTrack]). Drifter's own loaders read the track ([trackId]) and take the cover from its
 * file, the album's picture ([albumOf]) only when the file has none. Everything else that is
 * handed the address (Android's notification, a car, Bluetooth) opens it as it stands, and
 * Android, which goes by the path alone, gives the album's picture as before.
 */
object TrackArtwork {
    private const val ALBUM_ART = "content://media/external/audio/albumart/"
    private const val TRACK = "?track="

    /** The address of an album's picture; none for an album without an id. */
    fun ofAlbum(albumId: Long): String = if (albumId > 0) ALBUM_ART + albumId else ""

    /** The address of a track's picture. Without a track it is the album's. */
    fun ofTrack(albumId: Long, trackId: Long): String =
        if (trackId > 0) ALBUM_ART + albumId.coerceAtLeast(0) + TRACK + trackId else ofAlbum(albumId)

    /** The track [address] names, or null when it is not a track's address. */
    fun trackId(address: String): Long? {
        if (!address.startsWith(ALBUM_ART)) return null
        val at = address.indexOf(TRACK)
        if (at < 0) return null
        return address.substring(at + TRACK.length).toLongOrNull()?.takeIf { it > 0 }
    }

    /**
     * The album's picture behind a track's address: none when the track has no album. Any
     * address that is not a track's comes back as it is.
     */
    fun albumOf(address: String): String {
        if (trackId(address) == null) return address
        val album = address.substring(ALBUM_ART.length, address.indexOf(TRACK)).toLongOrNull() ?: 0
        return ofAlbum(album)
    }
}
