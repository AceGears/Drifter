package com.acegears.drifter.core.common

import kotlin.math.min

/** Fitting a line of text into the room it has by choosing its font scale. */
object TextFit {
    /**
     * The font scale, no larger than [scale], at which a line that is [widthAtScale] wide at
     * [scale] is no wider than [available]. Text width grows in step with the scale. The
     * result does not go below [floor] (text smaller than that is not readable), unless
     * [scale] already was.
     */
    fun scale(scale: Float, widthAtScale: Float, available: Float, floor: Float = 0.7f): Float {
        if (widthAtScale <= 0f || available <= 0f || widthAtScale <= available) return scale
        return (scale * available / widthAtScale).coerceAtLeast(min(floor, scale))
    }
}
