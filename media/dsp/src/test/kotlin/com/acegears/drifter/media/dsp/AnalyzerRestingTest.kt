package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the audio thread does while no visualizer is on screen (`skip`), and the limits on
 * effect settings read from storage.
 */
class AnalyzerRestingTest {
    private val rate = 48_000
    private val window = AudioAnalyzer.FFT_SIZE

    private fun tone(frames: Int): FloatArray = FloatArray(frames) { sin(2 * PI * 440.0 * it / rate).toFloat() }

    @Test fun skippedSoundIsNotAnalysedButTheClockKeepsTime() {
        val watched = AudioAnalyzer(rate, 1)
        val resting = AudioAnalyzer(rate, 1)
        val block = tone(window)
        repeat(9) {
            watched.feed(block, window, 0, 1f)
            resting.skip(window, 0, 1f)
        }
        assertEquals("a frame was analysed while nobody looked", 0L, resting.latestTimeNanos())
        // Somebody starts looking: the first frame is stamped as if every block had been analysed.
        watched.feed(block, window, 0, 1f)
        resting.feed(block, window, 0, 1f)
        assertTrue(resting.latestTimeNanos() > 0)
        assertEquals(watched.latestTimeNanos().toDouble(), resting.latestTimeNanos().toDouble(), 1e6)
    }

    @Test fun skippingThrowsAwayAHalfFilledWindow() {
        val analyzer = AudioAnalyzer(rate, 1)
        // Half a window of loud sound, then the visualizer leaves the screen and comes back.
        analyzer.feed(tone(window / 2), window / 2, 0, 1f)
        analyzer.skip(window * 4, 0, 1f)
        analyzer.feed(FloatArray(window), window, 0, 1f)
        val frame = AnalysisFrame()
        assertTrue(analyzer.read(analyzer.latestTimeNanos(), frame))
        // The frame holds only the silence that followed, none of the old half window.
        assertEquals(0f, frame.level, 0.001f)
        assertEquals(0f, frame.peak, 0.001f)
    }

    @Test fun skippingAtDoubleSpeedAdvancesTheClockHalfAsFar() {
        val normal = AudioAnalyzer(rate, 1).also { it.skip(rate / 2, 0, 1f) }
        val fast = AudioAnalyzer(rate, 1).also { it.skip(rate / 2, 0, 2f) }
        normal.feed(tone(window), window, 0, 1f)
        fast.feed(tone(window), window, 0, 2f)
        assertEquals(normal.latestTimeNanos() / 2.0, fast.latestTimeNanos().toDouble(), 1e6)
    }

    @Test fun effectSettingsOutOfRangeAreBroughtIntoRange() {
        val wild = EffectSettings(
            bandGainsDb = listOf(40f, -40f, 3f),
            preampDb = 99f,
            bassDb = -99f,
            trebleDb = 13f,
            balance = -3f,
            stereoWidth = 9f,
        ).normalized()
        val max = EqBands.MAX_GAIN_DB
        assertEquals(EqBands.COUNT, wild.bandGainsDb.size)
        assertEquals(listOf(max, -max, 3f), wild.bandGainsDb.take(3))
        assertTrue(wild.bandGainsDb.drop(3).all { it == 0f })
        assertEquals(max, wild.preampDb, 0f)
        assertEquals(-max, wild.bassDb, 0f)
        assertEquals(max, wild.trebleDb, 0f)
        assertEquals(-1f, wild.balance, 0f)
        assertEquals(2f, wild.stereoWidth, 0f)
        // Settings already in range are left exactly as they are.
        val tame = EffectSettings(enabled = true, preampDb = -3f, balance = 0.25f)
        assertEquals(tame, tame.normalized())
    }
}
