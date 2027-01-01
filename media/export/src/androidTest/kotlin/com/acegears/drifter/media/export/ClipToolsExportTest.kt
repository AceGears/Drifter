package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the Video Editor's clip tools do to an export, measured on the exported file: the
 * picture's size and which way round it is after a crop, a flip and a turn; the length
 * after a change of speed; the loudness after a change of volume and inside a fade.
 *
 * The picture source has four quarters of four brightnesses (darkest top left, then top
 * right, bottom left, bottom right), so where each quarter ends up can be read back.
 */
@RunWith(AndroidJUnit4::class)
class ClipToolsExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private val pcm = PcmStore(context)
    private val rate = 44_100
    private lateinit var picture: File
    private lateinit var tone: File

    @Before
    fun makeTheSources() = runBlocking {
        pcm.clear()
        picture = TestMedia.scratch(context, "quarters.mp4")
        tone = TestMedia.scratch(context, "steady-tone.wav")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(picture, 320, 240, frames = 45, quadrants = true))
        TestMedia.writeWav(tone, TestMedia.toneSamples(rate * 2, rate, 1), rate, 1)
    }

    private fun pictureProject(change: (Project) -> Project): Project {
        val clip = Clip("a", Uri.fromFile(picture).toString(), picture.name, 1_500, 0, 1_500, width = 320, height = 240)
        return change(Project("tools-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip)))
    }

    private fun soundProject(change: (Project) -> Project): Project {
        val clip = Clip("a", Uri.fromFile(tone).toString(), tone.name, 2_000, 0, 2_000)
        return change(Project("tools-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(clip), output = ExportOutput.AUDIO_ONLY))
    }

    private fun export(project: Project, name: String, expectPicture: Boolean = true): File = runBlocking {
        val output = TestMedia.scratch(context, name)
        val began = System.currentTimeMillis()
        val outcome = withTimeout(180_000) { engine.run(project, output) {} }
        ExportEvidence.note(context, name, outcome, began)
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        assertNull(ExportCheck.problem(output, expectPicture = expectPicture))
        output
    }

    private fun shown(file: File): Pair<Int, Int> {
        val format = TestMedia.describe(file).format("video/")
        assertNotNull(format)
        return TestMedia.shownSize(format!!)
    }

    private fun lengthUs(file: File, prefix: String): Long = TestMedia.describe(file).format(prefix)!!.getLong(MediaFormat.KEY_DURATION)

    /** The quarters of an exported picture, or a skipped test where the device gives no frame. */
    private fun quarters(file: File): IntArray {
        val found = TestMedia.quarterBrightness(file)
        assumeTrue("this device gives no frame to look at", found != null)
        return found!!
    }

    /** [order] lists the quarters (0 top left, 1 top right, 2 bottom left, 3 bottom right) from darkest to brightest. */
    private fun assertDarkestToBrightest(found: IntArray, vararg order: Int) {
        val text = "quarters ${found.toList()}, expected darkest to brightest ${order.toList()}"
        for (i in 0 until order.size - 1) assertTrue(text, found[order[i]] + 25 < found[order[i + 1]])
    }

    /** How loud the sound in [file] is between two moments, as the root of the mean square of its samples. */
    private fun loudness(file: File, fromMs: Long, toMs: Long): Double = runBlocking {
        val audio = when (val result = pcm.open(Uri.fromFile(file).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
        audio.openSource().use { source ->
            val first = (fromMs * audio.sampleRate / 1000).coerceIn(0, audio.frames)
            val count = ((toMs * audio.sampleRate / 1000).coerceIn(0, audio.frames) - first).toInt()
            assertTrue("the export is too short to measure $fromMs to $toMs ms: ${audio.frames} frames", count > 0)
            val samples = ShortArray(count * audio.channels)
            source.read(first, count, samples)
            sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
        }
    }

    @Test
    fun thePictureMadeForTheseTestsReadsBackAsItWasDrawn() {
        val output = export(pictureProject { it }, "plain.mp4")
        assertDarkestToBrightest(quarters(output), 0, 1, 2, 3)
    }

    @Test
    fun aCropKeepsThePartChosenAndThePictureGetsSmaller() {
        // The left half: only the two left quarters remain.
        val output = export(pictureProject { ProjectEditor.setCrop(it, "a", CropRect(0f, 0f, 0.5f, 1f)) }, "cropped.mp4")
        val (width, height) = shown(output)
        assertTrue("picture $width x $height", width in 144..176 && height in 224..256)
        val found = quarters(output)
        assertTrue("quarters ${found.toList()}", abs(found[0] - found[1]) < 20 && abs(found[2] - found[3]) < 20)
        assertTrue("quarters ${found.toList()}", found[0] + 60 < found[2])
    }

    @Test
    fun aQuarterTurnPutsThePictureOnItsSideClockwise() {
        val output = export(pictureProject { ProjectEditor.rotate(it, "a", 1) }, "turned.mp4")
        val (width, height) = shown(output)
        assertTrue("picture $width x $height", width in 224..256 && height in 304..336)
        // Clockwise: the old top left is now top right, the old bottom left is top left.
        assertDarkestToBrightest(quarters(output), 1, 3, 0, 2)
    }

    @Test
    fun aFlipMirrorsThePictureLeftToRight() {
        val output = export(pictureProject { ProjectEditor.setFlip(it, "a", horizontal = true, vertical = false) }, "flipped.mp4")
        val (width, height) = shown(output)
        assertTrue("picture $width x $height", width in 304..336 && height in 224..256)
        assertDarkestToBrightest(quarters(output), 1, 0, 3, 2)
    }

    @Test
    fun aFlipAsSeenOnATurnedPictureIsStillLeftToRight() {
        val output = export(
            pictureProject { ProjectEditor.flipAsSeen(ProjectEditor.rotate(it, "a", 1), "a", horizontal = true) },
            "turned-flipped.mp4",
        )
        // Turned clockwise the order was 1, 3, 0, 2; mirrored left to right it is 0, 2, 1, 3.
        assertDarkestToBrightest(quarters(output), 0, 2, 1, 3)
    }

    @Test
    fun speedChangesTheLengthOfPictureAndSound() {
        val fast = export(pictureProject { ProjectEditor.setSpeed(it, "a", 2f) }, "fast.mp4")
        val fastLength = lengthUs(fast, "video/")
        assertTrue("double speed: $fastLength", fastLength in 600_000L..900_000L)
        val slow = export(pictureProject { ProjectEditor.setSpeed(it, "a", 0.5f) }, "slow.mp4")
        val slowLength = lengthUs(slow, "video/")
        assertTrue("half speed: $slowLength", slowLength in 2_700_000L..3_300_000L)
        val sound = export(soundProject { ProjectEditor.setSpeed(it, "a", 2f) }, "fast.m4a", expectPicture = false)
        val soundLength = lengthUs(sound, "audio/")
        // Half of two seconds, and after it the encoder's own start and the silence fed to it (up to 0.2 s).
        assertTrue("sound at double speed: $soundLength", soundLength in 850_000L..1_300_000L)
    }

    @Test
    fun volumeChangesHowLoudTheExportIs() {
        val plain = loudness(export(soundProject { it }, "plain.m4a", expectPicture = false), 500, 1_500)
        val quiet = loudness(export(soundProject { ProjectEditor.setVolume(it, "a", 0.5f) }, "quiet.m4a", expectPicture = false), 500, 1_500)
        assertTrue("as recorded $plain", plain > 3_000)
        assertTrue("half volume $quiet against $plain", quiet / plain in 0.42..0.58)
        // The tone is at half of full level, so doubled it still fits and is simply twice as loud.
        val loud = loudness(export(soundProject { ProjectEditor.setVolume(it, "a", 2f) }, "loud.m4a", expectPicture = false), 500, 1_500)
        assertTrue("double volume $loud against $plain", loud / plain in 1.5..2.3)
    }

    @Test
    fun fadesRiseAtTheStartAndFallAtTheEnd() {
        val output = export(soundProject { ProjectEditor.setFades(it, "a", 800, 800) }, "faded.m4a", expectPicture = false)
        val start = loudness(output, 50, 250)
        val middle = loudness(output, 900, 1_100)
        val end = loudness(output, 1_750, 1_950)
        assertTrue("start $start, middle $middle, end $end", middle > 3_000)
        // About a fifth of the way through each fade.
        assertTrue("start $start against middle $middle", start / middle in 0.05..0.4)
        assertTrue("end $end against middle $middle", end / middle in 0.05..0.4)
    }
}
