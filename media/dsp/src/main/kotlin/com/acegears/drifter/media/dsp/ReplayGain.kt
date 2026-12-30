package com.acegears.drifter.media.dsp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Whether tracks are brought to one loudness, and by which of a file's two figures. */
enum class GainMode(val key: String) {
    OFF("off"),

    /** Every track as loud as every other. */
    TRACK("track"),

    /** Every album as loud as every other, its tracks keeping their differences. */
    ALBUM("album"),
    ;

    companion object {
        fun fromKey(key: String): GainMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/**
 * What a file's tags say about its loudness: how many decibels to turn it up or down so
 * that it is as loud as other music, and its largest sample (1 is full scale), for the track
 * by itself and for the album it belongs to. Null where the file does not say.
 */
data class TrackLoudness(
    val trackGainDb: Float?,
    val trackPeak: Float?,
    val albumGainDb: Float?,
    val albumPeak: Float?,
) {
    companion object {
        val NONE = TrackLoudness(null, null, null, null)
    }
}

/**
 * ReplayGain: reading the figures a tagging program wrote into a file, and turning them into
 * the one number the player multiplies the sound by. Drifter measures nothing itself and
 * writes nothing: a file without figures plays as it is.
 */
object ReplayGain {
    /** The furthest the sound is ever turned down or up: 40 dB down, 12 dB up. */
    const val MIN_FACTOR = 0.01f
    const val MAX_FACTOR = 4f

    private const val MAX_DB = 60f
    private const val MAX_PEAK = 64f
    private val number = Regex("[+-]?\\d+(\\.\\d+)?")
    private val whole = Regex("[+-]?\\d+")

    /** "-6.54 dB" as -6.54; null for anything that is not a gain a real file could carry. */
    fun parseGain(text: String): Float? {
        var body = text.trim()
        if (body.endsWith("db", ignoreCase = true)) body = body.dropLast(2).trim()
        body = body.replace(',', '.')
        if (!number.matches(body)) return null
        val value = body.toFloatOrNull() ?: return null
        return if (value >= -MAX_DB && value <= MAX_DB) value else null
    }

    /** "0.988831" as that; null for anything that is not a largest sample. */
    fun parsePeak(text: String): Float? {
        val body = text.trim().replace(',', '.')
        if (!number.matches(body) || body.startsWith("-")) return null
        val value = body.toFloatOrNull() ?: return null
        return if (value > 0f && value <= MAX_PEAK) value else null
    }

    /**
     * An Opus file's figure: a whole number of 1/256 dB towards a mark 5 dB below
     * ReplayGain's, given here on ReplayGain's scale.
     */
    fun parseR128(text: String): Float? {
        val body = text.trim()
        if (!whole.matches(body)) return null
        val value = body.toIntOrNull() ?: return null
        return if (value >= -32768 && value <= 32767) value / 256f + 5f else null
    }

    /** Collects the figures from a file's tags, given one by one in any order. */
    class Reader {
        private var trackGain: Float? = null
        private var trackPeak: Float? = null
        private var albumGain: Float? = null
        private var albumPeak: Float? = null
        private var opusTrackGain: Float? = null
        private var opusAlbumGain: Float? = null

        fun take(name: String, value: String) {
            when (name.trim().uppercase()) {
                "REPLAYGAIN_TRACK_GAIN" -> trackGain = parseGain(value) ?: trackGain
                "REPLAYGAIN_TRACK_PEAK" -> trackPeak = parsePeak(value) ?: trackPeak
                "REPLAYGAIN_ALBUM_GAIN" -> albumGain = parseGain(value) ?: albumGain
                "REPLAYGAIN_ALBUM_PEAK" -> albumPeak = parsePeak(value) ?: albumPeak
                "R128_TRACK_GAIN" -> opusTrackGain = parseR128(value) ?: opusTrackGain
                "R128_ALBUM_GAIN" -> opusAlbumGain = parseR128(value) ?: opusAlbumGain
            }
        }

        fun result(): TrackLoudness = TrackLoudness(trackGain ?: opusTrackGain, trackPeak, albumGain ?: opusAlbumGain, albumPeak)
    }

    /**
     * What to multiply the sound by. Each mode takes its own figure and the other one when
     * its own is missing; a file with neither is left as it is. A track is turned up only as
     * far as its largest sample allows without passing full scale, and not at all when the
     * file does not say how large that is.
     */
    fun factor(mode: GainMode, loudness: TrackLoudness): Float {
        if (mode == GainMode.OFF) return 1f
        val ownTrack = mode == GainMode.TRACK && loudness.trackGainDb != null || loudness.albumGainDb == null
        val gain = (if (ownTrack) loudness.trackGainDb else loudness.albumGainDb) ?: return 1f
        val peak = if (ownTrack) loudness.trackPeak else loudness.albumPeak
        var factor = 10f.pow(gain / 20f)
        if (factor > 1f) factor = min(factor, if (peak != null) max(1f, 1f / peak) else 1f)
        return factor.coerceIn(MIN_FACTOR, MAX_FACTOR)
    }
}

/**
 * A loudness that the sound is multiplied by, which can be set at once (where a stream
 * begins) or moved to over a number of frames (where it changes while the sound goes on, so
 * that the change is not heard as a click). At one it does nothing and says so.
 */
class GainRamp {
    private var current = 1f
    private var target = 1f
    private var step = 0f
    private var left = 0

    /** False when the sound would come out exactly as it went in. */
    val changes: Boolean get() = current != 1f || target != 1f

    fun jump(to: Float) {
        current = to
        target = to
        left = 0
    }

    fun glide(to: Float, frames: Int) {
        if (to == target) return
        target = to
        left = max(frames, 1)
        step = (to - current) / left
    }

    fun apply(samples: FloatArray, frames: Int, channels: Int) {
        if (left == 0 && current == 1f) return
        var at = 0
        for (frame in 0 until frames) {
            if (left > 0) {
                left--
                current = if (left == 0) target else current + step
            }
            for (channel in 0 until channels) {
                samples[at] = samples[at] * current
                at++
            }
        }
    }
}
