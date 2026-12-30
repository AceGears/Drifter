package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * Where the moving parts of the visualizers are at a moment: particles, a record's turn,
 * waves of light. Everything is worked out from two clocks that the drawing side keeps
 * ([travelStep] and [spinSpeed] say how they advance), so nothing here remembers anything
 * and the same clock always gives the same picture.
 */
object VisualizerMotion {
    /** How many waves the Light waves style draws. */
    const val LIGHT_WAVES = 3

    private const val DRIFT = 0.12f
    private const val GOLDEN_ANGLE = 137.50776f
    private const val SPIN_UP_SECONDS = 0.45f
    private const val SPIN_DOWN_SECONDS = 1f
    private const val DEGREES_PER_SECOND = 200f
    private val waveCycles = floatArrayOf(1f, 1.5f, 2.2f)
    private val waveSpeeds = floatArrayOf(0.11f, -0.17f, 0.23f)
    private val waveOffsets = floatArrayOf(0f, 2.1f, 4.4f)

    private fun frac(value: Float): Float = (value - floor(value)).coerceIn(0f, 0.99999f)

    /**
     * How far the movement clock goes on in [dtSeconds] at loudness [level] (0 to 1): it never
     * stands still, so that a quiet passage still moves, and goes fastest when the sound is loudest.
     */
    fun travelStep(level: Float, dtSeconds: Float): Float =
        dtSeconds.coerceAtLeast(0f) * (DRIFT + (1f - DRIFT) * level.coerceIn(0f, 1f))

    /** The direction particle [index] flies in, in degrees: each a golden angle on from the last, so no two share one. */
    fun particleAngle(index: Int): Float = frac(index * GOLDEN_ANGLE / 360f) * 360f

    /**
     * How far out particle [index] is at movement clock [travel]: 0 at the middle to just under
     * 1 at the rim, where it starts again. Each has its own start and its own pace.
     */
    fun particleDistance(index: Int, travel: Float): Float {
        val start = frac(index * 0.618034f)
        val pace = 0.35f + 0.3f * frac(index * 0.754877f)
        return frac(start + travel * pace)
    }

    /** How clearly a particle at [distance] is seen (0 to 1): it appears quickly, and fades out over the outer half of its way. */
    fun particleFade(distance: Float): Float {
        val at = distance.coerceIn(0f, 1f)
        val appearing = (at / 0.15f).coerceAtMost(1f)
        val leaving = if (at <= 0.5f) 1f else 1f - ((at - 0.5f) * 2f) * ((at - 0.5f) * 2f)
        return (appearing * leaving).coerceIn(0f, 1f)
    }

    /** How far a record has turned after [spinSeconds] at full speed (33⅓ turns a minute), in degrees from 0 to 360. */
    fun vinylDegrees(spinSeconds: Float): Float = frac(spinSeconds * DEGREES_PER_SECOND / 360f) * 360f

    /**
     * The record's speed (0 at rest, 1 at full speed) after [dtSeconds]: with sound it runs up
     * to speed in about a second, without it it slows down more gently and stops.
     */
    fun spinSpeed(speed: Float, heard: Boolean, dtSeconds: Float): Float {
        val dt = dtSeconds.coerceAtLeast(0f)
        val now = speed.coerceIn(0f, 1f)
        return if (heard) now + (1f - now) * (1f - exp(-dt / SPIN_UP_SECONDS)) else now * exp(-dt / SPIN_DOWN_SECONDS)
    }

    /**
     * The height (-1 to 1) of light wave [wave] at [x] (0 at the left edge to 1 at the right)
     * at movement clock [phase]. The waves have different lengths and drift at different
     * paces, two one way and one the other, so they keep crossing each other.
     */
    fun waveHeight(x: Float, wave: Int, phase: Float): Float {
        val which = wave.coerceIn(0, LIGHT_WAVES - 1)
        val turn = 2f * PI.toFloat()
        val main = sin(turn * (x * waveCycles[which] + phase * waveSpeeds[which]) + waveOffsets[which])
        val ripple = sin(turn * (x * waveCycles[which] * 2.3f - phase * waveSpeeds[which] * 0.6f))
        return (0.82f * main + 0.15f * ripple).coerceIn(-1f, 1f)
    }
}
