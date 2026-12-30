package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameStepTest {

    @Test
    fun aStepForwardLandsJustInsideTheNextFrame() {
        // Thirty frames a second: a frame is a thirtieth, 33⅓ ms. The place is rounded up so that it is in the frame.
        assertEquals(34, FrameStep.forward(0, 8_000, 30f))
        assertEquals(67, FrameStep.forward(34, 8_000, 30f))
        assertEquals(100, FrameStep.forward(67, 8_000, 30f))
        // From anywhere in a frame the next one is the same.
        assertEquals(134, FrameStep.forward(100, 8_000, 30f))
        assertEquals(134, FrameStep.forward(120, 8_000, 30f))
        assertEquals(134, FrameStep.forward(133, 8_000, 30f))
    }

    @Test
    fun aStepBackLandsInTheFrameBeforeAndStopsAtTheStart() {
        assertEquals(67, FrameStep.back(100, 30f))
        assertEquals(34, FrameStep.back(67, 30f))
        assertEquals(0, FrameStep.back(34, 30f))
        assertEquals(0, FrameStep.back(0, 30f))
        assertEquals(0, FrameStep.back(20, 30f))
        // Back and forward again is the same frame.
        assertEquals(FrameStep.forward(1_000, 8_000, 30f), FrameStep.forward(FrameStep.back(FrameStep.forward(1_000, 8_000, 30f), 30f), 8_000, 30f))
    }

    @Test
    fun steppingStopsAtTheLastFrame() {
        // Eight seconds at thirty a second: frames 0 to 239; the last begins at 7 966⅔ ms.
        assertEquals(7_967, FrameStep.forward(7_940, 8_000, 30f))
        assertEquals(7_967, FrameStep.forward(7_967, 8_000, 30f))
        assertEquals(7_967, FrameStep.forward(7_999, 8_000, 30f))
        assertEquals(7_967, FrameStep.forward(9_000, 8_000, 30f))
        // A length that is not known stops nothing.
        assertEquals(9_034, FrameStep.forward(9_000, 0, 30f))
    }

    @Test
    fun otherFrameRatesAndUnknownOnes() {
        assertEquals(42, FrameStep.forward(0, 10_000, 24f))
        assertEquals(17, FrameStep.forward(0, 10_000, 60f))
        assertEquals(34, FrameStep.forward(0, 10_000, 29.97f))
        // Not told, or told nonsense: taken as thirty a second.
        assertEquals(34, FrameStep.forward(0, 10_000, 0f))
        assertEquals(34, FrameStep.forward(0, 10_000, -5f))
        assertEquals(34, FrameStep.forward(0, 10_000, Float.NaN))
        // Held between one and 240 a second.
        assertEquals(5, FrameStep.forward(0, 10_000, 1_000f))
        assertEquals(1_000, FrameStep.forward(0, 10_000, 0.2f))
        assertEquals(30f, FrameStep.rate(0f), 0f)
        assertEquals(59.94f, FrameStep.rate(59.94f), 0f)
    }
}
