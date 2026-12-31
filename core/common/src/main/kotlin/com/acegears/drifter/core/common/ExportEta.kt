package com.acegears.drifter.core.common

/**
 * What has been seen of a running export's progress: the first figure reported and when,
 * and the figure showing now and when it first showed. Times are milliseconds of any clock
 * that only runs forward.
 */
data class ExportPace(
    val firstPercent: Int = -1,
    val firstAtMs: Long = 0,
    val percent: Int = -1,
    val percentAtMs: Long = 0,
)

/**
 * How long a running export still has, from the figures it reports. It is the rest at the
 * pace kept since the first figure: an average over the whole export so far, which does not
 * jump with every report. Nothing is said before there is enough to go by, and an export
 * that stands still is given more time, never less.
 */
object ExportEta {
    /** How long figures must have been coming, and how many points gained, before anything is said. */
    const val MIN_WATCHED_MS = 5_000L
    const val MIN_GAINED = 2

    /** [pace] after the export reported [percent] at [nowMs]. A figure below nothing says nothing; one that goes back starts again. */
    fun note(pace: ExportPace, percent: Int, nowMs: Long): ExportPace {
        if (percent < 0) return pace
        val figure = percent.coerceAtMost(100)
        return when {
            pace.firstPercent < 0 || figure < pace.percent -> ExportPace(figure, nowMs, figure, nowMs)
            figure > pace.percent -> pace.copy(percent = figure, percentAtMs = nowMs)
            else -> pace
        }
    }

    /** What is left at [nowMs], or null when it cannot be said yet or the export is written. */
    fun leftMs(pace: ExportPace, nowMs: Long): Long? {
        if (pace.firstPercent < 0 || pace.percent >= 100) return null
        val gained = pace.percent - pace.firstPercent
        val watched = pace.percentAtMs - pace.firstAtMs
        if (gained < MIN_GAINED || watched < MIN_WATCHED_MS) return null
        val spent = (nowMs - pace.percentAtMs).coerceAtLeast(0)
        // The point now being worked on is taking longer than a point took so far: the pace was
        // slower than thought. It is counted as if this point were just done, so what is left
        // grows while nothing moves instead of running down to nothing.
        if (spent * gained > watched) return (99L - pace.percent) * (watched + spent) / (gained + 1)
        return ((100L - pace.percent) * watched / gained - spent).coerceAtLeast(0)
    }

    /**
     * [leftMs] in words, in minutes and never in seconds, so that it does not change with
     * every report: "less than a minute left", "about 3 minutes left", and from an hour on
     * to the nearest five minutes, "about 1 hour 5 minutes left". Null for null.
     */
    fun inWords(leftMs: Long?): String? {
        if (leftMs == null) return null
        if (leftMs < 60_000) return "less than a minute left"
        val minutes = (leftMs + 30_000) / 60_000
        if (minutes < 60) return "about $minutes ${if (minutes == 1L) "minute" else "minutes"} left"
        val rounded = (leftMs + 150_000) / 300_000 * 5
        val hours = rounded / 60
        val rest = rounded % 60
        val hourWords = "$hours ${if (hours == 1L) "hour" else "hours"}"
        return if (rest == 0L) "about $hourWords left" else "about $hourWords $rest minutes left"
    }

    /**
     * A running export's line on the Exports screen. Figures that have reached the end while
     * the export has not are an export closing its file, which on some machines takes many
     * seconds: that is said, in place of a "100%" that does not end.
     */
    fun line(percent: Int, saving: Boolean, leftMs: Long?): String = when {
        saving -> "Saving the file"
        percent < 0 -> "Starting"
        percent >= 100 -> "Finishing the file"
        else -> listOfNotNull("Exporting, $percent%", inWords(leftMs)).joinToString(", ")
    }

    /** The same for the notification, which has its own bar: the figure and what is left; null before there is a figure. */
    fun brief(percent: Int, leftMs: Long?): String? = when {
        percent < 0 -> null
        percent >= 100 -> "Finishing"
        else -> listOfNotNull("$percent%", inWords(leftMs)).joinToString(" · ")
    }
}
