package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.CanvasShape
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.VideoExportSettings
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The video export through Media3's Transformer and the device's own codecs: a short video
 * is made on the spot, exported, and the result opened again. Where the device has no
 * usable H.264 encoder for making the source, the tests are skipped, not failed.
 */
@RunWith(AndroidJUnit4::class)
class VideoExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private lateinit var wide: File
    private lateinit var tall: File

    @Before
    fun makeTheSources() {
        wide = TestMedia.scratch(context, "wide.mp4")
        tall = TestMedia.scratch(context, "tall.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(wide, 320, 240, frames = 45))
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(tall, 240, 320, frames = 30))
    }

    private fun clip(file: File, width: Int, height: Int, lengthMs: Long, startMs: Long = 0, endMs: Long = lengthMs) =
        Clip(file.name, Uri.fromFile(file).toString(), file.name, lengthMs, startMs, endMs, width = width, height = height)

    private fun project(clips: List<Clip>, video: VideoExportSettings = VideoExportSettings(), output: ExportOutput = ExportOutput.VIDEO) =
        Project("video-test", "Test", ProjectKind.VIDEO, 0, 0, clips = clips, output = output, video = video)

    private fun export(project: Project, name: String): File = runBlocking {
        val output = TestMedia.scratch(context, name)
        val began = System.currentTimeMillis()
        val outcome = withTimeout(180_000) { engine.run(project, output) {} }
        ExportEvidence.note(context, name, outcome, began)
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        assertNull(ExportCheck.problem(output, expectPicture = true))
        output
    }

    @Test
    fun theSourceMadeForTheseTestsIsWhatItClaims() {
        val picture = TestMedia.describe(wide).format("video/")
        assertNotNull(picture)
        assertEquals(320, picture!!.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(240, picture.getInteger(MediaFormat.KEY_HEIGHT))
        assertTrue(picture.getLong(MediaFormat.KEY_DURATION) in 1_300_000L..1_600_000L)
    }

    @Test
    fun aTrimmedClipIsExportedAtItsCutLength() {
        val output = export(project(listOf(clip(wide, 320, 240, 1_500, startMs = 500, endMs = 1_200))), "trimmed.mp4")
        val picture = TestMedia.describe(output).format("video/")
        assertNotNull(picture)
        assertEquals(320, picture!!.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(240, picture.getInteger(MediaFormat.KEY_HEIGHT))
        // 700 ms was asked for; a cut lands on a frame, and a frame here is 33 ms.
        val length = picture.getLong(MediaFormat.KEY_DURATION)
        assertTrue("length $length", length in 600_000L..800_000L)
        // The source has no sound, and the silence put after an export's sound must not make one.
        assertNull("a video without sound got a sound track", TestMedia.describe(output).format("audio/"))
    }

    @Test
    fun twoClipsOfDifferentShapesAreJoinedIntoOnePictureSize() {
        val joined = project(
            clips = listOf(clip(wide, 320, 240, 1_500), clip(tall, 240, 320, 1_000)),
            video = VideoExportSettings(shape = CanvasShape.WIDE_16_9),
        )
        val output = export(joined, "joined.mp4")
        val picture = TestMedia.describe(output).format("video/")
        assertNotNull(picture)
        val width = picture!!.getInteger(MediaFormat.KEY_WIDTH)
        val height = picture.getInteger(MediaFormat.KEY_HEIGHT)
        // 16:9, as near as the encoder's permitted sizes allow.
        assertTrue("picture $width x $height", width.toFloat() / height in 1.6f..1.95f)
        val length = picture.getLong(MediaFormat.KEY_DURATION)
        assertTrue("length $length", length in 2_200_000L..2_800_000L)
    }

    @Test
    fun aSoundOnlyExportOfAVideoWithoutSoundFailsWithAReason() = runBlocking {
        val output = TestMedia.scratch(context, "sound-only.m4a")
        val outcome = withTimeout(120_000) { engine.run(project(listOf(clip(wide, 320, 240, 1_500)), output = ExportOutput.AUDIO_ONLY), output) {} }
        assertTrue("export: $outcome", outcome is ExportOutcome.Failed)
        assertTrue((outcome as ExportOutcome.Failed).message.isNotBlank())
    }
}
