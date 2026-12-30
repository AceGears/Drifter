package com.acegears.drifter.core.common

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * Where the moving parts of a theme's ambience are at a clock's reading (seconds): embers,
 * stars, bands of aurora, ripples, a scan line, grain. Nothing here remembers anything, so
 * the same clock always gives the same picture and nothing is made per frame. Places are
 * fractions of the area: 0 to 1 across, 0 (top) to 1 (bottom) down.
 */
object AmbienceMotion {
    /**
     * The most of the background any ambience may cover, however its marks overlap. With it,
     * every theme that has an ambience keeps its text readable over it: `tools/check-contrast.py`
     * checks primary and secondary text against the background mixed this far towards each
     * colour an ambience is drawn in.
     */
    const val MAX_OPACITY = 0.16f

    const val EMBERS = 24
    const val STARS = 60
    const val AURORA_BANDS = 3
    const val RIPPLES = 5
    const val GRAINS = 40
    const val SCAN_SECONDS = 7f
    const val GRAIN_CHANGES_PER_SECOND = 12

    private fun frac(value: Float): Float = (value - floor(value)).coerceIn(0f, 0.99999f)

    /** How strongly a mark is drawn inside the ambience's own layer: [wanted] held to 0 to 1. */
    fun strength(wanted: Float): Float = if (wanted.isNaN()) 0f else wanted.coerceIn(0f, 1f)

    /** A number from 0 to just under 1 for [index], the same every time; another [salt] gives another scattering. */
    fun scatter(index: Int, salt: Int): Float {
        var h = index * -1640531535 + salt * -2048144789
        h = h xor (h ushr 15)
        h *= -2073254261
        h = h xor (h ushr 13)
        h *= -1028477387
        h = h xor (h ushr 16)
        return (h ushr 8) / 16_777_216f
    }

    /** How high ember [index] has risen: 0 on the ground to just under 1 at the top, where it starts again. */
    fun emberHeight(index: Int, clock: Float): Float = frac(scatter(index, 3) + clock * (0.055f + 0.07f * scatter(index, 4)))

    /** Where across ember [index] is: its own place, swaying a little as it rises. */
    fun emberX(index: Int, clock: Float): Float = (scatter(index, 5) + 0.04f * sin(clock * 0.9f + index)).coerceIn(0f, 1f)

    /** How brightly an ember at [height] glows: it lights up just off the ground and dies away towards the top. */
    fun emberGlow(height: Float): Float {
        val at = height.coerceIn(0f, 1f)
        return ((at / 0.08f).coerceAtMost(1f) * (1f - at)).coerceIn(0f, 1f)
    }

    /** How bright star [index] is now, 0 to 1: each twinkles at its own pace and is never out altogether. */
    fun starTwinkle(index: Int, clock: Float): Float =
        (0.62f + 0.38f * sin(clock * (0.5f + 1.2f * scatter(index, 9)) + 2f * PI.toFloat() * scatter(index, 10))).coerceIn(0f, 1f)

    /** How far down the middle of aurora band [band] lies at [x]: the bands hang in the upper half and drift slowly. */
    fun auroraLine(x: Float, band: Int, clock: Float): Float {
        val which = band.coerceIn(0, AURORA_BANDS - 1)
        val turn = 2f * PI.toFloat()
        val drift = auroraDrift[which]
        val wave = 0.07f * sin(turn * x * auroraCycles[which] + clock * drift + which * 2.1f)
        val ripple = 0.03f * sin(turn * x * 2.7f - clock * drift * 0.5f)
        return (0.18f + 0.12f * which + wave + ripple).coerceIn(0.05f, 0.6f)
    }

    /** How wide ripple [index] has grown: 0 where it began to just under 1 at its widest, where it begins again. */
    fun rippleSize(index: Int, clock: Float): Float = frac(scatter(index, 6) + clock * (0.08f + 0.1f * scatter(index, 7)))

    /** How clearly a ripple of [size] is seen: clear when small, gone at its widest. */
    fun rippleFade(size: Float): Float {
        val left = 1f - size.coerceIn(0f, 1f)
        return left * left
    }

    /** How far down the screen the moving scan line is: top to bottom every [SCAN_SECONDS]. */
    fun scanSweep(clock: Float): Float = frac(clock.coerceAtLeast(0f) / SCAN_SECONDS)

    private fun grainMoment(clock: Float): Int = floor(clock.coerceAtLeast(0f) * GRAIN_CHANGES_PER_SECOND).toInt()

    /** Where across speck [index] of the grain is: it holds still for a moment, then is somewhere else. */
    fun grainX(index: Int, clock: Float): Float = scatter(index + 1_000 * grainMoment(clock), 8)

    fun grainY(index: Int, clock: Float): Float = scatter(index + 1_000 * grainMoment(clock), 11)

    private val auroraCycles = floatArrayOf(0.8f, 1.3f, 1.9f)
    private val auroraDrift = floatArrayOf(0.12f, -0.09f, 0.07f)
}
