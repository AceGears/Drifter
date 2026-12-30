package com.acegears.drifter.media.dsp

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SECOND = 1_000_000L
private const val RATE = 1_000

class TrackFadesTest {
    @Test fun theFadeIsWhatWasAskedForButNeverMoreThanAQuarterOfTheTrack() {
        assertEquals(0L, TrackFades.fadeUs(0, 60 * SECOND))
        assertEquals(5 * SECOND, TrackFades.fadeUs(5, 60 * SECOND))
        assertEquals(3 * SECOND, TrackFades.fadeUs(5, 12 * SECOND))
        // A length that is not known cannot shorten it; more than the most allowed is the most allowed.
        assertEquals(5 * SECOND, TrackFades.fadeUs(5, -1))
        assertEquals(TrackFades.MAX_SECONDS * SECOND, TrackFades.fadeUs(99, 600 * SECOND))
        assertEquals(0L, TrackFades.fadeUs(-3, 60 * SECOND))
    }

    @Test fun aTrackGoesDownOverItsLastSecondsAndIsFullBeforeThem() {
        val length = 60 * SECOND
        val fade = 4 * SECOND
        assertEquals(1f, TrackFades.gain(30 * SECOND, length, fade, fadesIn = false))
        assertEquals(1f, TrackFades.gain(56 * SECOND, length, fade, fadesIn = false))
        assertEquals(0.5f, TrackFades.gain(58 * SECOND, length, fade, fadesIn = false), 0.001f)
        assertEquals(0f, TrackFades.gain(60 * SECOND, length, fade, fadesIn = false), 0.0001f)
        // Past the length it was said to have, it stays down.
        assertEquals(0f, TrackFades.gain(61 * SECOND, length, fade, fadesIn = false))
        // It only ever falls.
        var last = 1f
        for (ms in 56_000..60_000 step 10) {
            val now = TrackFades.gain(ms * 1_000L, length, fade, fadesIn = false)
            assertTrue("at $ms ms", now <= last)
            last = now
        }
    }

    @Test fun aTrackThatFollowsAnotherComesUpOverItsFirstSecondsAndOneThatWasChosenStartsFull() {
        val length = 60 * SECOND
        val fade = 4 * SECOND
        assertEquals(0f, TrackFades.gain(0, length, fade, fadesIn = true))
        assertEquals(0.5f, TrackFades.gain(2 * SECOND, length, fade, fadesIn = true), 0.001f)
        assertEquals(1f, TrackFades.gain(4 * SECOND, length, fade, fadesIn = true))
        assertEquals(1f, TrackFades.gain(0, length, fade, fadesIn = false))
        // No fade set: nothing changes anywhere.
        assertEquals(1f, TrackFades.gain(0, length, 0, fadesIn = true))
        assertEquals(1f, TrackFades.gain(length, length, 0, fadesIn = false))
    }

    @Test fun aTrackOfUnknownLengthComesUpButIsNotTakenDown() {
        assertEquals(0f, TrackFades.gain(0, -1, 4 * SECOND, fadesIn = true))
        assertEquals(1f, TrackFades.gain(500 * SECOND, -1, 4 * SECOND, fadesIn = false))
    }

    @Test fun oneTrackFollowsAnotherWhenTheFirstWasPlayedToItsEndAndTheNextBeginsAtItsBeginning() {
        assertTrue(TrackFades.follows(previousEndUs = 60 * SECOND, previousDurationUs = 60 * SECOND, startUs = 0))
        // Lengths are not exact to the sample: a little short of the end is the end.
        assertTrue(TrackFades.follows(59_400_000, 60 * SECOND, 0))
        // Skipped away from the middle, or begun in the middle (a seek), is not following.
        assertFalse(TrackFades.follows(20 * SECOND, 60 * SECOND, 0))
        assertFalse(TrackFades.follows(60 * SECOND, 60 * SECOND, 30 * SECOND))
        // Nothing before it, or something of unknown length.
        assertFalse(TrackFades.follows(0, 0, 0))
        assertFalse(TrackFades.follows(60 * SECOND, -1, 0))
    }
}

class JoinFaderTest {
    private fun ones(frames: Int, channels: Int = 1) = FloatArray(frames * channels) { 1f }

    /** Plays a track of [seconds] from [fromSecond] to its end through [fader], with a fade of [fade] seconds, and gives what came out. */
    private fun play(fader: JoinFader, seconds: Int, fade: Int, fromSecond: Int = 0, untilSecond: Int = seconds): FloatArray {
        fader.start(fromSecond * SECOND, seconds * SECOND, RATE)
        val out = ones((untilSecond - fromSecond) * RATE)
        fader.apply(out, out.size, 1, fade)
        return out
    }

