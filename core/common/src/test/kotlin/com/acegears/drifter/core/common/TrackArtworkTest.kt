package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackArtworkTest {
    private val album12 = "content://media/external/audio/albumart/12"

    @Test
    fun anAlbumsPictureIsAndroidsOwnAddressForItAndAnAlbumWithoutAnIdHasNone() {
        assertEquals(album12, TrackArtwork.ofAlbum(12))
        assertEquals("", TrackArtwork.ofAlbum(0))
        assertEquals("", TrackArtwork.ofAlbum(-1))
    }

    @Test
    fun aTracksAddressIsItsAlbumsWithTheTrackNamedInIt() {
        val address = TrackArtwork.ofTrack(albumId = 12, trackId = 34)
        assertEquals("$album12?track=34", address)
        assertEquals(34L, TrackArtwork.trackId(address))
        assertEquals(album12, TrackArtwork.albumOf(address))
    }

    @Test
    fun twoTracksOfOneAlbumHaveTwoAddresses() {
        assertNotEquals(TrackArtwork.ofTrack(12, 34), TrackArtwork.ofTrack(12, 35))
        assertEquals(TrackArtwork.albumOf(TrackArtwork.ofTrack(12, 34)), TrackArtwork.albumOf(TrackArtwork.ofTrack(12, 35)))
    }

    @Test
    fun aTrackWithoutAnAlbumStillHasAnAddressOfItsOwnAndNoAlbumsPictureBehindIt() {
        val address = TrackArtwork.ofTrack(albumId = 0, trackId = 34)
        assertEquals(34L, TrackArtwork.trackId(address))
        assertEquals("", TrackArtwork.albumOf(address))
        assertEquals(address, TrackArtwork.ofTrack(albumId = -5, trackId = 34))
    }

    @Test
    fun withoutATrackItIsTheAlbumsAddress() {
        assertEquals(album12, TrackArtwork.ofTrack(albumId = 12, trackId = 0))
        assertEquals("", TrackArtwork.ofTrack(albumId = 0, trackId = 0))
    }

    @Test
    fun otherAddressesNameNoTrackAndAreLeftAsTheyAre() {
        for (other in listOf("", album12, "file:///pictures/a.png", "content://media/external/images/media/7?track=3",
            "$album12?track=", "$album12?track=x", "$album12?track=-4", "$album12?track=0", "$album12?other=3")) {
            assertNull(other, TrackArtwork.trackId(other))
            assertEquals(other, TrackArtwork.albumOf(other))
        }
    }
}
