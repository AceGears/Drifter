package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportEta
import com.acegears.drifter.core.common.ExportPace
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the time-left estimate is worth on a real export. A minute of video is exported at
 * twice its speed (so every frame is encoded anew) and each figure the engine reports is
 * noted with the clock, exactly as the export queue does. Afterwards every estimate that
 * was given is set against how long the figures really took to reach the end, which is
 * what a pace can know: each must be within three times of it, two seconds either way.
 * Where the export ran fifteen seconds or more, something must have been said before six
 * tenths of that time had gone.
 *
 * What a pace cannot know is how long the export goes on after its figures have reached
 * the end (the file being closed, the coders let go of). That time is measured and written
 * into the job's test reports, and where it is more than three seconds the system's own
 * log of those seconds is written beside it: on the Android 11 emulator it has been twenty
 * seconds at every export, and what the phone was doing meanwhile is what is not known.
 */
@RunWith(AndroidJUnit4::class)
class ExportEstimateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class Report(val atMs: Long, val percent: Int, val leftMs: Long?)

    private fun seconds(ms: Long) = "${ms / 100 / 10.0} s"

    /** The system log's lines stamped between two moments of the phone's clock, as the shell sees them. */
    private fun systemLogBetween(fromWallMs: Long, toWallMs: Long): List<String> {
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

    @Test
    fun theTimeLeftSaidDuringAnExportIsNearWhatWasReallyLeft() {
        val source = TestMedia.scratch(context, "estimate-source.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(source, 320, 240, frames = 1_800))
        val clip = Clip(source.name, Uri.fromFile(source).toString(), source.name, 60_000, 0, 60_000, width = 320, height = 240, speed = 2f)
        val project = Project("estimate-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip))
        val output = TestMedia.scratch(context, "estimate-out.mp4")

        val reports = mutableListOf<Report>()
        var pace = ExportPace()
        val began = SystemClock.elapsedRealtime()
        val outcome = runBlocking {
            withTimeout(300_000) {
                ExportEngine(context).run(project, output) { percent ->
                    val now = SystemClock.elapsedRealtime()
                    pace = ExportEta.note(pace, percent, now)
                    reports += Report(now, percent, ExportEta.leftMs(pace, now))
                }
            }
        }
        val ended = SystemClock.elapsedRealtime()
        val endedWall = System.currentTimeMillis()
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val tookMs = ended - began
        // When the figures reached the end; an export too quick to report it did so as it ended.
        val full = reports.firstOrNull { it.percent >= 100 }?.atMs ?: ended
        val afterFull = ended - full
        val said = reports.filter { it.leftMs != null }
        val lines = mutableListOf(
            "The export took ${seconds(tookMs)}; ${reports.size} figures were reported, ${said.size} of them with a time left.",
            "Its figures reached the end after ${seconds(full - began)}; it went on for ${seconds(afterFull)} after that. Outcome: $outcome.",
        )
        for (share in listOf(25, 50, 75, 90)) {
            val at = began + (full - began) * share / 100
            val report = said.lastOrNull { it.atMs <= at }
            lines += if (report == null) {
                "At $share % of the way to the end of its figures: nothing was said yet."
            } else {
                "At $share % of the way to the end of its figures: ${report.percent} % done, \"${ExportEta.inWords(report.leftMs)}\" " +
                    "(${seconds(report.leftMs!!)} said, ${seconds(full - report.atMs)} were really left)."
            }
        }
        if (afterFull > 3_000) {
            // What the phone was doing between the last figure and the end, in its own words.
            val log = systemLogBetween(endedWall - afterFull - 500, endedWall + 200)
            lines += "The system log of those ${seconds(afterFull)} (${log.size} lines; the first and the last sixty):"
            lines += if (log.size <= 120) log else log.take(60) + listOf("… ${log.size - 120} lines left out …") + log.takeLast(60)
        }
        TestMedia.writeReport(context, "export-estimate.txt", lines.joinToString("\n"))
        output.delete()
        source.delete()
        val summary = lines.take(6).joinToString(" | ")

        // The figures only go up and stay in range.
        assertTrue("figures: ${reports.map { it.percent }}", reports.zipWithNext().all { (a, b) -> b.percent >= a.percent })
        assertTrue("figures: ${reports.map { it.percent }}", reports.all { it.percent in 0..100 })
        // Every estimate given is within three times of how long the figures still took, two seconds either way.
        val off = said.filter { report ->
            val truly = full - report.atMs
            report.leftMs!! < 0 || report.leftMs > truly * 3 + 2_000 || report.leftMs < truly / 3 - 2_000
        }
        assertTrue("${off.size} of ${said.size} estimates were far off. $summary", off.isEmpty())
        // Long enough to estimate early: something was said before six tenths of the time had gone.
        if (full - began >= 15_000) {
            assertTrue(summary, said.isNotEmpty() && said.first().atMs <= began + (full - began) * 6 / 10)
        }
    }
}
