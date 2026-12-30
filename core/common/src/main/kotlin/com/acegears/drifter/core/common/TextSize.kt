package com.acegears.drifter.core.common

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A text size of Drifter's own, laid on top of the font size the phone is set to: a factor
 * from a short list. Together the two never go past [MAX_TOGETHER], the largest Android
 * itself offers and the largest Drifter's screens have been checked at.
 */
object TextSize {
    const val DEFAULT = 1f
    val STEPS = listOf(0.85f, DEFAULT, 1.15f, 1.3f)
    const val MAX_TOGETHER = 2f

    /** Below this text is not readable; Drifter does not make it smaller than this by its own doing. */
    private const val MIN_TOGETHER = 0.7f

    /** The size on the list nearest to [saved]; the default for something that is no number. */
    fun nearest(saved: Float): Float = if (saved.isNaN()) DEFAULT else STEPS.minByOrNull { abs(it - saved) } ?: DEFAULT

    /**
     * The font scale Drifter's text is drawn at when the phone's is [phoneScale] and
     * [chosen] is the size chosen in Drifter. The default leaves the phone's exactly as it is.
     */
    fun applied(phoneScale: Float, chosen: Float): Float {
        val phone = if (phoneScale.isNaN() || phoneScale <= 0f) 1f else phoneScale
        val step = nearest(chosen)
        if (step == DEFAULT) return phone
        return (phone * step).coerceIn(min(MIN_TOGETHER, phone), max(MAX_TOGETHER, phone))
    }

    fun inWords(size: Float): String = when (STEPS.indexOf(nearest(size))) {
        0 -> "Smaller (85 %)"
        1 -> "As the phone has it (100 %)"
        2 -> "Larger (115 %)"
        else -> "Largest (130 %)"
    }
}
