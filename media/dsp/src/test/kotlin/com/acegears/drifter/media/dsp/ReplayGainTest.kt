package com.acegears.drifter.media.dsp

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

    private fun db(value: Float): Float = 10f.pow(value / 20f)

    @Test
    fun aGainIsReadAsTaggersWriteIt() {
        assertEquals(-6.54f, ReplayGain.parseGain("-6.54 dB")!!, 0.0001f)
        assertEquals(3.1f, ReplayGain.parseGain("+3.10 dB")!!, 0.0001f)
        assertEquals(-7f, ReplayGain.parseGain(" -7.00dB ")!!, 0.0001f)
        assertEquals(2f, ReplayGain.parseGain("2")!!, 0.0001f)
        assertEquals(-1.5f, ReplayGain.parseGain("-1,5 db")!!, 0.0001f)
    }

    @Test
    fun whatIsNotAGainIsNotGuessedAt() {
        assertNull(ReplayGain.parseGain(""))
        assertNull(ReplayGain.parseGain("loud"))
        assertNull(ReplayGain.parseGain("NaN dB"))
        assertNull(ReplayGain.parseGain("-6.5 dB extra"))
        assertNull(ReplayGain.parseGain("1e9"))
        // Further off than any real file: a damaged tag, left alone.
        assertNull(ReplayGain.parseGain("-80 dB"))
        assertNull(ReplayGain.parseGain("+70 dB"))
    }

    @Test
    fun aPeakIsAPlainNumberAboveNothing() {
        assertEquals(0.988831f, ReplayGain.parsePeak("0.988831")!!, 0.000001f)
        assertEquals(1.2f, ReplayGain.parsePeak(" 1.200000 ")!!, 0.000001f)
        assertNull(ReplayGain.parsePeak("0"))
        assertNull(ReplayGain.parsePeak("-0.5"))
        assertNull(ReplayGain.parsePeak("peak"))
        assertNull(ReplayGain.parsePeak("1000"))
    }

    @Test
    fun opusFilesCountInTwoHundredFiftySixthsFromALowerMark() {
        // R128 gains are whole numbers of 1/256 dB towards -23 LUFS; ReplayGain aims 5 dB higher.
        assertEquals(5f, ReplayGain.parseR128("0")!!, 0.0001f)
        assertEquals(4f, ReplayGain.parseR128("-256")!!, 0.0001f)
        assertEquals(6.5f, ReplayGain.parseR128("384")!!, 0.0001f)
        assertNull(ReplayGain.parseR128("1.5"))
        assertNull(ReplayGain.parseR128("99999"))
    }

    @Test
    fun theReaderKnowsItsNamesInAnyCaseAndIgnoresTheRest() {
        val reader = ReplayGain.Reader()
        reader.take("replaygain_track_gain", "-6.00 dB")
        reader.take("REPLAYGAIN_TRACK_PEAK", "0.5")
        reader.take("ReplayGain_Album_Gain", "-4.00 dB")
        reader.take("REPLAYGAIN_ALBUM_PEAK", "0.9")
        reader.take("ARTIST", "-9.00 dB")
        reader.take("REPLAYGAIN_REFERENCE_LOUDNESS", "89.0 dB")
        assertEquals(TrackLoudness(-6f, 0.5f, -4f, 0.9f), reader.result())
    }

    @Test
    fun aTagThatCannotBeReadLeavesItsPlaceEmpty() {
        val reader = ReplayGain.Reader()
        reader.take("REPLAYGAIN_TRACK_GAIN", "quiet")
        reader.take("REPLAYGAIN_ALBUM_GAIN", "-3 dB")
        assertEquals(TrackLoudness(null, null, -3f, null), reader.result())
        assertEquals(TrackLoudness.NONE, ReplayGain.Reader().result())
    }

    @Test
    fun aPlainGainWinsOverAnOpusOneWhateverTheOrder() {
        val first = ReplayGain.Reader()
        first.take("R128_TRACK_GAIN", "-256")
        first.take("REPLAYGAIN_TRACK_GAIN", "-9 dB")
        assertEquals(-9f, first.result().trackGainDb!!, 0.0001f)
        val second = ReplayGain.Reader()
        second.take("REPLAYGAIN_TRACK_GAIN", "-9 dB")
        second.take("R128_TRACK_GAIN", "-256")
        assertEquals(-9f, second.result().trackGainDb!!, 0.0001f)
        val opus = ReplayGain.Reader()
        opus.take("R128_ALBUM_GAIN", "-512")
        assertEquals(3f, opus.result().albumGainDb!!, 0.0001f)
    }

    @Test
    fun offChangesNothingAndSoDoesAFileWithoutFigures() {
        val loud = TrackLoudness(-8f, 1f, -6f, 1f)
        assertEquals(1f, ReplayGain.factor(GainMode.OFF, loud), 0f)
        assertEquals(1f, ReplayGain.factor(GainMode.TRACK, TrackLoudness.NONE), 0f)
        assertEquals(1f, ReplayGain.factor(GainMode.ALBUM, TrackLoudness.NONE), 0f)
    }

    @Test
    fun eachModeTakesItsOwnFigureAndTheOtherWhenItsOwnIsMissing() {
        val both = TrackLoudness(-8f, 1f, -6f, 1f)
        assertEquals(db(-8f), ReplayGain.factor(GainMode.TRACK, both), 0.0001f)
        assertEquals(db(-6f), ReplayGain.factor(GainMode.ALBUM, both), 0.0001f)
        assertEquals(db(-6f), ReplayGain.factor(GainMode.TRACK, TrackLoudness(null, null, -6f, null)), 0.0001f)
        assertEquals(db(-8f), ReplayGain.factor(GainMode.ALBUM, TrackLoudness(-8f, null, null, null)), 0.0001f)
    }

    @Test
    fun aQuietTrackIsRaisedOnlyAsFarAsItsPeakAllows() {
        // +6 dB would double it; its peak of 0.8 allows 1.25.
        assertEquals(1.25f, ReplayGain.factor(GainMode.TRACK, TrackLoudness(6f, 0.8f, null, null)), 0.0001f)
        // With room to spare the whole gain is given.
        assertEquals(db(6f), ReplayGain.factor(GainMode.TRACK, TrackLoudness(6f, 0.25f, null, null)), 0.0001f)
        // The album's peak goes with the album's gain.
        assertEquals(2f, ReplayGain.factor(GainMode.ALBUM, TrackLoudness(3f, 0.1f, 9f, 0.5f)), 0.0001f)
    }

    @Test
    fun withoutAPeakNothingIsMadeLouderThanTheFile() {
        assertEquals(1f, ReplayGain.factor(GainMode.TRACK, TrackLoudness(6f, null, null, null)), 0f)
        assertEquals(db(-6f), ReplayGain.factor(GainMode.TRACK, TrackLoudness(-6f, null, null, null)), 0.0001f)
        // A peak above full scale never turns a lowering into something louder than asked.
        assertEquals(db(-6f), ReplayGain.factor(GainMode.TRACK, TrackLoudness(-6f, 1.4f, null, null)), 0.0001f)
    }

    @Test
    fun theFactorKeepsWithinItsLimits() {
        assertEquals(ReplayGain.MAX_FACTOR, ReplayGain.factor(GainMode.TRACK, TrackLoudness(40f, 0.001f, null, null)), 0f)
        assertEquals(ReplayGain.MIN_FACTOR, ReplayGain.factor(GainMode.TRACK, TrackLoudness(-55f, 1f, null, null)), 0f)
    }

    @Test
    fun modesAreKnownByTheirKeys() {
        for (mode in GainMode.entries) assertEquals(mode, GainMode.fromKey(mode.key))
        assertEquals(GainMode.OFF, GainMode.fromKey("something else"))
    }
}

