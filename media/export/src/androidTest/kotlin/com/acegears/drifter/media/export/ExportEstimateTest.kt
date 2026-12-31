package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportEta
import com.acegears.drifter.core.common.ExportPace
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the time-left estimate is worth on a real export. A minute of video is exported at
 * twice its speed (so every frame is encoded anew) and each figure the engine reports is
 * noted with the clock, exactly as the export queue does. Afterwards, when the export is
 * over and its true length known, every estimate that was given is set against what was
 * really left. The figures go into the job's test reports; what is asserted is what must
 * hold whatever the machine's speed: figures only go up, an estimate is never below
 * nothing, and where the export ran long enough for estimates in its second half, those are
 * not wildly off. An export too quick to estimate (under fifteen seconds) asserts the
 * first two only and says so in the report.
 */
@RunWith(AndroidJUnit4::class)
class ExportEstimateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class Report(val atMs: Long, val percent: Int, val leftMs: Long?)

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
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val tookMs = ended - began
        val said = reports.filter { it.leftMs != null }
        val lines = mutableListOf("The export took ${tookMs / 100 / 10.0} s; ${reports.size} figures were reported, ${said.size} of them with a time left.")
        for (share in listOf(25, 50, 75, 90)) {
            val at = began + tookMs * share / 100
            val report = said.lastOrNull { it.atMs <= at }
            lines += if (report == null) {
                "At $share % of its time: nothing was said yet."
            } else {
                "At $share % of its time: ${report.percent} % done, \"${ExportEta.inWords(report.leftMs)}\" " +
                    "(${report.leftMs!! / 100 / 10.0} s said, ${(ended - report.atMs) / 100 / 10.0} s were really left)."
            }
        }
        val estimable = tookMs >= 15_000
        if (!estimable) lines += "Too quick here for the estimate to be judged: only the order of the figures was checked."
        TestMedia.writeReport(context, "export-estimate.txt", lines.joinToString("\n"))
        output.delete()
        source.delete()

        // Whatever the speed: the figures only go up and stay in range, and what is said is never below nothing.
        assertTrue("figures: ${reports.map { it.percent }}", reports.zipWithNext().all { (a, b) -> b.percent >= a.percent })
        assertTrue("figures: ${reports.map { it.percent }}", reports.all { it.percent in 0..100 })
        assertTrue(lines.joinToString(" | "), said.all { it.leftMs!! >= 0 })
        if (!estimable) return

        // Long enough to estimate: something was said before most of the time had gone …
        assertTrue(lines.joinToString(" | "), said.isNotEmpty() && said.first().atMs <= began + tookMs * 6 / 10)
        // … and in the second half what was said was within three times of the truth, five seconds either way.
        val late = said.filter { it.atMs >= began + tookMs / 2 }
        val off = late.filter { report ->
            val truly = ended - report.atMs
            report.leftMs!! > truly * 3 + 5_000 || report.leftMs < truly / 3 - 5_000
        }
        assertTrue("${off.size} of ${late.size} late estimates were far off. " + lines.joinToString(" | "), off.isEmpty())
    }
}
