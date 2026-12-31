package com.acegears.drifter.core.common

import kotlin.math.roundToInt

/**
 * The picture a widget's rounded background is drawn as where Android cannot round a
 * widget's corners itself (before Android 12): its size in points and its corners' radius.
 * It is stretched to the widget, so it need not be as fine as the screen: a plate is one
 * flat colour with nothing in it but its corners.
 */
data class WidgetPlate(val width: Int, val height: Int, val radius: Float) {
    companion object {
        /** As fine as the screen, but no finer than this many points a dp. */
        private const val FINEST = 2f

        /** The longer side at most: a widget's pictures are sent to the launcher whole, every time it is drawn. */
        private const val LONGEST = 400f

        fun of(widthDp: Float, heightDp: Float, radiusDp: Int, density: Float): WidgetPlate {
            val wide = if (widthDp.isFinite() && widthDp > 0f) widthDp else 1f
            val high = if (heightDp.isFinite() && heightDp > 0f) heightDp else 1f
            val fine = if (density.isFinite() && density > 0f) density else 1f
            val scale = minOf(fine, FINEST, LONGEST / maxOf(wide, high))
            val width = (wide * scale).roundToInt().coerceAtLeast(1)
            val height = (high * scale).roundToInt().coerceAtLeast(1)
            // Never more than half the shorter side: beyond that a corner would cut into the one beside it.
            val radius = (radiusDp.coerceAtLeast(0) * scale).coerceAtMost(minOf(width, height) / 2f)
            return WidgetPlate(width, height, radius)
        }
    }
}
