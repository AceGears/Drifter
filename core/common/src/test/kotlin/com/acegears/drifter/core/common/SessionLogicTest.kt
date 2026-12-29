package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingSnapshotTest {
    private val snapshot = NowPlayingSnapshot(
        trackId = 42, title = "Blue; Sky | v2", artist = "ELO", album = "Out of the Blue",
        artworkUri = "content://media/external/audio/albumart/7", isPlaying = true,
        positionMs = 61_000, durationMs = 305_000, shuffle = true, repeatMode = RepeatMode.ONE,
    )

    @Test fun encodeAndDecodeRoundTrip() {
        assertEquals(snapshot, NowPlayingSnapshot.decode(snapshot.encode()))
        val bare = NowPlayingSnapshot(1, "", "", "", "", false, 0, 0, false, RepeatMode.OFF)
        assertEquals(bare, NowPlayingSnapshot.decode(bare.encode()))
    }

    @Test fun decodeRejectsAnythingElse() {
        assertNull(NowPlayingSnapshot.decode(""))
        assertNull(NowPlayingSnapshot.decode("np1"))
        assertNull(NowPlayingSnapshot.decode(snapshot.encode().replaceFirst("np1", "np9")))
        assertNull(NowPlayingSnapshot.decode(snapshot.encode().replaceFirst("42", "x")))
    }

    @Test fun progressIsAFractionAndSafeWithoutDuration() {
        assertEquals(0.2f, snapshot.progress, 0.0001f)
        assertEquals(0f, snapshot.copy(durationMs = 0).progress, 0f)
        assertEquals(1f, snapshot.copy(positionMs = 999_999).progress, 0f)
    }

    @Test fun pausedCopyKeepsEverythingElse() {
        assertEquals(snapshot.copy(isPlaying = false), snapshot.paused())
    }
}

class BrowseIdsTest {
    @Test fun idsRoundTrip() {
        assertEquals(BrowseNode.Root, BrowseIds.parse(BrowseIds.ROOT))
        for (category in BrowseCategory.entries) {
            assertEquals(BrowseNode.Category(category), BrowseIds.parse(BrowseIds.category(category)))
        }
        assertEquals(BrowseNode.Album(17), BrowseIds.parse(BrowseIds.album(17)))
        assertEquals(BrowseNode.Playlist(3), BrowseIds.parse(BrowseIds.playlist(3)))
        assertEquals(BrowseNode.Artist("AC/DC: Live"), BrowseIds.parse(BrowseIds.artist("AC/DC: Live")))
        assertEquals(BrowseNode.Artist(""), BrowseIds.parse(BrowseIds.artist("")))
    }

    @Test fun plainNumbersAreTracks() {
        assertEquals(BrowseNode.Track(123), BrowseIds.parse("123"))
    }

    @Test fun unknownIdsAreNull() {
        assertNull(BrowseIds.parse(""))
        assertNull(BrowseIds.parse("cat:nothing"))
        assertNull(BrowseIds.parse("album:x"))
        assertNull(BrowseIds.parse("-5"))
        assertNull(BrowseIds.parse("something else"))
    }
}
