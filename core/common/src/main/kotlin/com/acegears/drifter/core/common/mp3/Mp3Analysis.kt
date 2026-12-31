package com.acegears.drifter.core.common.mp3

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One channel's way from samples to the 576 spectral lines of a granule, as the standard lays
 * it down: the 32-band filter bank ([filter]), then a transform of each band over one granule
 * and the one before ([transform]) and, for the long windows, the butterflies between
 * neighbouring bands that undo what the filters' overlap would otherwise put into the wrong
 * band. The transform has four windows ([Mp3Blocks]): the long one, three short ones in a
 * row for a sharp start, and one each that leads from long to short and back. The filter
 * remembers the sound before, so one instance serves one channel from its first sample to
 * its last.
 */
internal class Mp3Analysis {
    private val history = FloatArray(512)
    private val folded = FloatArray(64)
    private var previous = FloatArray(32 * 18)
    private var current = FloatArray(32 * 18)
    private val block = FloatArray(36)

    /** Takes 576 samples between -1 and 1 and gives the granule's 576 lines, with the long window. */
    fun granule(input: FloatArray, lines: FloatArray) {
        filter(input, current)
        transform(previous, current, Mp3Blocks.LONG, lines)
        val swap = previous
        previous = current
        current = swap
    }

    /** Takes 576 samples between -1 and 1 and gives the 32 bands' 18 samples each, band after band. */
    fun filter(input: FloatArray, bands: FloatArray) {
        for (slot in 0 until 18) {
            // The newest sample is first in the history; the 32 new ones go in back to front.
            System.arraycopy(history, 0, history, 32, 480)
            for (i in 0 until 32) history[31 - i] = input[slot * 32 + i]
            for (i in 0 until 64) {
                var sum = 0f
                var at = i
                while (at < 512) {
                    sum += history[at] * ANALYSIS_WINDOW[at]
                    at += 64
                }
                folded[i] = sum
            }
            for (band in 0 until 32) {
                val row = band * 64
                var sum = 0f
                for (k in 0 until 64) sum += MATRIX[row + k] * folded[k]
                // Every second sample of every second band is turned over: the filter bank mirrors the odd bands.
                bands[band * 18 + slot] = if (band and 1 == 1 && slot and 1 == 1) -sum else sum
            }
        }
    }

    /**
     * The lines of the block made of the bands' samples of one granule ([before]) and the next
     * ([now]), with the window [type] names. Short windows give three sets of 192 lines, one
     * for each window, a band's lines side by side: line f of window w is at 3 * f + w.
     */
    fun transform(before: FloatArray, now: FloatArray, type: Int, lines: FloatArray) {
        if (type == Mp3Blocks.SHORT) {
            for (band in 0 until 32) {
                val base = band * 18
                System.arraycopy(before, base, block, 0, 18)
                System.arraycopy(now, base, block, 18, 18)
                // Three windows of twelve samples, each half over the next, in the middle of the block.
                for (window in 0 until 3) {
                    val from = 6 + 6 * window
                    for (k in 0 until 6) {
                        val row = k * 12
                        var sum = 0f
                        for (i in 0 until 12) sum += block[from + i] * SHORT_TRANSFORM[row + i]
                        lines[base + 3 * k + window] = sum
                    }
                }
            }
            // Short windows are too coarse in pitch for the butterflies: the format leaves them out.
            return
        }
        val table = LONG_TRANSFORMS[type]
        for (band in 0 until 32) {
            val base = band * 18
            System.arraycopy(before, base, block, 0, 18)
            System.arraycopy(now, base, block, 18, 18)
            for (k in 0 until 18) {
                val row = k * 36
                var sum = 0f
                for (i in 0 until 36) sum += block[i] * table[row + i]
                lines[base + k] = sum
            }
        }
        for (band in 0 until 31) {
            val edge = band * 18 + 18
            for (i in 0 until 8) {
                val below = lines[edge - 1 - i]
                val above = lines[edge + i]
                lines[edge - 1 - i] = below * CS[i] + above * CA[i]
                lines[edge + i] = above * CS[i] - below * CA[i]
            }
        }
    }

    private companion object {
        val ANALYSIS_WINDOW = FloatArray(512) { Mp3Tables.WINDOW[it] / 32f }

        val MATRIX = FloatArray(32 * 64) { index ->
            val band = index / 64
            val k = index % 64
            cos((2 * band + 1) * (k - 16) * PI / 64).toFloat()
        }

        /** The long window, the one that leads to short ones, none, and the one that leads back, by a block's type. */
        private fun window(type: Int, i: Int): Double = when (type) {
            Mp3Blocks.START -> when {
                i < 18 -> sin(PI / 36 * (i + 0.5))
                i < 24 -> 1.0
                i < 30 -> sin(PI / 12 * (i - 18 + 0.5))
                else -> 0.0
            }
            Mp3Blocks.STOP -> when {
                i < 6 -> 0.0
                i < 12 -> sin(PI / 12 * (i - 6 + 0.5))
                i < 18 -> 1.0
                else -> sin(PI / 36 * (i + 0.5))
            }
            else -> sin(PI / 36 * (i + 0.5))
        }

        /** For each type with one window over the block: the window and the transform's cosines in one, scaled as the decoder's inverse expects. */
        val LONG_TRANSFORMS = Array(4) { type ->
            FloatArray(18 * 36) { index ->
                val k = index / 36
                val i = index % 36
                (window(type, i) * cos(PI / 72 * (2 * i + 19) * (2 * k + 1)) / 9).toFloat()
            }
        }

        /** The same for one of the three short windows, twelve samples long. */
        val SHORT_TRANSFORM = FloatArray(6 * 12) { index ->
            val k = index / 12
            val i = index % 12
            (sin(PI / 12 * (i + 0.5)) * cos(PI / 24 * (2 * i + 7) * (2 * k + 1)) / 3).toFloat()
        }

        private val C = doubleArrayOf(-0.6, -0.535, -0.33, -0.185, -0.095, -0.041, -0.0142, -0.0037)
        val CS = FloatArray(8) { (1 / sqrt(1 + C[it] * C[it])).toFloat() }
        val CA = FloatArray(8) { (C[it] / sqrt(1 + C[it] * C[it])).toFloat() }
    }
}
