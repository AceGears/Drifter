package com.acegears.drifter.media.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayFadeTest {
    @Test
    fun aLengthIsKeptToWhatIsOfferedInStepsOfATwentiethOfASecond() {
        assertEquals(0, PlayFade.tidy(-5))
        assertEquals(0, PlayFade.tidy(0))
        assertEquals(100, PlayFade.tidy(120))
        assertEquals(150, PlayFade.tidy(125))
        assertEquals(PlayFade.MAX_MS, PlayFade.tidy(5_000))
        // Off is off: a length too short to be a step is not rounded up into a fade.
        assertEquals(0, PlayFade.tidy(20))
    }

    @Test
    fun aWholeFadeGoesFromOneEndToTheOtherInItsLengthAndStaysThere() {
        assertEquals(1f, PlayFade.levelAt(1f, 0f, 0, 200), 0f)
        assertEquals(0.5f, PlayFade.levelAt(1f, 0f, 100, 200), 1e-6f)
        assertEquals(0f, PlayFade.levelAt(1f, 0f, 200, 200), 0f)
        assertEquals(0f, PlayFade.levelAt(1f, 0f, 5_000, 200), 0f)
        assertEquals(0.25f, PlayFade.levelAt(0f, 1f, 50, 200), 1e-6f)
        assertEquals(1f, PlayFade.levelAt(0f, 1f, 200, 200), 0f)
        // A clock that went backwards does not take it past where it began.
        assertEquals(1f, PlayFade.levelAt(1f, 0f, -30, 200), 0f)
    }

    @Test
    fun aFadeCaughtPartWayTakesOnlyItsShareOfTheLength() {
        // Half way down when Play is pressed: back up in half the time.
        assertEquals(100, PlayFade.spanMs(0.5f, 1f, 200))
        assertEquals(0.75f, PlayFade.levelAt(0.5f, 1f, 50, 200), 1e-6f)
        assertEquals(1f, PlayFade.levelAt(0.5f, 1f, 100, 200), 0f)
        assertEquals(200, PlayFade.spanMs(1f, 0f, 200))
        assertEquals(0, PlayFade.spanMs(0.3f, 0.3f, 200))
    }

    @Test
    fun withoutALengthOrWithNowhereToGoItIsThereAtOnce() {
        assertEquals(0f, PlayFade.levelAt(1f, 0f, 0, 0), 0f)
        assertEquals(1f, PlayFade.levelAt(0f, 1f, 0, 0), 0f)
        assertEquals(0.4f, PlayFade.levelAt(0.4f, 0.4f, 0, 300), 0f)
    }

    @Test
    fun theLoudnessFollowsTheLevelMoreGentlyNearSilence() {
        assertEquals(0f, PlayFade.gain(0f), 0f)
        assertEquals(1f, PlayFade.gain(1f), 0f)
        assertEquals(0.25f, PlayFade.gain(0.5f), 1e-6f)
        assertEquals(0f, PlayFade.gain(-0.2f), 0f)
        assertEquals(1f, PlayFade.gain(1.7f), 0f)
        var last = -1f
        for (step in 0..100) {
            val gain = PlayFade.gain(step / 100f)
            assertTrue("gain at $step", gain > last)
            last = gain
        }
    }

    @Test
    fun aFadeIsOnlyMadeWhereThereIsALengthAndSomethingToHear() {
        assertTrue(PlayFade.worthIt(200, volume = 1f, level = 1f))
        assertFalse(PlayFade.worthIt(0, volume = 1f, level = 1f))
        // The sleep timer has turned the volume down to nothing before it pauses.
        assertFalse(PlayFade.worthIt(200, volume = 0f, level = 1f))
        assertFalse(PlayFade.worthIt(200, volume = 1f, level = 0.05f))
        assertTrue(PlayFade.worthIt(200, volume = 0.5f, level = 1f))
    }

    @Test
    fun theLengthIsSaidInSeconds() {
        assertEquals("Off", PlayFade.inWords(0))
        assertEquals("0.05 seconds", PlayFade.inWords(50))
        assertEquals("0.2 seconds", PlayFade.inWords(200))
        assertEquals("0.75 seconds", PlayFade.inWords(750))
        assertEquals("1 second", PlayFade.inWords(1_000))
    }
}
