package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Finds the colour that best represents a piece of artwork and makes it usable as an
 * interface accent. Colours are plain `0xRRGGBB` ints so this stays free of any UI toolkit.
 */
object DominantColor {

    /**
     * The most characteristic colour of [pixels] (ARGB). Pixels are grouped into coarse
     * colour buckets; vivid colours count for more than greys, so a small splash of colour
     * wins over a large dull background. Returns null if nothing opaque is present.
     */
    fun pick(pixels: IntArray): Int? {
        val weight = DoubleArray(BUCKETS)
        val count = IntArray(BUCKETS)
        val red = LongArray(BUCKETS)
        val green = LongArray(BUCKETS)
        val blue = LongArray(BUCKETS)
        for (pixel in pixels) {
            if ((pixel ushr 24) < MIN_ALPHA) continue
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val high = max(r, max(g, b))
            val low = min(r, min(g, b))
            val saturation = if (high == 0) 0.0 else (high - low) / high.toDouble()
            val bucket = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            weight[bucket] += 1 + SATURATION_BONUS * saturation
            count[bucket]++
            red[bucket] += r
            green[bucket] += g
            blue[bucket] += b
        }
        var best = -1
        for (bucket in 0 until BUCKETS) {
            if (count[bucket] > 0 && (best < 0 || weight[bucket] > weight[best])) best = bucket
        }
        if (best < 0) return null
        val n = count[best]
        return ((red[best] / n).toInt() shl 16) or ((green[best] / n).toInt() shl 8) or (blue[best] / n).toInt()
    }

    /** WCAG contrast ratio between two colours, from 1 (identical) to 21 (black on white). */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /**
     * [color] moved towards white (on a dark background) or black (on a light one) just far
     * enough to reach [minContrast] against [background]. Unchanged if it already does.
     */
    fun readableOn(color: Int, background: Int, minContrast: Double = 4.5): Int {
        if (contrast(color, background) >= minContrast) return color
        val target = if (luminance(background) < 0.5) 0xFFFFFF else 0x000000
        for (step in 1..MIX_STEPS) {
            val mixed = mix(color, target, step / MIX_STEPS.toDouble())
            if (contrast(mixed, background) >= minContrast) return mixed
        }
        return target
    }

    private fun mix(from: Int, to: Int, amount: Double): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * amount).toInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val v = ((rgb shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private const val BUCKETS = 4096
    private const val MIN_ALPHA = 128
    private const val SATURATION_BONUS = 3.0
    private const val MIX_STEPS = 20
}

/** An accent colour and the colour of text or icons drawn on top of it, as RGB without alpha. */
data class AccentPair(val accent: Int, val onAccent: Int)

/**
 * Makes any colour the user picks usable as a theme accent: readable against the theme's
 * background, and able to carry readable text itself. Both meet WCAG AA (4.5 to 1).
 */
object AccentColors {
    const val DARK_TEXT = 0x14161A
    const val LIGHT_TEXT = 0xFFFFFF
    private const val MIN_CONTRAST = 4.5
    private const val STEPS = 40

    /** Ready-made accents on offer. */
    val PRESETS = listOf(0xFF6B5E, 0xFFB23E, 0x9BD64A, 0x3DD9A4, 0x2FC4C9, 0x5AA9FF, 0x7C83FF, 0xB07CFF, 0xFF6FB5, 0xC9CED6)

    /**
     * [wanted] as an accent on [background]. It is moved towards white (on a dark background)
     * or black (on a light one) only as far as needed for both contrasts to hold.
     */
    fun derive(wanted: Int, background: Int): AccentPair {
        // Contrast against black is (L + 0.05) / 0.05, which gives the background's luminance back.
        val backgroundIsDark = DominantColor.contrast(background, 0x000000) * 0.05 - 0.05 < 0.5
        val towards = if (backgroundIsDark) 0xFFFFFF else 0x000000
        var accent = DominantColor.readableOn(wanted and 0xFFFFFF, background and 0xFFFFFF, MIN_CONTRAST)
        for (step in 0 until STEPS) {
            if (DominantColor.contrast(accent, background) >= MIN_CONTRAST && bestTextContrast(accent) >= MIN_CONTRAST) break
            accent = if (step == STEPS - 1) towards else mix(accent, towards, 0.08)
        }
        return AccentPair(accent, textOn(accent))
    }

    /** A clear, saturated colour at [hueDegrees] round the colour wheel (0 red, 120 green, 240 blue). */
    fun fromHue(hueDegrees: Float): Int {
        val hue = ((hueDegrees % 360f) + 360f) % 360f / 60f
        val lightness = 0.55f
        val saturation = 0.75f
        val chroma = (1f - kotlin.math.abs(2f * lightness - 1f)) * saturation
        val x = chroma * (1f - kotlin.math.abs(hue % 2f - 1f))
        val m = lightness - chroma / 2f
        val (r, g, b) = when (hue.toInt()) {
            0 -> Triple(chroma, x, 0f)
            1 -> Triple(x, chroma, 0f)
            2 -> Triple(0f, chroma, x)
            3 -> Triple(0f, x, chroma)
            4 -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
        fun channel(value: Float): Int = ((value + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }

    /** Whichever of dark and light text reads better on [accent]. */
    fun textOn(accent: Int): Int =
        if (DominantColor.contrast(DARK_TEXT, accent) >= DominantColor.contrast(LIGHT_TEXT, accent)) DARK_TEXT else LIGHT_TEXT

    private fun bestTextContrast(accent: Int): Double =
        max(DominantColor.contrast(DARK_TEXT, accent), DominantColor.contrast(LIGHT_TEXT, accent))

    private fun mix(from: Int, to: Int, amount: Double): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * amount + 0.5).toInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
