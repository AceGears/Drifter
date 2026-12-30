package com.acegears.drifter.core.common

/**
 * A sleep timer as a rule: when it ends, how much is left, and that in words. The clock is
 * handed in, so nothing here waits. Whoever runs it pauses playback when it [isOver].
 */
data class SleepTimer(val endsAtMs: Long) {

    fun leftMs(nowMs: Long): Long = (endsAtMs - nowMs).coerceAtLeast(0)

    fun isOver(nowMs: Long): Boolean = nowMs >= endsAtMs

    /**
     * What is left, for a line on screen: whole minutes while a minute or more is left, rounded
     * up so that it never says less than there is; seconds in the last minute.
     */
    fun inWords(nowMs: Long): String {
        val left = leftMs(nowMs)
        if (left == 0L) return "Stopping"
        if (left < 60_000) return "Stops in ${(left + 999) / 1_000} s"
        val minutes = (left + 59_999) / 60_000
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0L -> "Stops in $minutes min"
            rest == 0L -> "Stops in $hours h"
            else -> "Stops in $hours h $rest min"
        }
    }

    companion object {
        const val MAX_MINUTES = 240

        /** The lengths offered; any other up to [MAX_MINUTES] is a timer too. */
        val CHOICES_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90, 120)

        /** A timer set at [nowMs] for [minutes]; none for no minutes, and never longer than [MAX_MINUTES]. */
        fun startingAt(nowMs: Long, minutes: Int): SleepTimer? =
            if (minutes < 1) null else SleepTimer(nowMs + minutes.coerceAtMost(MAX_MINUTES) * 60_000L)

        /** A length as a choice is named: "15 minutes", "1 hour 30 minutes". */
        fun choiceInWords(minutes: Int): String {
            val hours = minutes / 60
            val rest = minutes % 60
            val hourWords = if (hours == 1) "1 hour" else "$hours hours"
            val minuteWords = if (rest == 1) "1 minute" else "$rest minutes"
            return when {
                hours == 0 -> minuteWords
                rest == 0 -> hourWords
                else -> "$hourWords $minuteWords"
            }
        }
    }
}
