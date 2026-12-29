package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 48_000

private fun stereoSine(frequency: Double, frames: Int, amplitude: Float = 0.25f): FloatArray {
    val out = FloatArray(frames * 2)
    for (i in 0 until frames) {
        val v = (amplitude * sin(2 * PI * frequency * i / RATE)).toFloat()
        out[2 * i] = v
        out[2 * i + 1] = v
    }
    return out
}

/** RMS of one channel over the second half of the buffer, after filters have settled. */
private fun rms(samples: FloatArray, channel: Int): Double {
    val frames = samples.size / 2
    var sum = 0.0
    for (i in frames / 2 until frames) {
        val v = samples[2 * i + channel].toDouble()
        sum += v * v
    }
    return sqrt(sum / (frames - frames / 2))
}

private fun db(ratio: Double) = 20 * log10(ratio)

class BiquadDesignTest {
    @Test fun peakingFilterHasItsGainAtTheCentreAndNoneFarAway() {
        val c = BiquadDesign.peaking(RATE, 1_000.0, 6.0, 1.41)
        assertEquals(6.0, c.magnitudeDb(1_000.0, RATE), 0.01)
        assertEquals(0.0, c.magnitudeDb(30.0, RATE), 0.1)
        assertEquals(0.0, c.magnitudeDb(18_000.0, RATE), 0.2)
    }

    @Test fun shelvesReachTheirGainOnTheirSideOnly() {
        val low = BiquadDesign.lowShelf(RATE, 100.0, 9.0)
        assertEquals(9.0, low.magnitudeDb(20.0, RATE), 0.3)
        assertEquals(0.0, low.magnitudeDb(5_000.0, RATE), 0.1)
        val high = BiquadDesign.highShelf(RATE, 10_000.0, -9.0)
        assertEquals(-9.0, high.magnitudeDb(20_000.0, RATE), 0.5)
        assertEquals(0.0, high.magnitudeDb(200.0, RATE), 0.1)
    }

    @Test fun zeroGainIsTransparent() {
        val c = BiquadDesign.peaking(RATE, 1_000.0, 0.0, 1.41)
        for (f in listOf(50.0, 1_000.0, 10_000.0)) assertEquals(0.0, c.magnitudeDb(f, RATE), 1e-9)
    }
}

class EffectChainTest {
    private fun chain(settings: EffectSettings, channels: Int = 2) =
        EffectChain(RATE, channels).apply { configure(settings) }

    @Test fun disabledOrNeutralSettingsLeaveAudioUntouched() {
        val input = stereoSine(440.0, 2_000)
        val disabled = input.copyOf()
        chain(EffectSettings(enabled = false, preampDb = 6f)).process(disabled, 2_000)
        assertArrayEquals(input, disabled, 0f)
        val neutral = input.copyOf()
        chain(EffectSettings(enabled = true, limiter = false)).process(neutral, 2_000)
        assertArrayEquals(input, neutral, 0f)
    }

    @Test fun bandGainRaisesItsFrequencyAndLeavesOthers() {
        val gains = List(10) { if (it == 5) 6f else 0f } // 1 kHz band
        val boosted = stereoSine(1_000.0, 24_000)
        val reference = rms(boosted, 0)
        chain(EffectSettings(enabled = true, bandGainsDb = gains, limiter = false)).process(boosted, 24_000)
        assertEquals(6.0, db(rms(boosted, 0) / reference), 0.3)

        val other = stereoSine(60.0, 24_000)
        val otherReference = rms(other, 0)
        chain(EffectSettings(enabled = true, bandGainsDb = gains, limiter = false)).process(other, 24_000)
        assertEquals(0.0, db(rms(other, 0) / otherReference), 0.3)
    }

    @Test fun preampScalesByDecibels() {
        val samples = stereoSine(440.0, 4_000)
        val reference = rms(samples, 0)
        chain(EffectSettings(enabled = true, preampDb = -6f, limiter = false)).process(samples, 4_000)
        assertEquals(-6.0, db(rms(samples, 0) / reference), 0.05)
    }

    @Test fun balanceAttenuatesOnlyTheOppositeSide() {
        val samples = stereoSine(440.0, 4_000)
        val reference = rms(samples, 0)
        chain(EffectSettings(enabled = true, balance = -1f, limiter = false)).process(samples, 4_000)
        assertEquals(reference, rms(samples, 0), 1e-6)
        assertEquals(0.0, rms(samples, 1), 1e-9)
    }

