package com.acegears.drifter.core.common

/** A theme's colours (without alpha) after being pulled apart for high contrast. */
data class ContrastColors(
    val background: Int,
    val surface: Int,
    val surfaceRaised: Int,
    /** For all text and for outlines: white on a dark theme, black on a light one. */
    val text: Int,
    /** The theme's accents, in the order given, each with the colour for text drawn on it. */
    val accents: List<AccentPair>,
)

/**
 * The high-contrast form of a theme. Text becomes pure white or black; each surface is
 * moved away from the text, and each accent towards it, only as far as needed for seven
 * to one (WCAG AAA) between text and surface, accent and surface, and an accent and the
 * text on it. A theme keeps its character as far as that allows.
 */
object HighContrast {
    const val MIN_CONTRAST = 7.0
    private const val STEPS = 40
    private const val STEP = 0.1

    fun of(isDark: Boolean, background: Int, surface: Int, surfaceRaised: Int, accents: List<Int>): ContrastColors {
        val text = if (isDark) 0xFFFFFF else 0x000000
        val away = if (isDark) 0x000000 else 0xFFFFFF
        val surfaces = listOf(background, surface, surfaceRaised).map { moved(it and 0xFFFFFF, towards = away) { DominantColor.contrast(text, it) >= MIN_CONTRAST } }
        val pairs = accents.map { wanted ->
            val accent = moved(wanted and 0xFFFFFF, towards = text) { candidate -> surfaces.all { DominantColor.contrast(candidate, it) >= MIN_CONTRAST } }
            // An accent that light (or that dark) always carries the opposite of the text colour.
            AccentPair(accent, away)
        }
        return ContrastColors(surfaces[0], surfaces[1], surfaces[2], text, pairs)
    }

    /** [colour] mixed step by step into [towards] until [enough] says so; [towards] itself at the last. */
    private fun moved(colour: Int, towards: Int, enough: (Int) -> Boolean): Int {
        var current = colour
        for (step in 0 until STEPS) {
            if (enough(current)) return current
            current = mix(current, towards, STEP)
        }
        return if (enough(current)) current else towards
    }

    private fun mix(from: Int, to: Int, amount: Double): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            // Rounded away from where it started, so that a step always moves.
            val moved = a + (b - a) * amount
            return (if (b > a) kotlin.math.ceil(moved) else kotlin.math.floor(moved)).toInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
