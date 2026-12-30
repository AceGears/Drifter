package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A second sound heard under an edit: music under a voice. It lies on the edit's own clock,
 * from [startFrame] of the edited sound, so cutting the edit moves what is over it and
 * leaves it where it is. It is never heard past the edit's end and never makes it longer.
 */
data class UnderTrack(
    val part: AudioPart,
    val startFrame: Long = 0,
    /** Its loudness beside the edit's: 1 is as recorded. */
    val level: Float = 0.5f,
    /** Whether it starts again when it ends, until the edit ends. */
    val repeats: Boolean = false,
    /** Whether it comes up over half a second where it begins and goes down where it (or the edit) ends. */
    val fades: Boolean = true,
) {
    companion object {
        const val MAX_LEVEL = 2f
        const val FADE_MS = 500
    }
}

object UnderTracks {
    /** The track with its numbers in their ranges; null when its sound is empty. */
    fun sanitize(track: UnderTrack): UnderTrack? {
        if (track.part.frames <= 0 || track.part.sampleRate <= 0 || track.part.channels <= 0) return null
        return track.copy(startFrame = max(0L, track.startFrame), level = track.level.coerceIn(0f, UnderTrack.MAX_LEVEL))
    }

    /** "Under it: music.mp3, from 0:12.0, at 50 %, repeating to the end, its ends faded."; null when there is none. */
    fun inWords(track: UnderTrack?, sampleRate: Int, channels: Int): String? {
        if (track == null) return null
        val tenths = if (sampleRate <= 0) 0 else track.startFrame * 10 / sampleRate
        val parts = arrayListOf(
            AudioSources.named(track.part, sampleRate, channels),
            "from ${TimeFormat.duration(tenths * 100)}.${tenths % 10}",
            "at ${(track.level * 100).roundToInt()} %",
        )
        if (track.repeats) parts += "repeating to the end"
        if (track.fades) parts += "its ends faded"
        return "Under it: ${parts.joinToString(", ")}."
    }
}

/**
 * An edit's sound with its [track] mixed under it. [under] is the track's sound already at
 * the edit's rate and channels. Where the two together pass full scale they are held there.
 */
internal class UnderMixer(
    private val over: SoundStream,
    private val under: PcmSource,
    private val track: UnderTrack,
    sampleRate: Int,
    private val channels: Int,
) : SoundStream {
    override val frames: Long get() = over.frames

    private val start = track.startFrame
    private val end = if (track.repeats) over.frames else min(over.frames, start + under.frames)
    private val fade = if (track.fades) max(1L, min(sampleRate.toLong() * UnderTrack.FADE_MS / 1000, (end - start) / 2)) else 0L
    private var scratch = ShortArray(0)

    override fun render(from: Long, count: Int, out: ShortArray): Int {
        val got = over.render(from, count, out)
        if (got <= 0 || under.frames <= 0) return got
        val first = max(from, start)
        val last = min(from + got, end)
        var at = first
        while (at < last) {
            // One run of the sound under, up to where it ends or starts again.
            val inside = (at - start) % under.frames
            val run = min(last - at, under.frames - inside).toInt()
            if (scratch.size < run * channels) scratch = ShortArray(run * channels)
            under.read(inside, run, scratch)
            for (i in 0 until run) {
                val frame = at + i
                val weight = if (fade == 0L) track.level else track.level * min(1f, min((frame - start + 1).toFloat() / fade, (end - frame).toFloat() / fade))
                val target = ((frame - from) * channels).toInt()
                for (c in 0 until channels) {
                    val mixed = out[target + c] + scratch[i * channels + c] * weight
                    out[target + c] = mixed.roundToInt().coerceIn(-32768, 32767).toShort()
                }
            }
            at += run
        }
        return got
    }
}