    @Test fun monoAndZeroWidthMakeChannelsIdentical() {
        for (settings in listOf(
            EffectSettings(enabled = true, mono = true, limiter = false),
            EffectSettings(enabled = true, stereoWidth = 0f, limiter = false),
        )) {
            val samples = floatArrayOf(0.5f, -0.1f, 0.2f, 0.4f)
            chain(settings).process(samples, 2)
            assertEquals(0.2f, samples[0], 1e-6f)
            assertEquals(0.2f, samples[1], 1e-6f)
            assertEquals(0.3f, samples[2], 1e-6f)
            assertEquals(0.3f, samples[3], 1e-6f)
        }
    }

    @Test fun widthAboveOneWidensWithoutChangingTheCentre() {
        val samples = floatArrayOf(0.4f, 0.2f)
        chain(EffectSettings(enabled = true, stereoWidth = 2f, limiter = false)).process(samples, 1)
        assertEquals(0.5f, samples[0], 1e-6f)
        assertEquals(0.1f, samples[1], 1e-6f)
    }

    @Test fun limiterKeepsLoudSignalsBelowFullScaleAndQuietOnesExact() {
        val loud = floatArrayOf(4f, -4f, 1.2f, -0.95f)
        chain(EffectSettings(enabled = true, limiter = true)).process(loud, 2)
        assertTrue(loud.all { abs(it) < 1f })
        assertTrue(loud[0] > 0.9f && loud[1] < -0.9f)
        val quiet = floatArrayOf(0.5f, -0.3f)
        chain(EffectSettings(enabled = true, limiter = true)).process(quiet, 1)
        assertArrayEquals(floatArrayOf(0.5f, -0.3f), quiet, 0f)
    }

    @Test fun monoStreamsAreProcessedAndBandsAboveNyquistAreIgnored() {
        val chain = EffectChain(8_000, 1).apply {
            configure(EffectSettings(enabled = true, bandGainsDb = List(10) { 12f }, limiter = false))
        }
        val samples = FloatArray(800) { (0.1 * sin(2 * PI * 500.0 * it / 8_000)).toFloat() }
        chain.process(samples, 800)
        assertFalse(samples.any { it.isNaN() || it.isInfinite() })
        assertTrue(samples.any { abs(it) > 0.15f }) // the 500 Hz band did boost
    }

    @Test fun resetClearsFilterMemory() {
        val settings = EffectSettings(enabled = true, bassDb = 12f, limiter = false)
        val chain = chain(settings)
        chain.process(stereoSine(50.0, 500), 500)
        chain.reset()
        val silence = FloatArray(200)
        chain.process(silence, 100)
        assertTrue(silence.all { it == 0f })
    }
}

class EffectSettingsTest {
    @Test fun encodeAndDecodeRoundTrip() {
        val settings = EffectSettings(
            enabled = true,
            bandGainsDb = listOf(1f, -2f, 3.5f, 0f, 0f, 6f, -6f, 0f, 2f, 12f),
            preampDb = -3f, bassDb = 4f, trebleDb = -1.5f, balance = 0.25f,
            mono = true, stereoWidth = 1.5f, limiter = false,
        )
        assertEquals(settings, EffectSettings.decode(settings.encode()))
    }

    @Test fun decodeFallsBackToDefaultsAndClampsRanges() {
        assertEquals(EffectSettings(), EffectSettings.decode(""))
        assertEquals(EffectSettings(), EffectSettings.decode("nonsense;1;2"))
        val wild = EffectSettings(enabled = true, bandGainsDb = List(10) { 99f }, preampDb = -99f, balance = 5f, stereoWidth = 9f)
        val clamped = EffectSettings.decode(wild.encode())
        assertEquals(List(10) { 12f }, clamped.bandGainsDb)
        assertEquals(-12f, clamped.preampDb, 0f)
        assertEquals(1f, clamped.balance, 0f)
        assertEquals(2f, clamped.stereoWidth, 0f)
    }

    @Test fun presetsHaveTenBandsAndCustomPresetsRoundTrip() {
        assertTrue(EqPresets.builtIn.isNotEmpty())
        assertTrue(EqPresets.builtIn.all { it.gainsDb.size == EqBands.COUNT })
        assertEquals("Flat", EqPresets.builtIn.first().name)
        val custom = EqPreset("My room; v2", listOf(1f, 2f, 3f, 4f, 5f, -1f, -2f, -3f, -4f, -5f))
        assertEquals(custom, EqPreset.decode(custom.encode()))
        assertEquals(null, EqPreset.decode("broken"))
    }
}
