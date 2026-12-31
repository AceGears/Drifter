package com.acegears.drifter.media.dsp

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How loud a stretch of sound is, side by side: the highest sample and the root mean square,
 * each as a share of full scale, and whether the sound was cut off at full scale in it.
 */
data class Level(
    val peakLeft: Float,
    val peakRight: Float,
    val rmsLeft: Float,
    val rmsRight: Float,
    val clipped: Boolean,
) {
    companion object {
        val SILENT = Level(0f, 0f, 0f, 0f, clipped = false)
    }
}

/** The arithmetic of a level meter: measuring a block of 16-bit sound, decibels, what a bar shows and how it falls. */
object LevelMeter {
    /** The bottom of the meter. What is quieter is shown, and said, as silence. */
    const val FLOOR_DB = -60f

    /** How fast what is shown comes down when the sound gets quieter, in decibels a second. */
    const val FALL_DB_PER_S = 24f

    /** Samples in a row at full scale, in one channel, that count as the sound having been cut off. */
    const val CLIP_RUN = 3

    private const val FULL_SCALE = 32_768f

    /**
     * Measures the first [frames] frames of [samples] (interleaved, [channels] of them). One
     * channel is shown on both sides; of more than two only the first two are looked at.
     * A sound that touches full scale once a wave is not clipped: a run of [CLIP_RUN] is.
     */
    fun measure(samples: ShortArray, frames: Int, channels: Int): Level {
        if (channels <= 0) return Level.SILENT
        val count = minOf(frames, samples.size / channels)
        if (count <= 0) return Level.SILENT
        var clipped = false
        val peaks = FloatArray(2)
        val means = FloatArray(2)
        val sides = minOf(channels, 2)
        for (side in 0 until sides) {
            var peak = 0
            var squares = 0.0
            var run = 0
            for (frame in 0 until count) {
                val sample = samples[frame * channels + side].toInt()
                val height = abs(sample)
                if (height > peak) peak = height
                squares += sample.toDouble() * sample
                if (sample >= Short.MAX_VALUE || sample <= Short.MIN_VALUE) {
                    run++
                    if (run >= CLIP_RUN) clipped = true
                } else {
                    run = 0
                }
            }
            peaks[side] = peak / FULL_SCALE
            means[side] = (sqrt(squares / count) / FULL_SCALE).toFloat()
        }
        if (sides == 1) {
            peaks[1] = peaks[0]
            means[1] = means[0]
        }
        return Level(peaks[0], peaks[1], means[0], means[1], clipped)
    }

    /** A share of full scale in decibels, between [FLOOR_DB] and nothing above full scale. */
    fun db(linear: Float): Float = if (linear <= 0f) FLOOR_DB else (20f * log10(linear)).coerceIn(FLOOR_DB, 0f)

    fun linear(db: Float): Float = 10f.pow(db / 20f)

    /** Where a level lies on a bar that runs from [FLOOR_DB] (0) to full scale (1), even steps in decibels. */
    fun fraction(linear: Float): Float = (db(linear) - FLOOR_DB) / -FLOOR_DB

    /** What a meter shows after [elapsedMs]: up to what is measured at once, down by [FALL_DB_PER_S] and no further than it. */
    fun settle(shownDb: Float, measuredDb: Float, elapsedMs: Long): Float {
        if (measuredDb >= shownDb) return measuredDb
        if (elapsedMs <= 0) return shownDb
        return max(measuredDb, shownDb - FALL_DB_PER_S * elapsedMs / 1000f)
    }

    /** A whole reading settled, each bar by itself. Clipping is the measured block's own. */
    fun settle(shown: Level, measured: Level, elapsedMs: Long): Level = Level(
        peakLeft = settleLinear(shown.peakLeft, measured.peakLeft, elapsedMs),
        peakRight = settleLinear(shown.peakRight, measured.peakRight, elapsedMs),
        rmsLeft = settleLinear(shown.rmsLeft, measured.rmsLeft, elapsedMs),
        rmsRight = settleLinear(shown.rmsRight, measured.rmsRight, elapsedMs),
        clipped = measured.clipped,
    )

    private fun settleLinear(shown: Float, measured: Float, elapsedMs: Long): Float {
        if (measured >= shown) return measured
        val settled = settle(db(shown), db(measured), elapsedMs)
        return if (settled <= FLOOR_DB) 0f else max(measured, linear(settled))
    }

    /**
     * The louder side's peak in words: "Peak -6.2 dB", "Silent", and clipping said first and
     * in words, also when the sound has stopped since.
     */
    fun inWords(level: Level): String {
        val peak = db(max(level.peakLeft, level.peakRight))
        if (peak <= FLOOR_DB) return if (level.clipped) "Silent now. Clipping was heard" else "Silent"
        val figure = String.format(Locale.ROOT, "%.1f", peak).let { if (it == "-0.0") "0.0" else it }
        return if (level.clipped) "Clipping, peak $figure dB" else "Peak $figure dB"
    }
}

/**
 * Sound is handed to the sound card in blocks, some time before it is heard. This keeps the
 * level of the last blocks handed over, each with the frame it ends at, so that the level of
 * the block being heard can be shown, not of the one just written. Clipping, once heard, is
 * remembered until [clear]: it is a fact about the sound, and a flash of it would be missed.
 * Used from one thread.
 */
class LevelTimeline(capacity: Int = 32) {
    private val ends = LongArray(maxOf(1, capacity))
    private val levels = arrayOfNulls<Level>(ends.size)
    private var first = 0
    private var size = 0
    private var clippingHeard = false

    /** Notes a block that ends at [endFrame], counted in frames handed over since [clear]. */
    fun add(endFrame: Long, level: Level) {
        if (size == ends.size) {
            first = (first + 1) % ends.size
            size--
        }
        val slot = (first + size) % ends.size
        ends[slot] = endFrame
        levels[slot] = level
        size++
    }

    /** The level of the block that holds [heardFrame]: the oldest kept for an earlier frame, the last for a later one. */
    fun at(heardFrame: Long): Level {
        if (size == 0) return Level.SILENT
        var found = levels[(first + size - 1) % ends.size]!!
        for (index in 0 until size) {
            val slot = (first + index) % ends.size
            val level = levels[slot]!!
            if (ends[slot] > heardFrame) {
                found = level
                if (level.clipped) clippingHeard = true
                break
            }
            // Passed on the way: it has been heard.
            if (level.clipped) clippingHeard = true
        }
        return if (clippingHeard && !found.clipped) found.copy(clipped = true) else found
    }

    fun clear() {
        first = 0
        size = 0
        clippingHeard = false
    }
}
