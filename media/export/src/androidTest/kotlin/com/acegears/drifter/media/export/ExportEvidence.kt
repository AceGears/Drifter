package com.acegears.drifter.media.export

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.testing.TestMedia
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the phone itself said while an export ran. An export that fails in the decoder or
 * the encoder gives the app one line; the reason is in the system's own log, which only
 * the shell may read. A failed export's last seconds of it go into the job's test reports.
 */
internal object ExportEvidence {
    /** The system log's lines stamped between two moments of the phone's clock, as the shell sees them. */
    fun systemLogBetween(fromWallMs: Long, toWallMs: Long): List<String> {
        val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
        val from = stamp.format(Date(fromWallMs))
        val to = stamp.format(Date(toWallMs))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val text = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("logcat -d -v threadtime -t 8000"))
            .bufferedReader().use { it.readText() }
        return text.lineSequence()
            .filter { it.length > 18 && it[2] == '-' && it.substring(0, 18) >= from && it.substring(0, 18) <= to }
            .map { it.take(230) }
            .toList()
    }

    /**
     * Called with an export's outcome before a test judges it. One that did not end well is
     * written down with what the system logged since it began: errors and warnings, and
     * whatever names a codec. Never fails a test by itself.
     */
    fun note(context: Context, name: String, outcome: ExportOutcome, beganWallMs: Long) {
        if (outcome is ExportOutcome.Done) return
        runCatching {
            val log = systemLogBetween(beganWallMs - 500, System.currentTimeMillis() + 200)
            val telling = log.filter { line ->
                " E " in line || " W " in line || " F " in line || CODEC_WORDS.any { line.contains(it, ignoreCase = true) }
            }
            val lines = listOf("Export \"$name\" did not end well: $outcome", "The system log since it began (${telling.size} of ${log.size} lines kept; the last 150):") +
                telling.takeLast(150)
            TestMedia.writeReport(context, "export-failed-${name.substringBeforeLast('.')}.txt", lines.joinToString("\n"))
        }
    }

    private val CODEC_WORDS = listOf("codec", "goldfish", "c2.", "omx", "avc", "surface", "egl", "gles")
}
