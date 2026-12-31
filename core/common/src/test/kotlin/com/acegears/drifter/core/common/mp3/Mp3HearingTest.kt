package com.acegears.drifter.core.common.mp3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3HearingTest {
    private val bands = Mp3Format.longBands(44_100)
    private val hearing = Mp3Hearing(44_100, bands, shape = 0.7)

    private var emphasis = false

    /** The factors as the stream would say them; [emphasis] says whether the format's own emphasis is on. */
    private fun factorsOf(lines: FloatArray, kept: Int = 576): IntArray = IntArray(21).also { emphasis = hearing.factors(lines, kept, it) }

    /** How much each band is amplified in all: its factor and, where it is on, the format's emphasis. */
    private fun amplified(lines: FloatArray, kept: Int = 576): IntArray {
        val factors = factorsOf(lines, kept)
        return IntArray(21) { factors[it] + if (emphasis) Mp3Hearing.EMPHASIS[it] else 0 }
    }

    @Test fun pitchIsCountedAsTheEarSpacesIt() {
        // The Bark scale: about one a hundred hertz at the bottom, 8.5 at 1 kHz, 24 at the top of hearing.
        assertEquals(1.0, Mp3Hearing.bark(100.0), 0.05)
        assertEquals(8.5, Mp3Hearing.bark(1_000.0), 0.1)
        assertEquals(22.4, Mp3Hearing.bark(10_000.0), 0.3)
        var last = -1.0
        for (hz in 50..20_000 step 50) {
            val now = Mp3Hearing.bark(hz.toDouble())
            assertTrue(now > last)
            last = now
        }
    }

    @Test fun theQuietestSoundHeardIsLowestWhereTheEarIsKeenest() {
        // In decibels of sound pressure: a few at 1 kHz, below nothing round 3.5 kHz, high at both ends.
        assertTrue(Mp3Hearing.quietDb(1_000.0) in 2.0..5.0)
        assertTrue(Mp3Hearing.quietDb(3_500.0) < 0.0)
        assertTrue(Mp3Hearing.quietDb(100.0) > 20.0)
        assertTrue(Mp3Hearing.quietDb(16_000.0) > 50.0)
        val keenest = (100..16_000 step 100).minByOrNull { Mp3Hearing.quietDb(it.toDouble()) }!!
        assertTrue("keenest at $keenest Hz", keenest in 3_000..4_000)
    }

    @Test fun nothingAsksForNothing() {
        assertTrue(factorsOf(FloatArray(576)).all { it == 0 })
    }

    @Test fun aSoundThatFallsAwayUpwardsIsSaidMoreExactlyUpThere() {
        // Loud at the bottom, 6 dB less with every doubling of pitch: as most music is.
        val lines = FloatArray(576) { 0.2f / (it + 1) }
        val all = amplified(lines)
        // The loudest band is the measure; nothing is amplified there.
        assertEquals(0, all[0])
        // Higher up, where the sound is fainter, the error is made smaller by amplifying before quantising.
        assertTrue("amplified ${all.toList()}", all[8] > all[1])
        assertTrue("amplified ${all.toList()}", all[16] >= all[8])
        // The upper bands want more than their three bits can say: the format's emphasis is switched on for them.
        assertTrue(emphasis)
        // Within what the stream can say: four bits for the lower eleven bands, three for the upper ten.
        val factors = factorsOf(lines)
        assertTrue((0..10).all { factors[it] in 0..15 })
        assertTrue((11..20).all { factors[it] in 0..7 })
    }

    @Test fun aLoudToneHidesItsNeighboursMoreAboveItThanBelow() {
        // Faint sound everywhere and one loud tone in band 9 (lines 44 to 51, about 1.8 kHz).
        val faint = FloatArray(576) { 0.000_5f }
        val withTone = faint.copyOf().also { it[47] = 0.5f }
        val plain = amplified(faint)
        val masked = amplified(withTone)
        // The tone's own band is the measure.
        assertEquals(0, masked[9])
        // Next to the tone the error may be large: it is hidden. Far from it, it may not.
        assertTrue("near ${masked[10]}, far ${masked[18]}", masked[10] < masked[18])
        assertTrue("below ${masked[6]}, above ${masked[12]}", masked[12] <= masked[6])
        // Without the tone the same faint sound is said evenly from 300 Hz to 7 kHz, give or take
        // (below that an ear picks up less, so more may hide there).
        assertTrue("plain ${plain.toList()}", (2..16).maxOf { plain[it] } - (2..16).minOf { plain[it] } <= 1)
    }

    @Test fun whatIsTooFaintToHearIsNotMadeExact() {
        // A loud bass tone, and a whisper at 15 kHz far below what an ear picks up there.
        val lines = FloatArray(576)
        lines[3] = 0.4f
        for (i in 380 until 400) lines[i] = 0.000_02f
        val whisper = amplified(lines)
        // The same whisper at 3 kHz, where the ear is keenest, does matter.
        val heard = FloatArray(576)
        heard[3] = 0.4f
        for (i in 74 until 90) heard[i] = 0.000_02f
        val keen = amplified(heard)
        val high = (0..20).first { bands[it + 1] > 380 }
        val middle = (0..20).first { bands[it + 1] > 74 }
        assertTrue("at 15 kHz ${whisper[high]}, at 3 kHz ${keen[middle]}", whisper[high] < keen[middle])
    }

    @Test fun linesLeftOutAtTheBitRateAskForNothing() {
        val lines = FloatArray(576) { 0.2f / (it + 1) }
        val all = factorsOf(lines)
        val cut = factorsOf(lines, kept = 200)
        // Band 17 begins at line 196 and band 18 at 238: above the cut nothing is said, so nothing is amplified.
        assertTrue((18..20).all { cut[it] == 0 })
        assertTrue((0..15).all { cut[it] == all[it] })
    }
}
