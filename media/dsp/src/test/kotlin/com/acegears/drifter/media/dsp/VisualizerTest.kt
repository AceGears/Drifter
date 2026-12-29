package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SAMPLE_RATE = 48_000
private const val SECOND = 1_000_000_000L

private fun sine(frequency: Double, frames: Int, amplitude: Float = 1f, channels: Int = 1): FloatArray {
    val out = FloatArray(frames * channels)
    for (i in 0 until frames) {
        val v = (amplitude * sin(2 * PI * frequency * i / SAMPLE_RATE)).toFloat()
        for (c in 0 until channels) out[i * channels + c] = v
    }
    return out
}

/** Feeds [samples] as one block at wall time 0 and returns the newest analysis frame. */
private fun analyse(samples: FloatArray, channels: Int = 1): AnalysisFrame {
    val analyzer = AudioAnalyzer(SAMPLE_RATE, channels)
    analyzer.feed(samples, samples.size / channels, 0, 1f)
    val frame = AnalysisFrame()
    assertTrue(analyzer.read(analyzer.latestTimeNanos(), frame))
    return frame
}

private fun loudestBand(frame: AnalysisFrame): Int = frame.bands.indices.maxByOrNull { frame.bands[it] }!!

class FftTest {
    @Test fun anImpulseHasEveryFrequencyEqually() {
        val fft = Fft(64)
        val re = FloatArray(64).also { it[0] = 1f }
        val im = FloatArray(64)
        fft.transform(re, im)
        for (k in 0 until 64) {
            assertEquals(1f, re[k], 1e-5f)
            assertEquals(0f, im[k], 1e-5f)
        }
    }

    @Test fun aSineLandsInItsOwnBin() {
        val size = 256
        val fft = Fft(size)
        val re = FloatArray(size) { sin(2 * PI * 10 * it / size).toFloat() }
        val im = FloatArray(size)
        fft.transform(re, im)
        val magnitude = FloatArray(size / 2) { kotlin.math.sqrt(re[it] * re[it] + im[it] * im[it]) }
        assertEquals(10, magnitude.indices.maxByOrNull { magnitude[it] })
        assertEquals(size / 2f, magnitude[10], 0.01f)
        assertTrue(magnitude.filterIndexed { index, _ -> index != 10 }.all { it < 0.01f })
    }
}

class AudioAnalyzerTest {
    @Test fun aFullScaleToneAtOneKilohertzFillsItsBandAndReadsAsItsLoudness() {
        val frame = analyse(sine(1_000.0, 4_096))
        val band = loudestBand(frame)
        assertTrue(1_000f >= AudioAnalyzer.bandLowHz(band) && 1_000f <= AudioAnalyzer.bandHighHz(band))
        assertTrue("band was ${frame.bands[band]}", frame.bands[band] > 0.92f)
        assertEquals(0.707f, frame.level, 0.02f)
        assertEquals(1f, frame.peak, 0.02f)
    }

    @Test fun aToneTwentyDecibelsQuieterIsAThirdLower() {
        val frame = analyse(sine(1_000.0, 4_096, amplitude = 0.1f))
        // The scale runs from -60 dB (0) to 0 dB (1), so -20 dB is two thirds.
        assertEquals(0.667f, frame.bands[loudestBand(frame)], 0.05f)
    }

    @Test fun silenceIsNothing() {
        val frame = analyse(FloatArray(4_096))
        assertTrue(frame.bands.all { it == 0f })
        assertEquals(0f, frame.level, 0f)
        assertEquals(0f, frame.bass, 0f)
        assertEquals(0f, frame.onset, 0f)
        assertTrue(frame.wave.all { it == 0f })
    }

    @Test fun bassAndTrebleAreToldApart() {
        val low = analyse(sine(80.0, 4_096))
        assertTrue("bass ${low.bass}", low.bass > 0.7f)
        assertTrue("treble ${low.treble}", low.treble < 0.2f)
        val high = analyse(sine(8_000.0, 4_096))
        assertTrue("treble ${high.treble}", high.treble > 0.8f)
        assertTrue("bass ${high.bass}", high.bass < 0.2f)
        val middle = analyse(sine(1_000.0, 4_096))
        assertTrue(middle.mid > 0.9f)
    }

    @Test fun stereoIsMixedToOneChannel() {
        val both = analyse(sine(1_000.0, 4_096, channels = 2), channels = 2)
        assertEquals(0.707f, both.level, 0.02f)
        // One channel only: half the amplitude once mixed.
        val leftOnly = sine(1_000.0, 4_096, channels = 2).also { for (i in 1 until it.size step 2) it[i] = 0f }
        assertEquals(0.354f, analyse(leftOnly, channels = 2).level, 0.02f)
    }

