package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The fade between tracks: a track that is played to its end goes down over its last
 * seconds, and the one that follows it comes up over its first. The two are not heard at
 * once (one player plays one track at a time), so this is a fade out and a fade in, not a
 * crossfade. A track the listener chose, skipped to or seeked in starts at full loudness.
 * Times are microseconds of the track itself; a length that is not known is negative.
 */
object TrackFades {
    const val MAX_SECONDS = 12

    /** How near its stated end a track must have been played for the next to count as following it. */
    private const val END_SLACK_US = 1_000_000L

    /** How near its beginning the next must start. */
    private const val START_SLACK_US = 250_000L

    /** The fade used for a track: what was asked for, but no more than a quarter of a track whose length is known. */
    fun fadeUs(seconds: Int, durationUs: Long): Long {
        val asked = seconds.coerceIn(0, MAX_SECONDS) * 1_000_000L
        return if (durationUs > 0) min(asked, durationUs / 4) else asked
    }

    /** The loudness, 0 to 1, at [positionUs]. [fadesIn] says the track follows another that was played to its end. */
    fun gain(positionUs: Long, durationUs: Long, fadeUs: Long, fadesIn: Boolean): Float {
        if (fadeUs <= 0) return 1f
        var gain = 1f
        if (fadesIn && positionUs < fadeUs) gain = curve(positionUs.coerceAtLeast(0).toFloat() / fadeUs)
        if (durationUs > 0) {
            val left = durationUs - positionUs
            if (left <= 0) return 0f
            if (left < fadeUs) gain = min(gain, curve(left.toFloat() / fadeUs))
        }
        return gain
    }

    /** Whether a stream starting at [startUs] of its track follows one that was played up to [previousEndUs] of [previousDurationUs]. */
    fun follows(previousEndUs: Long, previousDurationUs: Long, startUs: Long): Boolean =
        previousDurationUs > 0 && previousEndUs >= previousDurationUs - END_SLACK_US && startUs in 0..START_SLACK_US

    /** Level with no slope at either end, so the fade neither starts nor stops with a jolt. */
    private fun curve(x: Float): Float {
        val s = sin(PI / 2 * x.coerceIn(0f, 1f)).toFloat()
        return s * s
    }
}

/**
 * Applies [TrackFades] to the sound as the player hands it over, a stream at a time. It
 * counts what passes to know where in the track it is, and remembers how far the last
 * stream got to know whether the next one follows it. Made for the audio thread: nothing
 * is allocated after construction. Not for two threads at once.
 */
class JoinFader {
    private var started = false

    // How far the last stream that carried sound got, and how long its track was.
    private var previousEndUs = 0L
    private var previousDurationUs = -1L
    private var startUs = 0L
    private var durationUs = -1L
    private var sampleRate = 1
    private var frames = 0L

    /** Whether the stream now passing comes up at its start. */
    var fadesIn = false
        private set

    /**
     * A new stream begins at [positionUs] of a track [durationUs] long (negative when not
     * known). The player may say so more than once before the stream's first sound, and
     * after a seek says it first for the track's beginning: a stream through which nothing
     * passed is forgotten, and the last one that carried sound is what this one follows or not.
     */
    fun start(positionUs: Long, durationUs: Long, sampleRate: Int) {
        if (started && frames > 0) {
            previousEndUs = positionAt(frames)
            previousDurationUs = this.durationUs
        }
        fadesIn = TrackFades.follows(previousEndUs, previousDurationUs, positionUs)
        started = true
        startUs = positionUs
        this.durationUs = durationUs
        this.sampleRate = sampleRate.coerceAtLeast(1)
        frames = 0
    }

    /** Whether any of the next [frames] frames is not at full loudness, with a fade of [seconds]. */
    fun changes(frames: Int, seconds: Int): Boolean {
        val fade = TrackFades.fadeUs(seconds, durationUs)
        if (fade <= 0 || !started) return false
        if (fadesIn && positionAt(this.frames) < fade) return true
        return durationUs > 0 && positionAt(this.frames + frames) > durationUs - fade
    }

    /** Lets [frames] frames pass unchanged (the caller has seen that [changes] is false). */
    fun skip(frames: Int) {
        this.frames += frames
    }

    /** Fades [frames] frames of interleaved [samples] in place and counts them. */
    fun apply(samples: FloatArray, frames: Int, channels: Int, seconds: Int) {
        if (!changes(frames, seconds)) {
            skip(frames)
            return
        }
        val fade = TrackFades.fadeUs(seconds, durationUs)
        for (i in 0 until frames) {
            val gain = TrackFades.gain(positionAt(this.frames + i), durationUs, fade, fadesIn)
            if (gain != 1f) {
                val at = i * channels
                for (c in 0 until channels) samples[at + c] *= gain
            }
        }
        this.frames += frames
    }

    private fun positionAt(frame: Long): Long = startUs + frame * 1_000_000L / sampleRate
}
