package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A second-order filter section, normalised so that a0 = 1. */
data class BiquadCoefficients(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    /** Gain of the filter at [frequency], in decibels. Used by tests and to draw the response curve. */
    fun magnitudeDb(frequency: Double, sampleRate: Int): Double {
        val w = 2 * PI * frequency / sampleRate
        val numRe = b0 + b1 * cos(w) + b2 * cos(2 * w)
        val numIm = -(b1 * sin(w) + b2 * sin(2 * w))
        val denRe = 1 + a1 * cos(w) + a2 * cos(2 * w)
        val denIm = -(a1 * sin(w) + a2 * sin(2 * w))
        return 10 * log10((numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm))
    }
}

/**
 * Filter designs from Robert Bristow-Johnson's "Audio EQ Cookbook", the standard reference
 * for equaliser biquads.
 */
object BiquadDesign {

    /** A bell that boosts or cuts around [frequency]; [q] sets how narrow it is. */
    fun peaking(sampleRate: Int, frequency: Double, gainDb: Double, q: Double): BiquadCoefficients {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * frequency / sampleRate
        val alpha = sin(w0) / (2 * q)
        val cosW = cos(w0)
        val a0 = 1 + alpha / a
        return BiquadCoefficients(
            b0 = (1 + alpha * a) / a0,
            b1 = (-2 * cosW) / a0,
            b2 = (1 - alpha * a) / a0,
            a1 = (-2 * cosW) / a0,
            a2 = (1 - alpha / a) / a0,
        )
    }

    /** Raises or lowers everything below [frequency]. */
    fun lowShelf(sampleRate: Int, frequency: Double, gainDb: Double): BiquadCoefficients {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * frequency / sampleRate
        val cosW = cos(w0)
        val beta = 2 * sqrt(a) * shelfAlpha(w0)
        val a0 = (a + 1) + (a - 1) * cosW + beta
        return BiquadCoefficients(
            b0 = a * ((a + 1) - (a - 1) * cosW + beta) / a0,
            b1 = 2 * a * ((a - 1) - (a + 1) * cosW) / a0,
            b2 = a * ((a + 1) - (a - 1) * cosW - beta) / a0,
            a1 = -2 * ((a - 1) + (a + 1) * cosW) / a0,
            a2 = ((a + 1) + (a - 1) * cosW - beta) / a0,
        )
    }

    /** Raises or lowers everything above [frequency]. */
    fun highShelf(sampleRate: Int, frequency: Double, gainDb: Double): BiquadCoefficients {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * frequency / sampleRate
        val cosW = cos(w0)
        val beta = 2 * sqrt(a) * shelfAlpha(w0)
        val a0 = (a + 1) - (a - 1) * cosW + beta
        return BiquadCoefficients(
            b0 = a * ((a + 1) + (a - 1) * cosW + beta) / a0,
            b1 = -2 * a * ((a - 1) + (a + 1) * cosW) / a0,
            b2 = a * ((a + 1) + (a - 1) * cosW - beta) / a0,
            a1 = 2 * ((a - 1) - (a + 1) * cosW) / a0,
            a2 = ((a + 1) - (a - 1) * cosW - beta) / a0,
        )
    }

    /** Cookbook alpha for a shelf with slope S = 1, the steepest slope without overshoot. */
    private fun shelfAlpha(w0: Double): Double = sin(w0) / 2 * sqrt(2.0)
}

/** One filter with its own memory for each channel (transposed direct form II). */
internal class BiquadStage(channels: Int) {
    var coefficients: BiquadCoefficients? = null
    private val z1 = DoubleArray(channels)
    private val z2 = DoubleArray(channels)

    fun process(x: Double, channel: Int): Double {
        val c = coefficients ?: return x
        val y = c.b0 * x + z1[channel]
        z1[channel] = c.b1 * x - c.a1 * y + z2[channel]
        z2[channel] = c.b2 * x - c.a2 * y
        return y
    }

    fun reset() {
        z1.fill(0.0)
        z2.fill(0.0)
    }
}
