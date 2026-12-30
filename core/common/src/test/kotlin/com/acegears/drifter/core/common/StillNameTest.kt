package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class StillNameTest {

    @Test
    fun aStillIsNamedAfterItsVideoAndTheMomentToTheMillisecond() {
        assertEquals("Holiday at 0.00.000", FileNames.still("Holiday", 0))
        assertEquals("Holiday at 1.23.456", FileNames.still("Holiday", 83_456))
        assertEquals("Holiday at 1.01.23.456", FileNames.still("Holiday", 3_683_456))
        // Two frames next to each other get names of their own.
        assertEquals("Holiday at 0.01.034", FileNames.still("Holiday", 1_034))
        assertEquals("Holiday at 0.01.067", FileNames.still("Holiday", 1_067))
        // A moment before the start is the start.
        assertEquals("Holiday at 0.00.000", FileNames.still("Holiday", -5))
    }

    @Test
    fun theNameIsOneAFileMayHave() {
        assertEquals("What Why at 0.05.000", FileNames.still("What? Why: ", 5_000))
        assertEquals("Video at 0.05.000", FileNames.still("   ", 5_000))
        // A very long title is cut so that the moment is still in the name.
        val long = FileNames.still("x".repeat(300), 61_000)
        assertEquals(true, long.endsWith(" at 1.01.000"))
        assertEquals(true, long.length <= 100)
    }
}
