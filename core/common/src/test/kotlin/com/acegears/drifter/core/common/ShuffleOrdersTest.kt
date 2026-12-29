package com.acegears.drifter.core.common

import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleOrdersTest {
    @Test fun playNextPutsTheNewTrackStraightAfterTheCurrentOne() {
        // Five tracks play in the order 3, 0, 4, 1, 2; track 0 is playing. A sixth was
        // added at queue place 1 and the player dropped it somewhere at random.
        val afterInsert = intArrayOf(4, 1, 0, 5, 2, 3) // old 3,0,4,1,2 renumbered, new one is 1
        val fixed = ShuffleOrders.playNext(afterInsert, current = 0, firstNew = 1, count = 1)
        assertArrayEquals(intArrayOf(4, 0, 1, 5, 2, 3), fixed)
    }

    @Test fun severalNewTracksPlayNextInTheOrderTheyWereAdded() {
        val afterInsert = intArrayOf(3, 5, 0, 2, 4, 1) // new ones are 1, 2, 3; 0 is playing
        val fixed = ShuffleOrders.playNext(afterInsert, current = 0, firstNew = 1, count = 3)
        assertArrayEquals(intArrayOf(5, 0, 1, 2, 3, 4), fixed)
    }

    @Test fun playNextWhenTheCurrentTrackIsLastInTheOrder() {
        val fixed = ShuffleOrders.playNext(intArrayOf(2, 1, 0), current = 0, firstNew = 1, count = 1)
        assertArrayEquals(intArrayOf(2, 0, 1), fixed)
    }

    @Test fun tracksAddedToTheQueueAlwaysComeAfterTheCurrentOne() {
        repeat(200) { seed ->
            // Ten tracks, the last three new; track 6 is playing.
            val afterInsert = intArrayOf(9, 2, 7, 5, 6, 8, 0, 4, 1, 3)
            val fixed = ShuffleOrders.queueLater(afterInsert, current = 6, firstNew = 7, count = 3, random = Random(seed))
            assertEquals((0..9).toList(), fixed.sorted())
            val at = fixed.indexOf(6)
            for (new in 7..9) assertTrue("track $new must play after the current one (seed $seed)", fixed.indexOf(new) > at)
            // Nothing that was there before changes place relative to the others.
            assertEquals(listOf(2, 5, 6, 0, 4, 1, 3), fixed.filter { it < 7 })
        }
    }

    @Test fun tracksAddedToTheQueueAreSpreadNotStacked() {
        val places = HashSet<Int>()
        repeat(200) { seed ->
            val fixed = ShuffleOrders.queueLater(intArrayOf(4, 0, 1, 2, 3), current = 0, firstNew = 4, count = 1, random = Random(seed))
            places += fixed.indexOf(4)
        }
        // After the current track (place 0) there are four places it can take.
        assertEquals(setOf(1, 2, 3, 4), places)
    }

    @Test fun anOrderThatDoesNotFitIsLeftAlone() {
        val odd = intArrayOf(0, 1, 1)
        assertArrayEquals(odd, ShuffleOrders.playNext(odd, current = 0, firstNew = 1, count = 1))
        val short = intArrayOf(1, 0)
        assertArrayEquals(short, ShuffleOrders.playNext(short, current = 0, firstNew = 1, count = 3))
        assertArrayEquals(short, ShuffleOrders.queueLater(short, current = 5, firstNew = 1, count = 1, random = Random(1)))
        // The current track cannot be one of the new ones.
        assertArrayEquals(short, ShuffleOrders.playNext(short, current = 1, firstNew = 1, count = 1))
    }
}