class GainRampTest {

    private fun ones(frames: Int, channels: Int) = FloatArray(frames * channels) { 1f }

    @Test
    fun atOneItChangesNothingAndSaysSo() {
        val ramp = GainRamp()
        assertFalse(ramp.changes)
        val samples = floatArrayOf(0.3f, -0.7f, 0.1f, 0.9f)
        ramp.apply(samples, 2, 2)
        assertTrue(samples.contentEquals(floatArrayOf(0.3f, -0.7f, 0.1f, 0.9f)))
    }

    @Test
    fun aJumpIsThereFromTheFirstSample() {
        val ramp = GainRamp()
        ramp.jump(0.25f)
        assertTrue(ramp.changes)
        val samples = ones(4, 2)
        ramp.apply(samples, 4, 2)
        assertTrue(samples.all { it == 0.25f })
    }

    @Test
    fun aGlideGetsThereInTheFramesGivenAndStays() {
        val ramp = GainRamp()
        ramp.glide(0.5f, 100)
        val samples = ones(150, 1)
        ramp.apply(samples, 150, 1)
        for (i in 1 until 150) assertTrue("frame $i went up", samples[i] <= samples[i - 1])
        assertTrue(samples[0] < 1f && samples[0] > 0.99f)
        assertEquals(0.75f, samples[49], 0.01f)
        for (i in 99 until 150) assertEquals(0.5f, samples[i], 0f)
        // No step anywhere steeper than the glide itself.
        for (i in 1 until 150) assertTrue(abs(samples[i] - samples[i - 1]) <= 0.5f / 100 + 1e-6f)
    }

    @Test
    fun aGlideCarriesOnAcrossBlocksAndBothChannelsGetTheSame() {
        val ramp = GainRamp()
        ramp.jump(1f)
        ramp.glide(0f, 10)
        val first = ones(4, 2)
        val second = ones(8, 2)
        ramp.apply(first, 4, 2)
        ramp.apply(second, 8, 2)
        for (frame in 0 until 4) assertEquals(first[frame * 2], first[frame * 2 + 1], 0f)
        assertEquals(0.6f, first[6], 0.0001f)
        assertEquals(0.5f, second[0], 0.0001f)
        assertEquals(0f, second[10], 0f)
        assertEquals(0f, second[15], 0f)
    }

    @Test
    fun aGlideBackToOneEndsExactlyAtOne() {
        val ramp = GainRamp()
        ramp.jump(0.3f)
        ramp.glide(1f, 7)
        ramp.apply(ones(20, 1), 20, 1)
        assertFalse(ramp.changes)
    }

    @Test
    fun aGlideToWhereItAlreadyGoesDoesNotStartAgain() {
        val ramp = GainRamp()
        ramp.glide(0.5f, 10)
        ramp.apply(ones(5, 1), 5, 1)
        ramp.glide(0.5f, 10)
        val rest = ones(5, 1)
        ramp.apply(rest, 5, 1)
        assertEquals(0.5f, rest[4], 0.0001f)
    }

    @Test
    fun aJumpEndsAGlide() {
        val ramp = GainRamp()
        ramp.glide(0.5f, 1000)
        ramp.apply(ones(10, 1), 10, 1)
        ramp.jump(2f)
        val samples = ones(3, 1)
        ramp.apply(samples, 3, 1)
        assertTrue(samples.all { it == 2f })
    }
}
