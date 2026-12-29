package com.acegears.drifter.core.common

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighContrastTest {
    private fun channel(random: Random, from: Int, until: Int) = random.nextInt(from, until)

    private fun colour(random: Random, from: Int, until: Int) =
        (channel(random, from, until) shl 16) or (channel(random, from, until) shl 8) or channel(random, from, until)

    private fun check(isDark: Boolean, surfaces: List<Int>, accents: List<Int>) {
        val made = HighContrast.of(isDark, surfaces[0], surfaces[1], surfaces[2], accents)
        val where = "dark=$isDark surfaces=${surfaces.map { it.toString(16) }} accents=${accents.map { it.toString(16) }} -> $made"
        assertEquals(if (isDark) 0xFFFFFF else 0x000000, made.text)
        for (surface in listOf(made.background, made.surface, made.surfaceRaised)) {
            assertTrue("text on a surface: $where", DominantColor.contrast(made.text, surface) >= 7.0)
            for (accent in made.accents) {
                assertTrue("an accent on a surface: $where", DominantColor.contrast(accent.accent, surface) >= 7.0)
            }
        }
        for (accent in made.accents) {
            assertTrue("text on an accent: $where", DominantColor.contrast(accent.onAccent, accent.accent) >= 7.0)
        }
        assertEquals(accents.size, made.accents.size)
    }

    @Test fun onAnyDarkThemeEverythingReadsAtSevenToOne() {
        val random = Random(1)
        repeat(300) {
            check(isDark = true, surfaces = List(3) { colour(random, 0, 120) }, accents = List(3) { colour(random, 0, 256) })
        }
    }

    @Test fun onAnyLightThemeEverythingReadsAtSevenToOne() {
        val random = Random(2)
        repeat(300) {
            check(isDark = false, surfaces = List(3) { colour(random, 150, 256) }, accents = List(3) { colour(random, 0, 256) })
        }
    }

    @Test fun whatAlreadyReadsWellIsLeftAsItIs() {
        val made = HighContrast.of(true, 0x000000, 0x0A0A0A, 0x141414, listOf(0xFFE066))
        assertEquals(0x000000, made.background)
        assertEquals(0x0A0A0A, made.surface)
        assertEquals(0x141414, made.surfaceRaised)
        assertEquals(0xFFE066, made.accents.single().accent)
        assertEquals(0x000000, made.accents.single().onAccent)
    }

    @Test fun aSurfaceTooCloseToTheTextIsMovedAwayFromIt() {
        // Mid-grey cannot carry white text at seven to one; it is darkened, not replaced by black.
        val made = HighContrast.of(true, 0x101010, 0x777777, 0x202020, emptyList())
        assertTrue(DominantColor.contrast(0xFFFFFF, made.surface) >= 7.0)
        assertTrue("it keeps some of itself: ${made.surface.toString(16)}", made.surface != 0x000000)
        assertEquals(0x101010, made.background)
    }

    @Test fun aThemeDescribedTheWrongWayRoundStillEndsUpReadable() {
        check(isDark = true, surfaces = listOf(0xFFFFFF, 0xF0F0F0, 0xE0E0E0), accents = listOf(0x3366FF))
        check(isDark = false, surfaces = listOf(0x000000, 0x101010, 0x202020), accents = listOf(0x3366FF))
    }
}
