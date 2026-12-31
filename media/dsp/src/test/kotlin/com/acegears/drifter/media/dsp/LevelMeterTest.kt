package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelMeterTest {
    private fun tone(frames: Int, left: Int, right: Int): ShortArray {
        val samples = ShortArray(frames * 2)
        for (frame in 0 until frames) {
            val wave = sin(2 * PI * 441.0 * frame / 44_100)
            samples[frame * 2] = (wave * left).toInt().toShort()
            samples[frame * 2 + 1] = (wave * right).toInt().toShort()
        }
        return samples
    }

    @Test fun aBlockIsMeasuredSideBySide() {
        // A hundred whole waves: the highest sample is the tone's height, the mean its height over the root of two.
        val level = LevelMeter.measure(tone(10_000, 16_000, 8_000), frames = 10_000, channels = 2)
        assertEquals(16_000 / 32_768f, level.peakLeft, 0.001f)
        assertEquals(8_000 / 32_768f, level.peakRight, 0.001f)
        assertEquals(16_000 / 32_768f / 1.41421f, level.rmsLeft, 0.002f)
        assertEquals(8_000 / 32_768f / 1.41421f, level.rmsRight, 0.002f)
        assertFalse(level.clipped)
        // In decibels: half of full scale is six below it.
        assertEquals(-6.2f, LevelMeter.db(level.peakLeft), 0.05f)
        assertEquals(-12.2f, LevelMeter.db(level.peakRight), 0.05f)
        assertEquals(-9.2f, LevelMeter.db(level.rmsLeft), 0.05f)
    }

    @Test fun oneChannelIsShownOnBothSidesAndOnlyTheFramesGivenAreCounted() {
        val mono = ShortArray(8) { if (it < 4) 16_384 else 32_767 }
        val level = LevelMeter.measure(mono, frames = 4, channels = 1)
        assertEquals(0.5f, level.peakLeft, 0.0001f)
        assertEquals(0.5f, level.peakRight, 0.0001f)
        assertEquals(0.5f, level.rmsLeft, 0.0001f)
        assertEquals(level.rmsLeft, level.rmsRight, 0f)
        // Nothing to measure is silence, not an error.
        assertEquals(Level.SILENT, LevelMeter.measure(mono, frames = 0, channels = 1))
        assertEquals(Level.SILENT, LevelMeter.measure(ShortArray(0), frames = 10, channels = 2))
    }

    @Test fun theLowestSampleCountsAsFullScaleToo() {
        val level = LevelMeter.measure(shortArrayOf(-32_768, 0, 100, 0), frames = 2, channels = 2)
        assertEquals(1f, level.peakLeft, 0f)
        assertEquals(0f, level.peakRight, 0f)
    }

    @Test fun threeSamplesInARowAtFullScaleAreClippingAndASinglePeakIsNot() {
        // A sound brought up to exactly full scale touches it once a wave: that is not clipping.
        val touching = shortArrayOf(0, 20_000, 32_767, 20_000, 0, -20_000, -32_768, -20_000)
        assertFalse(LevelMeter.measure(touching, frames = 8, channels = 1).clipped)
        // A wave whose top is cut off stays there.
        val cut = shortArrayOf(0, 30_000, 32_767, 32_767, 32_767, 30_000, 0, -30_000)
        assertTrue(LevelMeter.measure(cut, frames = 8, channels = 1).clipped)
        val cutBelow = shortArrayOf(0, -30_000, -32_768, -32_768, -32_768, -30_000)
        assertTrue(LevelMeter.measure(cutBelow, frames = 6, channels = 1).clipped)
        // In one channel of two: the run is counted along that channel, not across the pair.
        val rightOnly = shortArrayOf(0, 32_767, 0, 32_767, 0, 32_767, 0, 0)
        assertTrue(LevelMeter.measure(rightOnly, frames = 4, channels = 2).clipped)
        val oneEach = shortArrayOf(32_767, 32_767, 32_767, 0, 0, 0)
        assertFalse(LevelMeter.measure(oneEach, frames = 3, channels = 2).clipped)
    }

    @Test fun decibelsStopAtTheMetersFloorAndTheBarRunsFromTheFloorToFullScale() {
        assertEquals(0f, LevelMeter.db(1f), 0f)
        assertEquals(-20f, LevelMeter.db(0.1f), 0.001f)
        assertEquals(LevelMeter.FLOOR_DB, LevelMeter.db(0f), 0f)
        assertEquals(LevelMeter.FLOOR_DB, LevelMeter.db(0.000_01f), 0f)
        assertEquals(0f, LevelMeter.db(3f), 0f)
        assertEquals(1f, LevelMeter.fraction(1f), 0f)
        assertEquals(0f, LevelMeter.fraction(0f), 0f)
        assertEquals(0.5f, LevelMeter.fraction(LevelMeter.linear(LevelMeter.FLOOR_DB / 2)), 0.001f)
        assertEquals(0.9f, LevelMeter.fraction(LevelMeter.linear(-6f)), 0.001f)
    }

    @Test fun whatIsShownGoesUpAtOnceAndComesDownSlowly() {
        // Up: the measured level, whatever was shown.
        assertEquals(-3f, LevelMeter.settle(shownDb = -40f, measuredDb = -3f, elapsedMs = 20), 0f)
        // Down: twenty-four decibels a second and no further than what is measured.
        assertEquals(-4.2f, LevelMeter.settle(shownDb = -3f, measuredDb = -50f, elapsedMs = 50), 0.001f)
        assertEquals(-27f, LevelMeter.settle(shownDb = -3f, measuredDb = -50f, elapsedMs = 1_000), 0.001f)
        assertEquals(-50f, LevelMeter.settle(shownDb = -3f, measuredDb = -50f, elapsedMs = 5_000), 0f)
        assertEquals(LevelMeter.FLOOR_DB, LevelMeter.settle(shownDb = -3f, measuredDb = LevelMeter.FLOOR_DB, elapsedMs = 60_000), 0f)
        // A clock that stood still or went back changes nothing downwards.
        assertEquals(-3f, LevelMeter.settle(shownDb = -3f, measuredDb = -50f, elapsedMs = 0), 0f)
        assertEquals(-3f, LevelMeter.settle(shownDb = -3f, measuredDb = -50f, elapsedMs = -40), 0f)
    }

    @Test fun aLevelIsSaidInWords() {
        assertEquals("Peak -6.2 dB", LevelMeter.inWords(Level(0.488f, 0.244f, 0.3f, 0.2f, clipped = false)))
        assertEquals("Peak 0.0 dB", LevelMeter.inWords(Level(1f, 0.2f, 0.3f, 0.2f, clipped = false)))
        // The louder side is the one named.
        assertEquals("Peak -6.0 dB", LevelMeter.inWords(Level(0.1f, 0.5012f, 0.05f, 0.3f, clipped = false)))
        assertEquals("Silent", LevelMeter.inWords(Level.SILENT))
        assertEquals("Silent", LevelMeter.inWords(Level(0.000_1f, 0f, 0f, 0f, clipped = false)))
        // Clipping is said in words, not by colour alone, and before the figure.
        assertEquals("Clipping, peak 0.0 dB", LevelMeter.inWords(Level(1f, 1f, 0.8f, 0.8f, clipped = true)))
    }

    @Test fun clippingThatWasHeardIsStillSaidWhenTheSoundHasStopped() {
        assertEquals("Silent now. Clipping was heard", LevelMeter.inWords(Level.SILENT.copy(clipped = true)))
    }

    @Test fun aWholeReadingSettlesSideBySide() {
        val shown = Level(peakLeft = 0.5f, peakRight = 0.1f, rmsLeft = 0.3f, rmsRight = 0.05f, clipped = false)
        val measured = Level(peakLeft = 0.1f, peakRight = 0.8f, rmsLeft = 0.05f, rmsRight = 0.5f, clipped = false)
        val after = LevelMeter.settle(shown, measured, elapsedMs = 250)
        // Left got quieter: six decibels down in a quarter of a second, peak and mean alike.
        assertEquals(LevelMeter.db(0.5f) - 6f, LevelMeter.db(after.peakLeft), 0.01f)
        assertEquals(LevelMeter.db(0.3f) - 6f, LevelMeter.db(after.rmsLeft), 0.01f)
        // Right got louder: there at once.
        assertEquals(0.8f, after.peakRight, 0.0001f)
        assertEquals(0.5f, after.rmsRight, 0.0001f)
        assertFalse(after.clipped)
        // Clipping is the measured block's, not carried by the falling bars.
        assertTrue(LevelMeter.settle(shown, measured.copy(clipped = true), 250).clipped)
        assertFalse(LevelMeter.settle(shown.copy(clipped = true), measured, 250).clipped)
        // Down to silence in the end, exactly.
        assertEquals(Level.SILENT, LevelMeter.settle(shown, Level.SILENT, elapsedMs = 60_000))
    }

    @Test fun theBlockHeardNowIsFoundAmongThoseHandedOverAhead() {
        val line = LevelTimeline(capacity = 4)
        val quiet = Level(0.1f, 0.1f, 0.05f, 0.05f, clipped = false)
        val loud = Level(0.9f, 0.9f, 0.6f, 0.6f, clipped = false)
        // Nothing handed over yet.
        assertEquals(Level.SILENT, line.at(0))
        line.add(endFrame = 2_048, level = quiet)
        line.add(endFrame = 4_096, level = loud)
        // The sound card is still in the first block while the second is already written.
        assertEquals(quiet, line.at(0))
        assertEquals(quiet, line.at(2_047))
        assertEquals(loud, line.at(2_048))
        assertEquals(loud, line.at(4_095))
        // Past everything handed over: the last one, until more comes or it is cleared.
        assertEquals(loud, line.at(9_000))
        // More blocks than it holds: the oldest are forgotten, and a place before them gets the oldest kept.
        for (block in 3..8) line.add(endFrame = block * 2_048L, level = if (block % 2 == 0) loud else quiet)
        assertEquals(quiet, line.at(0))
        assertEquals(quiet, line.at(5 * 2_048L - 1))
        assertEquals(loud, line.at(5 * 2_048L))
        assertEquals(loud, line.at(8 * 2_048L - 1))
        line.clear()
        assertEquals(Level.SILENT, line.at(4_000))
    }

    @Test fun clippingOnceHeardIsRememberedUntilTheLineIsCleared() {
        val line = LevelTimeline(capacity = 4)
        val clean = Level(0.5f, 0.5f, 0.3f, 0.3f, clipped = false)
        val cut = Level(1f, 1f, 0.9f, 0.9f, clipped = true)
        line.add(2_048, clean)
        line.add(4_096, cut)
        line.add(6_144, clean)
        // Not yet heard: not yet said.
        assertFalse(line.at(100).clipped)
        assertTrue(line.at(3_000).clipped)
        // Heard a moment ago: still said, with the level of now.
        val later = line.at(5_000)
        assertTrue(later.clipped)
        assertTrue(abs(later.peakLeft - 0.5f) < 0.0001f)
        line.clear()
        line.add(2_048, clean)
        assertFalse(line.at(100).clipped)
    }
}
