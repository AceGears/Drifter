package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarksTest {
    private fun at(positionMs: Long, label: String = "", id: Long = positionMs, createdAtMs: Long = 0) =
        Bookmark(id = id, trackId = 7, positionMs = positionMs, label = label, createdAtMs = createdAtMs)

    @Test
    fun aNameIsTidiedAndKeptToItsLength() {
        assertEquals("", Bookmarks.tidyLabel("   "))
        assertEquals("The solo", Bookmarks.tidyLabel("  The   solo \n"))
        assertEquals(Bookmarks.LABEL_MAX, Bookmarks.tidyLabel("x".repeat(500)).length)
    }

    @Test
    fun aPlaceIsKeptInsideTheTrackWhenItsLengthIsKnown() {
        assertEquals(0, Bookmarks.place(-40, 180_000))
        assertEquals(61_500, Bookmarks.place(61_500, 180_000))
        assertEquals(180_000, Bookmarks.place(999_000, 180_000))
        // A track whose length the player does not know yet: the place as it is.
        assertEquals(999_000, Bookmarks.place(999_000, 0))
    }

    @Test
    fun aBookmarkIsCalledByItsNameOrByItsPlace() {
        assertEquals("The solo", Bookmarks.title(at(95_000, "The solo")))
        assertEquals("At 1:35", Bookmarks.title(at(95_000)))
        assertEquals("At 1:02:05", Bookmarks.title(at(3_725_000)))
        // What a screen reader is told names the place as well.
        assertEquals("The solo, at 1:35", Bookmarks.spoken(at(95_000, "The solo")))
        assertEquals("Bookmark at 1:35", Bookmarks.spoken(at(95_000)))
    }

    @Test
    fun theyAreListedInTheTracksOrderTheOlderFirstAtOnePlace() {
        val list = listOf(at(90_000, id = 1), at(5_000, id = 2), at(90_000, id = 3, createdAtMs = -5), at(40_000, id = 4))
        assertEquals(listOf(2L, 4L, 3L, 1L), Bookmarks.ordered(list).map { it.id })
    }

    @Test
    fun aSecondBookmarkAtTheSamePlaceIsRefusedWithItsReason() {
        val kept = listOf(at(30_000), at(95_000, "The solo"))
        assertNull(Bookmarks.refusal(kept, 60_000))
        assertNull(Bookmarks.refusal(emptyList(), 0))
        // Within a second of one that is there, either side.
        assertEquals("There is already a bookmark here: The solo.", Bookmarks.refusal(kept, 95_900))
        assertEquals("There is already a bookmark here: At 0:30.", Bookmarks.refusal(kept, 29_100))
        assertNull(Bookmarks.refusal(kept, 96_000))
    }

    @Test
    fun aTrackHoldsOnlySoManyBookmarks() {
        val full = (0 until Bookmarks.MAX_PER_TRACK).map { at(it * 5_000L) }
        assertEquals("A track can have ${Bookmarks.MAX_PER_TRACK} bookmarks. Remove one to add another.", Bookmarks.refusal(full, 999_999))
        assertNull(Bookmarks.refusal(full.drop(1), 999_999))
    }
}