    @Test fun aSuddenSoundIsATransientAndASteadyOneIsNot() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        val frame = AnalysisFrame()
        analyzer.feed(FloatArray(AudioAnalyzer.FFT_SIZE), AudioAnalyzer.FFT_SIZE, 0, 1f)
        val tone = sine(440.0, AudioAnalyzer.FFT_SIZE * 2)
        analyzer.feed(tone, AudioAnalyzer.FFT_SIZE, 0, 1f)
        assertTrue(analyzer.read(analyzer.latestTimeNanos(), frame))
        assertTrue("onset ${frame.onset}", frame.onset > 0.2f)
        analyzer.feed(tone.copyOfRange(AudioAnalyzer.FFT_SIZE, tone.size), AudioAnalyzer.FFT_SIZE, 0, 1f)
        assertTrue(analyzer.read(analyzer.latestTimeNanos(), frame))
        assertTrue("onset ${frame.onset}", frame.onset < 0.05f)
    }

    @Test fun theWaveformFollowsTheSound() {
        val frame = analyse(sine(93.75, 4_096, amplitude = 0.5f))
        assertTrue(frame.wave.any { it > 0.4f })
        assertTrue(frame.wave.any { it < -0.4f })
        assertTrue(frame.wave.all { abs(it) <= 0.51f })
    }

    @Test fun framesAreStampedWithTheTimeTheyAreHeardNotTheTimeTheyArrive() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        val frame = AnalysisFrame()
        // One second of sound arrives all at once at time zero, as when a player fills its buffer.
        analyzer.feed(sine(440.0, SAMPLE_RATE), SAMPLE_RATE, 0, 1f)
        val frameNanos = AudioAnalyzer.FFT_SIZE * SECOND / SAMPLE_RATE
        // Nothing has been heard yet at time zero.
        assertFalse(analyzer.read(0, frame))
        assertTrue(analyzer.read(frameNanos, frame))
        assertEquals(frameNanos, frame.timeNanos)
        assertTrue(analyzer.read(SECOND / 2, frame))
        assertTrue(frame.timeNanos <= SECOND / 2 && SECOND / 2 - frame.timeNanos < frameNanos)
        // Long after the last sound was heard there is nothing to show.
        assertFalse(analyzer.read(3 * SECOND, frame))
    }

    @Test fun afterAPauseNewSoundIsHeardBehindWhatWasStillQueued() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        val frame = AnalysisFrame()
        // Half a second is queued at time zero; playback then stops for ten seconds.
        analyzer.feed(sine(440.0, SAMPLE_RATE / 2), SAMPLE_RATE / 2, 0, 1f)
        val before = analyzer.latestTimeNanos()
        analyzer.feed(sine(440.0, AudioAnalyzer.FFT_SIZE), AudioAnalyzer.FFT_SIZE, 10 * SECOND, 1f)
        val lead = analyzer.latestTimeNanos() - 10 * SECOND
        // The new sound waits behind the half second that was queued when playback stopped.
        assertTrue("lead $lead", lead > SECOND / 2 - SECOND / 20 && lead < SECOND / 2 + SECOND / 10)
        assertTrue(analyzer.latestTimeNanos() > before)
        assertTrue(analyzer.read(analyzer.latestTimeNanos(), frame))
    }

    @Test fun atDoubleSpeedTheSameSoundIsHeardInHalfTheTime() {
        val normal = AudioAnalyzer(SAMPLE_RATE, 1).also { it.feed(sine(440.0, SAMPLE_RATE), SAMPLE_RATE, 0, 1f) }
        val fast = AudioAnalyzer(SAMPLE_RATE, 1).also { it.feed(sine(440.0, SAMPLE_RATE), SAMPLE_RATE, 0, 2f) }
        assertEquals(normal.latestTimeNanos() / 2.0, fast.latestTimeNanos().toDouble(), 1e6)
    }

    /** A burst of [queuedBlocks] at time zero, then [steadyBlocks] arriving one block period apart; returns the last arrival time. */
    private fun play(analyzer: AudioAnalyzer, queuedBlocks: Int, steadyBlocks: Int, from: Long = 0): Long {
        val block = sine(440.0, AudioAnalyzer.FFT_SIZE)
        val period = AudioAnalyzer.FFT_SIZE * SECOND / SAMPLE_RATE
        var wall = from
        repeat(queuedBlocks) { analyzer.feed(block, AudioAnalyzer.FFT_SIZE, wall, 1f) }
        repeat(steadyBlocks) {
            wall += period
            analyzer.feed(block, AudioAnalyzer.FFT_SIZE, wall, 1f)
        }
        return wall
    }

    @Test fun aFlushBetweenTracksKeepsTheQueueThatIsStillPlaying() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        var wall = play(analyzer, queuedBlocks = 19, steadyBlocks = 20)
        val before = analyzer.latestTimeNanos() - wall
        assertTrue("queued $before", before > 350_000_000L)
        // The next track starts without a gap: processing is flushed but sound keeps arriving at the pace it plays.
        analyzer.reset()
        wall = play(analyzer, queuedBlocks = 0, steadyBlocks = 20, from = wall)
        val after = analyzer.latestTimeNanos() - wall
        assertEquals(before.toDouble(), after.toDouble(), 60_000_000.0)
    }

    @Test fun aFlushFollowedByARefillIsASeekAndStartsFromAnEmptyQueue() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        var wall = play(analyzer, queuedBlocks = 19, steadyBlocks = 20)
        analyzer.reset()
        // Half a second arrives at once, then sound keeps coming at the pace it plays.
        wall = play(analyzer, queuedBlocks = 24, steadyBlocks = 20, from = wall + SECOND / 100)
        val after = analyzer.latestTimeNanos() - wall
        assertTrue("queued $after", after > 450_000_000L && after < 600_000_000L)
    }

    @Test fun afterAResetTheClockStartsAgain() {
        val analyzer = AudioAnalyzer(SAMPLE_RATE, 1)
        analyzer.feed(sine(440.0, SAMPLE_RATE), SAMPLE_RATE, 0, 1f)
        analyzer.reset()
        analyzer.feed(sine(440.0, AudioAnalyzer.FFT_SIZE), AudioAnalyzer.FFT_SIZE, 100 * SECOND / 1000, 1f)
        // A seek empties the queue: the new sound is heard at once, not a second later.
        val heard = analyzer.latestTimeNanos() - 100 * SECOND / 1000
        assertTrue("heard after $heard", heard in 0..(SECOND / 20))
    }
}

