package com.acegears.drifter.core.common.mp3

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One channel's way from samples to the 576 spectral lines of a granule, as the standard lays
 * it down for long blocks: the 32-band filter bank, a transform of each band over this granule
 * and the one before, and the butterflies between neighbouring bands that undo what the
 * filters' overlap would otherwise put into the wrong band. It remembers the sound before, so
 * one instance serves one channel from its first sample to its last.
 */
internal class Mp3Analysis {
    private val history = FloatArray(512)
    private val folded = FloatArray(64)
    private var previous = FloatArray(32 * 18)
    private var current = FloatArray(32 * 18)
    private val block = FloatArray(36)

    /** Takes 576 samples between -1 and 1 and gives the granule's 576 lines. */
    fun granule(input: FloatArray, lines: FloatArray) {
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
                current[band * 18 + slot] = if (band and 1 == 1 && slot and 1 == 1) -sum else sum
            }
        }
        for (band in 0 until 32) {
            val base = band * 18
            System.arraycopy(previous, base, block, 0, 18)
            System.arraycopy(current, base, block, 18, 18)
            for (k in 0 until 18) {
                val row = k * 36
                var sum = 0f
                for (i in 0 until 36) sum += block[i] * TRANSFORM[row + i]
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
        val swap = previous
        previous = current
        current = swap
    }

    private companion object {
        val ANALYSIS_WINDOW = FloatArray(512) { Mp3Tables.WINDOW[it] / 32f }

        val MATRIX = FloatArray(32 * 64) { index ->
            val band = index / 64
            val k = index % 64
            cos((2 * band + 1) * (k - 16) * PI / 64).toFloat()
        }

        /** The window of a long block and the transform's cosines in one, scaled as the decoder's inverse expects. */
        val TRANSFORM = FloatArray(18 * 36) { index ->
            val k = index / 36
            val i = index % 36
            (sin(PI / 36 * (i + 0.5)) * cos(PI / 72 * (2 * i + 19) * (2 * k + 1)) / 9).toFloat()
        }

        private val C = doubleArrayOf(-0.6, -0.535, -0.33, -0.185, -0.095, -0.041, -0.0142, -0.0037)
        val CS = FloatArray(8) { (1 / sqrt(1 + C[it] * C[it])).toFloat() }
        val CA = FloatArray(8) { (C[it] / sqrt(1 + C[it] * C[it])).toFloat() }
    }
}
