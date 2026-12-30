package com.acegears.drifter.core.common

import com.acegears.drifter.media.dsp.EffectChain
import com.acegears.drifter.media.dsp.EffectSettings
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Sound that can be asked for a stretch at a time: what a file is written from and what is played. */
interface SoundStream {
    val frames: Long

    /** Writes up to [count] frames starting at [from] into [out]; returns how many were written. */
    fun render(from: Long, count: Int, out: ShortArray): Int
}

/**
 * An edit as it is heard and exported: its pieces put together by [AudioRenderer], its second
 * sound mixed under them, the whole brought to the edit's tempo and pitch, and that put
 * through the edit's equalizer. With nothing under it, a plain speed and no tone it is the
 * renderer's own output, sample for sample.
 */
class EditOutput(edit: AudioEdit, source: PcmSource, under: PcmSource? = null) : SoundStream {
    // The pieces put together and, on the same clock, the second sound mixed under them: [under] is
    // that sound at the edit's rate and channels, and must be given when the edit has one.
    private val cut: SoundStream = AudioRenderer(edit, source).let { pieces ->
        val track = edit.under
        if (track == null) {
            pieces
        } else {
            UnderMixer(pieces, requireNotNull(under) { "An edit with a sound under it needs that sound" }, track, edit.sampleRate, edit.channels)
        }
    }
    private val sped = SpeedRenderer(
        object : PcmSource {
            override val frames: Long get() = cut.frames
            override val channels: Int get() = edit.channels

            override fun read(frame: Long, count: Int, into: ShortArray) {
                val got = cut.render(frame, count, into)
                if (got < count) into.fill(0, got * edit.channels, count * edit.channels)
            }
        },
        edit.speed,
        edit.sampleRate,
    )
    private val toned: SoundStream = if (edit.tone.enabled) {
        ToneRenderer(
            object : SoundStream {
                override val frames: Long get() = sped.frames

                override fun render(from: Long, count: Int, out: ShortArray): Int = sped.render(from, count, out)
            },
            edit.tone,
            edit.sampleRate,
            edit.channels,
        )
    } else {
        object : SoundStream {
            override val frames: Long get() = sped.frames

            override fun render(from: Long, count: Int, out: ShortArray): Int = sped.render(from, count, out)
        }
    }

    override val frames: Long get() = toned.frames

    override fun render(from: Long, count: Int, out: ShortArray): Int = toned.render(from, count, out)
}

/**
 * A sound put through the equalizer chain the player uses. The chain's filters remember what
 * came before, so a stretch asked for straight after the last one simply goes on; one asked
 * for anywhere else is given a run-up first (the sound before it is put through and thrown
 * away), so that it sounds there as it would have had everything been played.
 */
class ToneRenderer(private val sound: SoundStream, settings: EffectSettings, sampleRate: Int, private val channels: Int) : SoundStream {
    private val chain = EffectChain(sampleRate, channels).apply { configure(settings) }
    private var next = -1L
    private var floats = FloatArray(0)
    private var scratch = ShortArray(0)

    override val frames: Long get() = sound.frames

    override fun render(from: Long, count: Int, out: ShortArray): Int {
        if (from != next) {
            chain.reset()
            var at = max(0L, from - RUN_UP_FRAMES)
            if (scratch.size < BLOCK_FRAMES * channels) scratch = ShortArray(BLOCK_FRAMES * channels)
            while (at < from) {
                val got = sound.render(at, min(BLOCK_FRAMES.toLong(), from - at).toInt(), scratch)
                if (got <= 0) break
                process(scratch, got)
                at += got
            }
        }
        val got = sound.render(from, count, out)
        if (got > 0) process(out, got)
        next = from + max(got, 0)
        return got
    }

    private fun process(samples: ShortArray, frameCount: Int) {
        val size = frameCount * channels
        if (floats.size < size) floats = FloatArray(size)
        for (i in 0 until size) floats[i] = samples[i] / FULL_SCALE
        chain.process(floats, frameCount)
        for (i in 0 until size) samples[i] = (floats[i] * FULL_SCALE).roundToInt().coerceIn(-32768, 32767).toShort()
    }

    private companion object {
        const val FULL_SCALE = 32768f
        const val BLOCK_FRAMES = 4096

        // Long enough for the lowest band (31 Hz) to have settled: about a third of a second at 48 kHz.
        const val RUN_UP_FRAMES = 16_384L
    }
}
