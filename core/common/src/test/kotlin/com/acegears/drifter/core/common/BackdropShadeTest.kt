package com.acegears.drifter.core.common

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropShadeTest {
    /** Background, primary text, secondary text and accent of each of the twelve themes, as in `ThemeCatalog`. */
    private val themes = listOf(
        intArrayOf(0x121315, 0xECEEF0, 0xA3A8AF, 0xD8C3A0), // Drifter Signature
        intArrayOf(0x000000, 0xF2F2F5, 0x9A9AA5, 0xB8A6FF), // Midnight AMOLED
        intArrayOf(0xFAFAF8, 0x17181A, 0x5C6066, 0x1F4FD8), // Pure Light
        intArrayOf(0x0B0D10, 0xE6EBF0, 0x94A0AC, 0x9FD3E6), // Obsidian
        intArrayOf(0x05080D, 0xDDF6FF, 0x7FA6B8, 0x00E5FF), // Cybernetic
        intArrayOf(0x0A1014, 0xE8F5F1, 0x9DB8B2, 0x6FE3B4), // Aurora
        intArrayOf(0x0D0607, 0xF7ECEC, 0xB79A9C, 0xFF4D63), // Crimson
        intArrayOf(0x04101C, 0xE3F2FF, 0x8FB3D1, 0x3FB6FF), // Oceanic
        intArrayOf(0x100A07, 0xFBEFE4, 0xC2A48E, 0xFF8A3D), // Ember
        intArrayOf(0x07071A, 0xEEEEFF, 0xA3A3D1, 0xC4B5FD), // Celestial
        intArrayOf(0x1C1611, 0xF3E7D3, 0xBFAE94, 0xD9A441), // Retro Vinyl
        intArrayOf(0x101012, 0xEFEFF1, 0xA1A1AA, 0xB4BAC4), // Adaptive Artwork
    )
    private val signature = themes[0]
    private val light = themes[2]

    private fun needed(theme: IntArray, picture: IntArray) = BackdropShade.needed(theme[0], theme[1], theme[2], theme[3], picture)

    private fun keeps(theme: IntArray, sample: Int, shade: Float) = BackdropShade.keeps(theme[0], theme[1], theme[2], theme[3], sample, shade)

    @Test
    fun shadedIsThePictureWithNoShadeAndTheBackgroundWithAllOfIt() {
        assertEquals(0x336699, BackdropShade.shaded(0x336699, 0x101010, 0f))
        assertEquals(0x101010, BackdropShade.shaded(0x336699, 0x101010, 1f))
        assertEquals(0x808080, BackdropShade.shaded(0xFFFFFF, 0x000000, 0.5f))
        // Channel by channel, each on its own.
        assertEquals(0x40BF00, BackdropShade.shaded(0x00FF00, 0xFF0000, 0.25f))
        // Out of range is held.
        assertEquals(0x336699, BackdropShade.shaded(0x336699, 0x101010, -1f))
        assertEquals(0x101010, BackdropShade.shaded(0x336699, 0x101010, 2f))
        assertEquals(0x101010, BackdropShade.shaded(0x336699, 0x101010, Float.NaN))
    }

    @Test
    fun aPictureLikeTheBackgroundOrNoPictureNeedsNoShade() {
        for (theme in themes) {
            assertEquals(0f, needed(theme, intArrayOf(theme[0], theme[0])), 0f)
            assertEquals(0f, needed(theme, IntArray(0)), 0f)
        }
    }

    @Test
    fun underLightTextABrightPictureNeedsMostOfTheShadeAndADarkOneNone() {
        val white = needed(signature, intArrayOf(0xFFFFFF))
        assertTrue("a white picture got $white", white in 0.6f..0.95f)
        assertEquals(0f, needed(signature, intArrayOf(0x000000)), 0f)
        val grey = needed(signature, intArrayOf(0x808080))
        assertTrue("a grey picture got $grey, a white one $white", grey > 0.1f && grey < white)
    }

    @Test
    fun underDarkTextItIsTheOtherWayRound() {
        val black = needed(light, intArrayOf(0x000000))
        assertTrue("a black picture got $black", black in 0.6f..0.95f)
        assertEquals(0f, needed(light, intArrayOf(0xFFFFFF)), 0f)
    }

    @Test
    fun thePicturesWorstPartDecides() {
        val dark = IntArray(500) { 0x0A0A0A }
        assertEquals(0f, needed(signature, dark), 0f)
        val withOneBrightSpot = dark.copyOf().also { it[317] = 0xFFFFFF }
        assertEquals(needed(signature, intArrayOf(0xFFFFFF)), needed(signature, withOneBrightSpot), 0f)
    }

    @Test
    fun atTheShadeNeededAndAtEveryDeeperOneEveryPartOfThePictureKeepsTheRule() {
        val random = Random(20261230)
        for ((index, theme) in themes.withIndex()) {
            repeat(6) { round ->
                // Pictures of every kind: any colours, mostly dark, mostly bright, one colour.
                val picture = IntArray(400) {
                    when (round) {
                        0 -> random.nextInt(0x1000000)
                        1 -> random.nextInt(0x40) * 0x010101
                        2 -> 0xFFFFFF - random.nextInt(0x40) * 0x010101
                        3 -> random.nextInt(0x100) shl 16
                        4 -> random.nextInt(0x100) shl 8
                        else -> random.nextInt(0x100)
                    }
                }
                val shade = needed(theme, picture)
                assertTrue("theme $index, picture $round: $shade", shade in 0f..1f)
                var deeper = shade
                while (deeper <= 1.001f) {
                    for (sample in picture) {
                        assertTrue("theme $index, picture $round, shade $shade: at $deeper a part ${sample.toString(16)} breaks the rule", keeps(theme, sample, deeper))
                    }
                    deeper += 0.01f
                }
                // And it is the smallest: two steps less (one is the allowance for rounding on the screen) breaks it somewhere.
                if (shade >= 0.03f) {
                    assertTrue("theme $index, picture $round: ${shade - 0.02f} would have done", picture.any { !keeps(theme, it, shade - 0.02f) })
                }
            }
        }
    }

    @Test
    fun everyThemeLeavesSomeOfAnyPictureToBeSeen() {
        for ((index, theme) in themes.withIndex()) {
            val worst = maxOf(needed(theme, intArrayOf(0xFFFFFF)), needed(theme, intArrayOf(0x000000)))
            assertTrue("theme $index hides its worst picture behind $worst", worst <= 0.95f)
        }
    }

    @Test
    fun theRuleIsFourAndAHalfForTextAndThreeForTheAccent() {
        assertEquals(4.5, BackdropShade.TEXT_CONTRAST, 0.0)
        assertEquals(3.0, BackdropShade.ACCENT_CONTRAST, 0.0)
        // Secondary text is what gives way first under a white picture; at the shade needed it has 4.5 or a little more.
        val shade = needed(signature, intArrayOf(0xFFFFFF))
        val behind = BackdropShade.shaded(0xFFFFFF, signature[0], shade)
        val ratio = DominantColor.contrast(signature[2], behind)
        assertTrue("secondary text over the shaded white: $ratio", ratio in 4.5..5.2)
    }

    @Test
    fun coloursThatFailOnThePlainBackgroundGetTheWholeShade() {
        // Text the colour of its background cannot be helped by any shade: the picture is not shown.
        assertEquals(1f, BackdropShade.needed(0x202020, 0x202020, 0x808080, 0xFFFFFF, intArrayOf(0x000000)), 0f)
    }
}
