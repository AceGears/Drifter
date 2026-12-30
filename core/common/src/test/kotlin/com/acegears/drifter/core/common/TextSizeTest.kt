package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSizeTest {
    @Test
    fun thereAreFourSizesWithThePhonesOwnAmongThem() {
        assertEquals(listOf(0.85f, 1f, 1.15f, 1.3f), TextSize.STEPS)
        assertEquals(1f, TextSize.DEFAULT, 0f)
        assertTrue(TextSize.DEFAULT in TextSize.STEPS)
    }

    @Test
    fun whatWasSavedIsTakenToTheNearestSize() {
        assertEquals(0.85f, TextSize.nearest(0.9f), 0f)
        assertEquals(1f, TextSize.nearest(1.07f), 0f)
        assertEquals(1.15f, TextSize.nearest(1.08f), 0f)
        assertEquals(1.3f, TextSize.nearest(5f), 0f)
        assertEquals(0.85f, TextSize.nearest(0f), 0f)
        assertEquals(0.85f, TextSize.nearest(-3f), 0f)
        assertEquals(1f, TextSize.nearest(Float.NaN), 0f)
        for (step in TextSize.STEPS) assertEquals(step, TextSize.nearest(step), 0f)
    }

    @Test
    fun driftersSizeIsLaidOnTopOfThePhones() {
        assertEquals(1f, TextSize.applied(1f, 1f), 0.0001f)
        assertEquals(1.15f, TextSize.applied(1f, 1.15f), 0.0001f)
        assertEquals(1.69f, TextSize.applied(1.3f, 1.3f), 0.0001f)
        assertEquals(0.85f, TextSize.applied(1f, 0.85f), 0.0001f)
        assertEquals(1.7f, TextSize.applied(2f, 0.85f), 0.0001f)
        // The phone's own size is left exactly as it is by the default.
        for (phone in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f, 2.5f)) assertEquals(phone, TextSize.applied(phone, TextSize.DEFAULT), 0f)
    }

    @Test
    fun togetherTheyNeverGoPastTwiceTheNormalSize() {
        // Twice is the largest Android offers, and the largest the screens were checked at.
        assertEquals(2f, TextSize.MAX_TOGETHER, 0f)
        assertEquals(2f, TextSize.applied(2f, 1.3f), 0f)
        assertEquals(2f, TextSize.applied(1.8f, 1.3f), 0f)
        assertEquals(2f, TextSize.applied(1.8f, 1.15f), 0f)
        for (phone in listOf(0.85f, 1f, 1.3f, 1.5f, 1.8f, 2f)) for (step in TextSize.STEPS) {
            assertTrue("$phone with $step", TextSize.applied(phone, step) <= 2f)
        }
        // A phone that is past it already is not made smaller by asking for larger, and not larger either.
        assertEquals(2.5f, TextSize.applied(2.5f, 1.3f), 0f)
        assertEquals(2.5f, TextSize.applied(2.5f, 1.15f), 0f)
        assertEquals(2.125f, TextSize.applied(2.5f, 0.85f), 0.0001f)
    }

    @Test
    fun textIsNotMadeTooSmallToRead() {
        assertEquals(0.7225f, TextSize.applied(0.85f, 0.85f), 0.0001f)
        assertEquals(0.7f, TextSize.applied(0.8f, 0.85f), 0f)
        // A phone set smaller than that keeps its own size.
        assertEquals(0.6f, TextSize.applied(0.6f, 0.85f), 0f)
        // Nonsense from the phone is taken as the normal size.
        assertEquals(1.15f, TextSize.applied(Float.NaN, 1.15f), 0.0001f)
        assertEquals(1.15f, TextSize.applied(0f, 1.15f), 0.0001f)
    }

    @Test
    fun eachSizeIsSaidInWords() {
        assertEquals("Smaller (85 %)", TextSize.inWords(0.85f))
        assertEquals("As the phone has it (100 %)", TextSize.inWords(1f))
        assertEquals("Larger (115 %)", TextSize.inWords(1.15f))
        assertEquals("Largest (130 %)", TextSize.inWords(1.3f))
        assertEquals("Largest (130 %)", TextSize.inWords(9f))
    }
}
