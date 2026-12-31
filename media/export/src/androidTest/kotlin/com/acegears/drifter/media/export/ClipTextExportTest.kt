package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipText
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Text on a clip, measured on the exported file. Large white letters are put over the dark
 * top left quarter of a still picture; the brightness of that part of the frame is read back
 * before, during and after the text's time, and of another quarter where no text is.
 */
@RunWith(AndroidJUnit4::class)
class ClipTextExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private lateinit var picture: File

    @Before
    fun makeTheSource() {
        picture = TestMedia.scratch(context, "text-quarters.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(picture, 320, 240, frames = 90, quadrants = true))
    }

    private fun clip(id: String, startMs: Long, endMs: Long) =
        Clip(id, Uri.fromFile(picture).toString(), picture.name, 3_000, startMs, endMs, width = 320, height = 240)

    /** Two lines of wide letters over the middle of the top left quarter, a fifth of the frame high each. */
    private fun withLetters(project: Project, clipId: String, fromMs: Long, toMs: Long, colour: Int = ClipText.WHITE): Project =
        ProjectEditor.changeText(ProjectEditor.addText(project, clipId, "t1", "MMMM\nMMMM"), clipId, "t1") {
            it.copy(fromMs = fromMs, toMs = toMs, x = 0.25f, y = 0.25f, size = 0.2f, colour = colour)
        }

    private fun export(project: Project, name: String): File = runBlocking {
        val output = TestMedia.scratch(context, name)
        val began = System.currentTimeMillis()
        val outcome = withTimeout(180_000) { engine.run(project, output) {} }
        ExportEvidence.note(context, name, outcome, began)
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        assertNull(ExportCheck.problem(output, expectPicture = true))
        output
    }

    /** The brightness round the middle of the top left quarter, where the letters are put. */
    private fun whereTheTextIs(file: File, atMs: Long): Int {
        val found = TestMedia.areaBrightness(file, atMs, x = 0.25f, y = 0.25f, reach = 0.1f)
        assumeTrue("this device gives no frame to look at", found != null)
        return found!!
    }

    /** The brightness round the middle of the bottom left quarter, where nothing is put. */
    private fun elsewhere(file: File, atMs: Long): Int {
        val found = TestMedia.areaBrightness(file, atMs, x = 0.25f, y = 0.75f, reach = 0.1f)
        assumeTrue("this device gives no frame to look at", found != null)
        return found!!
    }

    @Test
    fun aTextIsDrawnWhereItWasPutAndOnlyDuringItsTime() {
        val project = Project("text-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip("a", 0, 3_000)))
        val output = export(withLetters(project, "a", fromMs = 1_000, toMs = 2_000), "with-text.mp4")
        val before = whereTheTextIs(output, 500)
        val during = whereTheTextIs(output, 1_500)
        val after = whereTheTextIs(output, 2_500)
        val text = "where the text is: $before, $during, $after; elsewhere: ${elsewhere(output, 500)}, ${elsewhere(output, 1_500)}"
        assertTrue(text, before < 90 && after < 90)
        // Thin letters cover about a sixth of the measured part: 24 became 61 on every emulator.
        assertTrue(text, during > before + 25)
        // The rest of the picture is as it was.
        assertTrue(text, kotlin.math.abs(elsewhere(output, 1_500) - elsewhere(output, 500)) < 15)
    }

    @Test
    fun aTextOnALaterClipKeepsTheTimeOfItsOwnClip() {
        // The text is on the second clip, half a second to one second into it: 2.0 to 2.5 s into the project.
        val project = Project("text-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip("a", 0, 1_500), clip("b", 1_200, 2_700)))
        val output = export(withLetters(project, "b", fromMs = 500, toMs = 1_000), "text-on-second.mp4")
        val inTheFirstClip = whereTheTextIs(output, 700)
        val before = whereTheTextIs(output, 1_750)
        val during = whereTheTextIs(output, 2_250)
        val after = whereTheTextIs(output, 2_800)
        val text = "where the text is: $inTheFirstClip, $before, $during, $after"
        assertTrue(text, inTheFirstClip < 90 && before < 90 && after < 90)
        // Thin letters cover about a sixth of the measured part: 24 became 61 on every emulator.
        assertTrue(text, during > before + 25)
    }

    @Test
    fun aTextHasTheColourItWasGiven() {
        // Black letters on the bright bottom right quarter make it darker there.
        val project = Project("text-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip("a", 0, 3_000)))
        val dark = ProjectEditor.changeText(ProjectEditor.addText(project, "a", "t1", "MMMM\nMMMM"), "a", "t1") {
            it.copy(fromMs = 1_000, toMs = 2_000, x = 0.75f, y = 0.75f, size = 0.2f, colour = ClipText.BLACK)
        }
        val output = export(dark, "black-text.mp4")
        val before = TestMedia.areaBrightness(output, 500, 0.75f, 0.75f, 0.1f)
        val during = TestMedia.areaBrightness(output, 1_500, 0.75f, 0.75f, 0.1f)
        assumeTrue("this device gives no frame to look at", before != null && during != null)
        assertTrue("bright quarter: $before, with black letters $during", during!! < before!! - 30)
    }
}
