package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private val start = 1_000_000L

    @Test
    fun aTimerEndsTheChosenMinutesAfterItWasSet() {
        val timer = SleepTimer.startingAt(start, 15)!!
        assertEquals(start + 15 * 60_000L, timer.endsAtMs)
        assertEquals(15 * 60_000L, timer.leftMs(start))
        assertFalse(timer.isOver(start + 15 * 60_000L - 1))
        assertTrue(timer.isOver(start + 15 * 60_000L))
        // After its end nothing is left, not less than nothing.
        assertEquals(0, timer.leftMs(start + 16 * 60_000L))
    }

    @Test
    fun noMinutesIsNoTimerAndManyAreHeldAtTheLongest() {
        assertNull(SleepTimer.startingAt(start, 0))
        assertNull(SleepTimer.startingAt(start, -5))
        assertEquals(start + SleepTimer.MAX_MINUTES * 60_000L, SleepTimer.startingAt(start, 10_000)!!.endsAtMs)
    }

    @Test
    fun whatIsLeftIsSaidInWholeMinutesRoundedUpThenInSeconds() {
        val timer = SleepTimer.startingAt(start, 90)!!
        assertEquals("Stops in 1 h 30 min", timer.inWords(start))
        assertEquals("Stops in 1 h 30 min", timer.inWords(start + 1))
        assertEquals("Stops in 1 h", timer.inWords(start + 30 * 60_000L))
        assertEquals("Stops in 12 min", timer.inWords(start + 78 * 60_000L))
        // A second into a minute still says that minute: it never says less than is left.
        assertEquals("Stops in 12 min", timer.inWords(start + 78 * 60_000L + 1_000))
        assertEquals("Stops in 11 min", timer.inWords(start + 79 * 60_000L))
        assertEquals("Stops in 1 min", timer.inWords(start + 89 * 60_000L))
        assertEquals("Stops in 59 s", timer.inWords(start + 89 * 60_000L + 1_000))
        assertEquals("Stops in 1 s", timer.inWords(start + 90 * 60_000L - 400))
        assertEquals("Stopping", timer.inWords(start + 90 * 60_000L))
    }

    @Test
    fun theChoicesOfferedAreInOrderAndWithinTheLongest() {
        assertEquals(SleepTimer.CHOICES_MINUTES.sorted(), SleepTimer.CHOICES_MINUTES)
        assertTrue(SleepTimer.CHOICES_MINUTES.all { it in 1..SleepTimer.MAX_MINUTES })
        assertEquals("15 minutes", SleepTimer.choiceInWords(15))
        assertEquals("1 hour", SleepTimer.choiceInWords(60))
        assertEquals("1 hour 30 minutes", SleepTimer.choiceInWords(90))
        assertEquals("2 hours", SleepTimer.choiceInWords(120))
    }
}
