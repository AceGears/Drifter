package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class VideoPlaylistsTest {

    @Test
    fun aNameIsTidiedAndAnEmptyOneIsNone() {
        assertEquals("Holiday 2026", VideoPlaylists.cleanName("  Holiday   2026 \n"))
        assertNull(VideoPlaylists.cleanName("   "))
        assertNull(VideoPlaylists.cleanName(""))
        assertEquals(VideoPlaylists.MAX_NAME, VideoPlaylists.cleanName("x".repeat(200))!!.length)
    }

    @Test
    fun aNameIsRefusedInWordsWhenEmptyOrTaken() {
        assertEquals("Give the playlist a name.", VideoPlaylists.nameProblem("  ", listOf("Trips")))
        assertEquals("There is already a playlist called Trips.", VideoPlaylists.nameProblem(" trips ", listOf("Trips", "Kids")))
        assertNull(VideoPlaylists.nameProblem("Trips 2", listOf("Trips")))
        // Renaming a playlist to the name it has (in other letters' case) is not a clash with itself.
        assertNull(VideoPlaylists.nameProblem("TRIPS", listOf("Trips", "Kids"), own = "Trips"))
        assertEquals("There is already a playlist called Kids.", VideoPlaylists.nameProblem("kids", listOf("Trips", "Kids"), own = "Trips"))
    }

    @Test
    fun aVideoIsAddedAtTheEndAndOnlyOnce() {
        assertEquals(listOf(4L, 9L, 2L), VideoPlaylists.add(listOf(4L, 9L), 2L))
        val already = listOf(4L, 9L)
        assertSame(already, VideoPlaylists.add(already, 9L))
    }

    @Test
    fun aVideoIsTakenOutAndTheRestKeepTheirOrder() {
        assertEquals(listOf(4L, 2L), VideoPlaylists.remove(listOf(4L, 9L, 2L), 9L))
        val without = listOf(4L, 2L)
        assertSame(without, VideoPlaylists.remove(without, 9L))
    }

    @Test
    fun aVideoMovesByPlacesAndStopsAtTheEnds() {
        val ids = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(2L, 1L, 3L, 4L), VideoPlaylists.move(ids, 2L, -1))
        assertEquals(listOf(1L, 3L, 2L, 4L), VideoPlaylists.move(ids, 2L, 1))
        assertEquals(listOf(1L, 3L, 4L, 2L), VideoPlaylists.move(ids, 2L, 9))
        assertSame(ids, VideoPlaylists.move(ids, 1L, -1))
        assertSame(ids, VideoPlaylists.move(ids, 4L, 1))
        assertSame(ids, VideoPlaylists.move(ids, 7L, 1))
        assertSame(ids, VideoPlaylists.move(ids, 2L, 0))
    }

    @Test
    fun theListIsShownInItsOrderWithoutWhatIsNotThere() {
        val known = mapOf(1L to "one", 2L to "two", 3L to "three")
        assertEquals(listOf("three", "one"), VideoPlaylists.inOrder(listOf(3L, 8L, 1L), known))
        assertEquals(emptyList<String>(), VideoPlaylists.inOrder(emptyList(), known))
    }

    @Test
    fun aPlaylistSaysHowManyVideosItHasAndHowManyAreNotThere() {
        assertEquals("No videos", VideoPlaylists.summary(total = 0, shown = 0))
        assertEquals("1 video", VideoPlaylists.summary(total = 1, shown = 1))
        assertEquals("3 videos", VideoPlaylists.summary(total = 3, shown = 3))
        assertEquals("3 videos, 1 not in the library now", VideoPlaylists.summary(total = 3, shown = 2))
        assertEquals("1 video, not in the library now", VideoPlaylists.summary(total = 1, shown = 0))
    }
}
