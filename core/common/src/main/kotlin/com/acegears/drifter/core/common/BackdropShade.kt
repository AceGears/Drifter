package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How much of a theme's background colour must lie over a picture the user chose as
 * a background for the screens' words to stay readable on it. The shade is the share of
 * the background colour in what is seen: 0 is the picture alone, 1 the plain background.
 *
 * The rule: over every part of the picture handed in, primary and secondary text keep
 * [TEXT_CONTRAST] and the accent keeps [ACCENT_CONTRAST] (WCAG AA for text and for
 * controls). It is a rule about the parts handed in: a detail finer than those is not seen
 * by it, and text on a card or a bar is not affected, because those are not see-through.
 */
object BackdropShade {
    const val TEXT_CONTRAST = 4.5
    const val ACCENT_CONTRAST = 3.0
    private const val STEPS = 100

    /** One step more than the arithmetic asks for: the screen rounds its own mixing. */
    private const val ALLOWANCE = 1

    private val linear = DoubleArray(256) { value ->
        val v = value / 255.0
        if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    /** What is seen where [picture] lies under [background] laid on at [shade], channel by channel, as a screen mixes them. */
    fun shaded(picture: Int, background: Int, shade: Float): Int {
        val share = if (shade.isNaN()) 1f else shade.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val under = (picture shr shift) and 0xFF
            val over = (background shr shift) and 0xFF
            return (under + (over - under) * share).roundToInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Whether the rule holds over one part of the picture, [sample], at [shade]. */
    fun keeps(background: Int, textPrimary: Int, textSecondary: Int, accent: Int, sample: Int, shade: Float): Boolean {
        val behind = luminance(shaded(sample, background, shade))
        return ratio(luminance(textPrimary), behind) >= TEXT_CONTRAST &&
            ratio(luminance(textSecondary), behind) >= TEXT_CONTRAST &&
            ratio(luminance(accent), behind) >= ACCENT_CONTRAST
    }

    /**
     * The smallest shade, in hundredths, from which on (at it and at every deeper one) the
     * rule holds over every one of [samples]; none for a picture that does no harm, and all
     * of it when the colours do not keep the rule on the plain background either, where no
     * shade can help.
     */
    fun needed(background: Int, textPrimary: Int, textSecondary: Int, accent: Int, samples: IntArray): Float {
        val primary = luminance(textPrimary)
        val secondary = luminance(textSecondary)
        val mark = luminance(accent)
        fun kept(behind: Double) =
            ratio(primary, behind) >= TEXT_CONTRAST && ratio(secondary, behind) >= TEXT_CONTRAST && ratio(mark, behind) >= ACCENT_CONTRAST
        if (!kept(luminance(background))) return 1f
        // From the deep end: the first shade at which some part breaks the rule is the deepest
        // that does, whatever the colours do in between.
        for (step in STEPS - 1 downTo 0) {
            val shade = step / STEPS.toFloat()
            for (sample in samples) {
                if (!kept(luminance(shaded(sample, background, shade)))) return min(1f, (step + 1 + ALLOWANCE) / STEPS.toFloat())
            }
        }
        return 0f
    }

    private fun luminance(rgb: Int): Double =
        0.2126 * linear[(rgb shr 16) and 0xFF] + 0.7152 * linear[(rgb shr 8) and 0xFF] + 0.0722 * linear[rgb and 0xFF]

    private fun ratio(a: Double, b: Double): Double = (max(a, b) + 0.05) / (min(a, b) + 0.05)
}

/** A part of a picture, in the picture's own points. */
data class PicturePart(val left: Int, val top: Int, val width: Int, val height: Int)

/** Which part of a picture is shown when it must fill an area of another shape: the middle, with one side used whole. */
object BackdropCrop {
    fun toFill(pictureWidth: Int, pictureHeight: Int, areaWidth: Int, areaHeight: Int): PicturePart {
        val pw = pictureWidth.coerceAtLeast(1)
        val ph = pictureHeight.coerceAtLeast(1)
        if (areaWidth <= 0 || areaHeight <= 0) return PicturePart(0, 0, pw, ph)
        // Compared crosswise, in whole numbers: is the picture wider than the area, for its height?
        return if (pw.toLong() * areaHeight >= ph.toLong() * areaWidth) {
            val width = Math.round(ph.toDouble() * areaWidth / areaHeight).toInt().coerceIn(1, pw)
            PicturePart((pw - width) / 2, 0, width, ph)
        } else {
            val height = Math.round(pw.toDouble() * areaHeight / areaWidth).toInt().coerceIn(1, ph)
            PicturePart(0, (ph - height) / 2, pw, height)
        }
    }
}
