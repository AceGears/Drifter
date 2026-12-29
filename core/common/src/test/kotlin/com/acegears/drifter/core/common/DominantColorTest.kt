package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DominantColorTest {
    private fun argb(rgb: Int, alpha: Int = 255) = (alpha shl 24) or rgb

    @Test fun singleColourImageGivesThatColour() {
        assertEquals(0xCC2030, DominantColor.pick(IntArray(100) { argb(0xCC2030) }))
    }

    @Test fun vividColourBeatsALargerGreyArea() {
        val pixels = IntArray(100) { if (it < 65) argb(0x808080) else argb(0x1E50E0) }
        val picked = DominantColor.pick(pixels)!!
        assertTrue("expected blue, got %06X".format(picked), (picked and 0xFF) > 0xC0 && (picked shr 16) < 0x40)
    }

    @Test fun transparentPixelsAreIgnored() {
        assertNull(DominantColor.pick(IntArray(50) { argb(0xFF0000, alpha = 10) }))
        assertNull(DominantColor.pick(IntArray(0)))
        assertEquals(0x00AA00, DominantColor.pick(IntArray(50) { if (it < 40) argb(0xFF0000, 0) else argb(0x00AA00) }))
    }

    @Test fun greyscaleImagesStillGiveAColour() {
        assertNotNull(DominantColor.pick(IntArray(64) { if (it % 2 == 0) argb(0x000000) else argb(0xFFFFFF) }))
    }

    @Test fun contrastMatchesKnownValues() {
        assertEquals(21.0, DominantColor.contrast(0x000000, 0xFFFFFF), 0.01)
        assertEquals(1.0, DominantColor.contrast(0x336699, 0x336699), 0.0001)
    }

    @Test fun readableOnLightensDarkColoursOnDarkBackgrounds() {
        val background = 0x101012
        val adjusted = DominantColor.readableOn(0x102060, background)
        assertTrue(DominantColor.contrast(adjusted, background) >= 4.5)
        assertTrue("stays bluish", (adjusted and 0xFF) > (adjusted shr 16))
        assertEquals(0xFFD060, DominantColor.readableOn(0xFFD060, background)) // already readable: unchanged
    }

    @Test fun readableOnDarkensLightColoursOnLightBackgrounds() {
        val background = 0xFAFAF8
        val adjusted = DominantColor.readableOn(0xFFE680, background)
        assertTrue(DominantColor.contrast(adjusted, background) >= 4.5)
    }
}
