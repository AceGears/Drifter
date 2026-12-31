package com.acegears.drifter.media.dsp

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The short fade when music is paused and when it goes on again: the sound goes down
 * before the player stops and comes up after it has started, instead of being cut. It is
 * a level from 0 to 1 that moves in a straight line with the clock, and a loudness made
 * from the level; the level is what is kept, so a fade caught part-way (Play pressed
 * while the sound is still going down) turns round from where it is.
 */
object PlayFade {
    const val MAX_MS = 1_000
    const val STEP_MS = 50

    /** Below this there is nothing to hear, and so nothing to fade. */
    private const val SILENT = 0.02f

    /** A length as it may be chosen: none, or a number of steps up to the longest. */
    fun tidy(ms: Int): Int = ((ms.coerceIn(0, MAX_MS) + STEP_MS / 2) / STEP_MS) * STEP_MS

    /** How long it takes from [from] to [to] when a whole fade takes [lengthMs]: its share of it. */
    fun spanMs(from: Float, to: Float, lengthMs: Int): Long = (abs(to - from) * lengthMs.coerceAtLeast(0)).roundToLong()

    /** The level [elapsedMs] after a fade from [from] to [to] began; [to] once its time is over. */
    fun levelAt(from: Float, to: Float, elapsedMs: Long, lengthMs: Int): Float {
        val span = spanMs(from, to, lengthMs)
        return when {
            span <= 0 || elapsedMs >= span -> to
            elapsedMs <= 0 -> from
            else -> from + (to - from) * elapsedMs / span
        }
    }

    /** The loudness at a level: its square, which moves less near silence, where the ear hears small steps. */
    fun gain(level: Float): Float {
        val kept = level.coerceIn(0f, 1f)
        return kept * kept
    }

    /** Whether there is a fade to make: a length is set, and what plays at [volume] and [level] can be heard. */
    fun worthIt(lengthMs: Int, volume: Float, level: Float): Boolean = lengthMs > 0 && volume * gain(level) > SILENT

    /** "Off", "0.2 seconds", "1 second". */
    fun inWords(ms: Int): String {
        if (ms <= 0) return "Off"
        if (ms == 1_000) return "1 second"
        val part = (ms % 1_000).toString().padStart(3, '0').trimEnd('0')
        return "${ms / 1_000}" + (if (part.isEmpty()) "" else ".$part") + " seconds"
    }
}
