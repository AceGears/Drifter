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

class AccentColorsTest {
    private val backgrounds = listOf(0x000000, 0x101114, 0x14161A, 0x0B1220, 0x1A0F0F, 0x202225, 0xFFFFFF, 0xF6F4EE, 0xE9EDF2)

    @Test fun everyChosenAccentReadsOnEveryThemeBackgroundAndCarriesReadableText() {
        val wanted = ArrayList<Int>()
        for (hue in 0 until 360 step 10) wanted += AccentColors.fromHue(hue.toFloat())
        wanted += AccentColors.PRESETS
        wanted += listOf(0x000000, 0xFFFFFF, 0x808080, 0x3A3A3A, 0x0000FF, 0xFFFF00, 0x7F0000, 0x00FF00)
        for (background in backgrounds) {
            for (color in wanted) {
                val pair = AccentColors.derive(color, background)
                val label = "accent %06X on %06X became %06X".format(color, background, pair.accent)
                assertTrue(label, DominantColor.contrast(pair.accent, background) >= 4.5)
                assertTrue(label, DominantColor.contrast(pair.onAccent, pair.accent) >= 4.5)
            }
        }
    }

    @Test fun anAccentThatAlreadyReadsIsLeftAlone() {
        // A clear blue on black with dark text on it needs no change.
        val pair = AccentColors.derive(0x5AA9FF, 0x000000)
        assertEquals(0x5AA9FF, pair.accent)
        assertEquals(AccentColors.DARK_TEXT, pair.onAccent)
    }

    @Test fun huesGoRoundTheColourWheel() {
        val red = AccentColors.fromHue(0f)
        val green = AccentColors.fromHue(120f)
        val blue = AccentColors.fromHue(240f)
        assertTrue((red shr 16 and 0xFF) > (red shr 8 and 0xFF) && (red shr 16 and 0xFF) > (red and 0xFF))
        assertTrue((green shr 8 and 0xFF) > (green shr 16 and 0xFF) && (green shr 8 and 0xFF) > (green and 0xFF))
        assertTrue((blue and 0xFF) > (blue shr 16 and 0xFF) && (blue and 0xFF) > (blue shr 8 and 0xFF))
        assertEquals(AccentColors.fromHue(0f), AccentColors.fromHue(360f))
    }
}