class VisualizerSmootherTest {
    private val frame = 0.016f

    @Test fun barsRiseQuicklyAndFallSlowly() {
        val smoother = VisualizerSmoother(2)
        smoother.step(floatArrayOf(1f, 0f), frame, smoothing = 0f, sensitivity = 1f)
        assertTrue(smoother.values[0] > 0.7f)
        assertEquals(0f, smoother.values[1], 0f)
        val risen = smoother.values[0]
        smoother.step(floatArrayOf(0f, 0f), frame, smoothing = 0.5f, sensitivity = 1f)
        assertTrue(smoother.values[0] > risen * 0.85f)
        repeat(200) { smoother.step(floatArrayOf(0f, 0f), frame, smoothing = 0.5f, sensitivity = 1f) }
        assertTrue(smoother.values[0] < 0.01f)
    }

    @Test fun moreSmoothingMeansASlowerRise() {
        val quick = VisualizerSmoother(1).also { it.step(floatArrayOf(1f), frame, 0f, 1f) }
        val slow = VisualizerSmoother(1).also { it.step(floatArrayOf(1f), frame, 1f, 1f) }
        assertTrue(quick.values[0] > slow.values[0])
    }

    @Test fun sensitivityScalesTheInputAndTheResultStaysInRange() {
        val smoother = VisualizerSmoother(2)
        repeat(100) { smoother.step(floatArrayOf(0.3f, 0.9f), frame, 0f, 2f) }
        assertEquals(0.6f, smoother.values[0], 0.01f)
        assertEquals(1f, smoother.values[1], 0.01f)
    }

    @Test fun peaksHoldBeforeTheyFall() {
        val smoother = VisualizerSmoother(1)
        repeat(20) { smoother.step(floatArrayOf(1f), frame, 0f, 1f) }
        val top = smoother.peaks[0]
        assertTrue(top > 0.95f)
        // A quarter of a second later the bar has dropped but its peak mark is still up.
        repeat(15) { smoother.step(floatArrayOf(0f), frame, 0f, 1f) }
        assertTrue(smoother.values[0] < 0.2f)
        assertEquals(top, smoother.peaks[0], 0.001f)
        repeat(200) { smoother.step(floatArrayOf(0f), frame, 0f, 1f) }
        assertTrue(smoother.peaks[0] < 0.05f)
        assertTrue(smoother.peaks[0] >= smoother.values[0])
    }

    @Test fun withNothingToShowEverythingSettlesToZero() {
        val smoother = VisualizerSmoother(3)
        repeat(10) { smoother.step(floatArrayOf(1f, 1f, 1f), frame, 0.5f, 1f) }
        repeat(400) { smoother.step(null, frame, 0.5f, 1f) }
        assertTrue(smoother.values.all { it < 0.01f })
        assertTrue(smoother.isSettled())
    }
}

class VisualizerBarsTest {
    @Test fun bandsAreGroupedIntoTheNumberOfBarsAskedFor() {
        val bands = FloatArray(48) { it / 47f }
        val bars = FloatArray(16)
        VisualizerBars.resample(bands, bars, 16)
        // Each bar shows the strongest of its three bands.
        assertEquals(bands[2], bars[0], 1e-6f)
        assertEquals(bands[47], bars[15], 1e-6f)
        for (i in 1 until 16) assertTrue(bars[i] > bars[i - 1])
    }

    @Test fun moreBarsThanBandsRepeatsBandsRatherThanLeavingGaps() {
        val bands = floatArrayOf(0.2f, 0.8f)
        val bars = FloatArray(4)
        VisualizerBars.resample(bands, bars, 4)
        assertEquals(listOf(0.2f, 0.2f, 0.8f, 0.8f), bars.toList())
    }

    @Test fun aStyleIsFoundByItsSavedNameAndUnknownNamesAreOff() {
        assertEquals(VisualizerStyle.CIRCULAR, VisualizerStyle.fromKey("circular"))
        assertEquals(VisualizerStyle.OFF, VisualizerStyle.fromKey("no such style"))
        assertEquals(VisualizerStyle.entries.size, VisualizerStyle.entries.map { it.key }.distinct().size)
    }
}
