package com.acegears.drifter.core.common

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where a paused video goes when it is moved by one picture. Places are milliseconds; a
 * frame begins at a fraction of one, so the place handed back is rounded up to lie just
 * inside the frame meant: a player asked for it shows that frame and not the one before.
 */
object FrameStep {
    private const val ASSUMED_RATE = 30f

    /** The frame rate to count with: [told] when it makes sense (1 to 240 a second), otherwise thirty. */
    fun rate(told: Float): Float = if (told.isNaN() || told <= 0f) ASSUMED_RATE else told.coerceIn(1f, 240f)

    /** The place in the frame after the one [positionMs] is in; in the last frame when [durationMs] is known and reached. */
    fun forward(positionMs: Long, durationMs: Long, frameRate: Float): Long {
        val rate = rate(frameRate).toDouble()
        var target = index(positionMs, rate) + 1
        if (durationMs > 0) {
            val last = (ceil(durationMs * rate / 1000.0 - 1e-6).toLong() - 1).coerceAtLeast(0)
            target = minOf(target, last)
        }
        return start(target, rate)
    }

    /** The place in the frame before the one [positionMs] is in; the start when there is none. */
    fun back(positionMs: Long, frameRate: Float): Long {
        val rate = rate(frameRate).toDouble()
        return start((index(positionMs, rate) - 1).coerceAtLeast(0), rate)
    }

    private fun index(positionMs: Long, rate: Double): Long = floor(positionMs.coerceAtLeast(0) * rate / 1000.0 + 1e-6).toLong()

    private fun start(index: Long, rate: Double): Long = ceil(index * 1000.0 / rate - 1e-9).toLong()
}