    @Test fun theFirstTrackStartsFullAndGoesDownAtItsEnd() {
        val out = play(JoinFader(), seconds = 20, fade = 2)
        assertEquals(1f, out[0])
        assertEquals(1f, out[17_999])
        assertEquals(0.5f, out[19_000], 0.01f)
        assertTrue("last ${out[19_999]}", out[19_999] < 0.001f)
    }

    @Test fun theTrackThatFollowsComesUp() {
        val fader = JoinFader()
        play(fader, seconds = 20, fade = 2)
        val next = play(fader, seconds = 30, fade = 2)
        assertTrue("first ${next[0]}", next[0] < 0.001f)
        assertEquals(0.5f, next[1_000], 0.01f)
        assertEquals(1f, next[2_000])
        assertEquals(1f, next[20_000])
    }

    @Test fun aTrackChosenWhileAnotherWasPlayingStartsFull() {
        val fader = JoinFader()
        // Ten seconds of the first, then the listener picks another.
        play(fader, seconds = 20, fade = 2, untilSecond = 10)
        val chosen = play(fader, seconds = 30, fade = 2)
        assertEquals(1f, chosen[0])
    }

    @Test fun aSeekDoesNotFadeIn() {
        val fader = JoinFader()
        play(fader, seconds = 20, fade = 2)
        // After the end, playback is moved into the middle of the next track.
        val middle = play(fader, seconds = 30, fade = 2, fromSecond = 10)
        assertEquals(1f, middle[0])
    }

    @Test fun aStreamThroughWhichNothingPassedDoesNotCount() {
        // The player announces a stream more than once before its first sound, and after a seek
        // first at the wrong place: what decides is the last stream that carried sound.
        val fader = JoinFader()
        play(fader, seconds = 20, fade = 2)
        fader.start(0, 30 * SECOND, RATE)
        fader.start(0, 30 * SECOND, RATE)
        assertTrue(fader.fadesIn)
        // A seek from the end of one track into the middle of the next: announced at its start, then where it is.
        val other = JoinFader()
        play(other, seconds = 20, fade = 2)
        other.start(0, 30 * SECOND, RATE)
        other.start(12 * SECOND, 30 * SECOND, RATE)
        assertFalse(other.fadesIn)
    }

    @Test fun whereNothingFadesNothingIsTouched() {
        val fader = JoinFader()
        fader.start(0, 20 * SECOND, RATE)
        // The middle of a track: the caller is told so and can pass the sound on as it is.
        assertFalse(fader.changes(5_000, seconds = 2))
        fader.skip(5_000)
        assertFalse(fader.changes(12_999, seconds = 2))
        // The last two seconds begin inside the next stretch.
        assertTrue(fader.changes(13_001, seconds = 2))
        // With the fade off there is never anything to do.
        assertFalse(fader.changes(15_000, seconds = 0))
        val untouched = ones(15_000)
        fader.apply(untouched, 15_000, 1, 0)
        assertArrayEquals(ones(15_000), untouched, 0f)
    }

    @Test fun everyChannelGetsTheSame() {
        val fader = JoinFader()
        fader.start(18 * SECOND, 20 * SECOND, RATE)
        val stereo = FloatArray(4_000) { if (it % 2 == 0) 0.8f else -0.4f }
        fader.apply(stereo, 2_000, 2, 2)
        for (frame in 0 until 2_000) assertEquals("frame $frame", stereo[frame * 2] * -0.5f, stereo[frame * 2 + 1], 0.00001f)
        assertEquals(0.4f, stereo[1_000 * 2], 0.01f)
    }

    @Test fun inPiecesItIsWhatItIsInOneGo() {
        val whole = play(JoinFader(), seconds = 10, fade = 2)
        val fader = JoinFader()
        fader.start(0, 10 * SECOND, RATE)
        val pieces = FloatArray(10_000)
        var at = 0
        while (at < 10_000) {
            val count = minOf(337, 10_000 - at)
            val block = ones(count)
            fader.apply(block, count, 1, 2)
            block.copyInto(pieces, at)
            at += count
        }
        for (i in whole.indices) assertTrue("frame $i", abs(whole[i] - pieces[i]) < 0.00001f)
    }

    @Test fun aShortTrackIsFadedOverNoMoreThanItsQuarters() {
        val fader = JoinFader()
        play(fader, seconds = 20, fade = 5)
        // Four seconds long with five asked for: up over its first second, down over its last.
        val short = play(fader, seconds = 4, fade = 5)
        assertEquals(1f, short[1_000])
        assertEquals(1f, short[2_999])
        assertTrue(short[3_500] < 0.6f)
    }
}
