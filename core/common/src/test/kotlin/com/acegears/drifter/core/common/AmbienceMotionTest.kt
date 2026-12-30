package com.acegears.drifter.core.common

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbienceMotionTest {

    @Test
    fun nothingIsEverDrawnStrongerThanTheRuleAllows() {
        assertTrue(AmbienceMotion.MAX_OPACITY > 0f && AmbienceMotion.MAX_OPACITY <= 0.16f)
        for (step in -5..15) {
            val strength = AmbienceMotion.strength(step / 10f)
            assertTrue("strength $strength", strength in 0f..1f)
        }
        assertEquals(0f, AmbienceMotion.strength(Float.NaN), 0f)
    }

    @Test
    fun whatIsScatteredIsScatteredOverTheWholeAreaAndTheSameEveryTime() {
        val xs = (0 until 60).map { AmbienceMotion.scatter(it, 1) }
        val ys = (0 until 60).map { AmbienceMotion.scatter(it, 2) }
        assertTrue(xs.all { it >= 0f && it < 1f } && ys.all { it >= 0f && it < 1f })
        // Each quarter of the area has some, and no two are at the same place.
        for (qx in 0..1) for (qy in 0..1) {
            assertTrue("quarter $qx,$qy", (0 until 60).any { (xs[it] >= 0.5f) == (qx == 1) && (ys[it] >= 0.5f) == (qy == 1) })
        }
        assertEquals(60, (0 until 60).map { xs[it] to ys[it] }.distinct().size)
        assertEquals(xs, (0 until 60).map { AmbienceMotion.scatter(it, 1) })
        // Another salt is another scattering.
        assertTrue((0 until 60).count { abs(xs[it] - ys[it]) > 0.01f } > 50)
    }

    @Test
    fun embersRiseSwayALittleAndFadeAsTheyGo() {
        for (index in 0 until AmbienceMotion.EMBERS) {
            var before = AmbienceMotion.emberHeight(index, 0f)
            var starts = 0
            for (step in 1..3_000) {
                val clock = step / 50f
                val height = AmbienceMotion.emberHeight(index, clock)
                assertTrue("height $height", height >= 0f && height < 1f)
                if (height < before) starts++ else assertTrue("a jump of ${height - before}", height - before < 0.02f)
                before = height
                val x = AmbienceMotion.emberX(index, clock)
                assertTrue("x $x", x in 0f..1f)
            }
            // A minute holds a few rises for every ember, none of them a blur.
            assertTrue("ember $index started $starts times in a minute", starts in 2..12)
        }
        // Bright near the ground, gone at the top.
        assertTrue(AmbienceMotion.emberGlow(0.1f) > 0.7f)
        assertEquals(0f, AmbienceMotion.emberGlow(1f), 1e-3f)
        assertEquals(0f, AmbienceMotion.emberGlow(0f), 1e-3f)
        // It sways: the same ember is not on one upright line.
        val sway = (0..200).map { AmbienceMotion.emberX(3, it / 10f) }
        assertTrue(sway.maxOrNull()!! - sway.minOrNull()!! > 0.01f)
        assertTrue(sway.maxOrNull()!! - sway.minOrNull()!! < 0.2f)
    }

    @Test
    fun starsStayWhereTheyAreAndTwinkleEachInItsOwnTime() {
        for (index in 0 until AmbienceMotion.STARS) {
            val values = (0..600).map { AmbienceMotion.starTwinkle(index, it / 20f) }
            assertTrue(values.all { it in 0f..1f })
            // Never out altogether, and it does change.
            assertTrue("star $index goes as low as ${values.minOrNull()}", values.minOrNull()!! >= 0.2f)
            assertTrue("star $index hardly changes", values.maxOrNull()!! - values.minOrNull()!! > 0.3f)
            for (i in 1 until values.size) assertTrue(abs(values[i] - values[i - 1]) < 0.2f)
        }
        // Not in step with each other.
        assertTrue(abs(AmbienceMotion.starTwinkle(0, 1f) - AmbienceMotion.starTwinkle(1, 1f)) > 0.001f)
    }

    @Test
    fun auroraBandsLieInTheUpperHalfAndDriftSlowly() {
        for (band in 0 until AmbienceMotion.AURORA_BANDS) {
            for (step in 0..100) {
                val y = AmbienceMotion.auroraLine(step / 100f, band, 12f)
                assertTrue("band $band at $y", y >= 0.05f && y <= 0.6f)
            }
            val now = AmbienceMotion.auroraLine(0.4f, band, 10f)
            val soon = AmbienceMotion.auroraLine(0.4f, band, 10.1f)
            val later = AmbienceMotion.auroraLine(0.4f, band, 25f)
            assertTrue("a tenth of a second moved it ${abs(soon - now)}", abs(soon - now) < 0.01f)
            assertTrue(abs(later - now) > 0.001f)
        }
        // The bands may cross here and there, but each hangs lower than the one before, taken across the whole width.
        val middles = (0 until AmbienceMotion.AURORA_BANDS).map { band -> (0..100).map { AmbienceMotion.auroraLine(it / 100f, band, 0f) }.average() }
        for (band in 1 until AmbienceMotion.AURORA_BANDS) assertTrue("bands at $middles", middles[band] - middles[band - 1] > 0.05)
    }

    @Test
    fun ripplesWidenFromTheirPlaceAndFadeAsTheyWiden() {
        for (index in 0 until AmbienceMotion.RIPPLES) {
            var before = AmbienceMotion.rippleSize(index, 0f)
            var starts = 0
            for (step in 1..3_000) {
                val size = AmbienceMotion.rippleSize(index, step / 50f)
                assertTrue(size >= 0f && size < 1f)
                if (size < before) starts++
                before = size
            }
            assertTrue("ripple $index began $starts times in a minute", starts in 3..20)
        }
        assertEquals(1f, AmbienceMotion.rippleFade(0f), 1e-3f)
        assertEquals(0f, AmbienceMotion.rippleFade(1f), 1e-3f)
        assertTrue(AmbienceMotion.rippleFade(0.5f) in 0.2f..0.8f)
    }

    @Test
    fun theScanLineGoesDownTheScreenAndComesAgain() {
        assertEquals(0f, AmbienceMotion.scanSweep(0f), 1e-6f)
        val period = AmbienceMotion.SCAN_SECONDS
        assertEquals(0.5f, AmbienceMotion.scanSweep(period / 2f), 1e-3f)
        assertTrue(AmbienceMotion.scanSweep(period * 0.999f) > 0.99f)
        assertEquals(AmbienceMotion.scanSweep(1f), AmbienceMotion.scanSweep(1f + period), 1e-3f)
        assertTrue((0..500).all { AmbienceMotion.scanSweep(it / 10f) in 0f..1f })
    }

    @Test
    fun grainHoldsStillForAMomentAndThenIsSomewhereElse() {
        val moment = 1f / AmbienceMotion.GRAIN_CHANGES_PER_SECOND
        // Within one moment it does not move; in the next it has.
        assertEquals(AmbienceMotion.grainX(5, moment * 10.1f), AmbienceMotion.grainX(5, moment * 10.9f), 0f)
        assertEquals(AmbienceMotion.grainY(5, moment * 10.1f), AmbienceMotion.grainY(5, moment * 10.9f), 0f)
        assertTrue(abs(AmbienceMotion.grainX(5, moment * 10.5f) - AmbienceMotion.grainX(5, moment * 11.5f)) > 1e-4f)
        val xs = (0 until AmbienceMotion.GRAINS).map { AmbienceMotion.grainX(it, 3f) }
        assertTrue(xs.all { it >= 0f && it < 1f })
        assertTrue(xs.maxOrNull()!! - xs.minOrNull()!! > 0.8f)
    }
}
