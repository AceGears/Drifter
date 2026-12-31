package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.TransitionKind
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
 * Transitions, measured on the exported file. The source is a still picture whose four
 * quarters have four brightnesses; frames are read back at chosen moments, so a fade shows
 * as those brightnesses moving towards black or white and back.
 */
@RunWith(AndroidJUnit4::class)
class TransitionExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private lateinit var picture: File

    @Before
    fun makeTheSource() {
        picture = TestMedia.scratch(context, "transition-quarters.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(picture, 320, 240, frames = 90, quadrants = true))
    }

    /** Two clips of 1.5 s each: the first from the start of the three-second picture, the second from 1.2 s in. */
    private fun twoClips(change: (Project) -> Project): Project {
        val uri = Uri.fromFile(picture).toString()
        val first = Clip("a", uri, picture.name, 3_000, 0, 1_500, width = 320, height = 240)
        val second = Clip("b", uri, picture.name, 3_000, 1_200, 2_700, width = 320, height = 240)
        return change(Project("transition-test", "Test", ProjectKind.VIDEO, 0, 0, clips = listOf(first, second)))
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

    /** The brightness of the darkest and the brightest quarter of the frame nearest [atMs]. */
    private fun darkAndBright(file: File, atMs: Long): Pair<Int, Int> {
        val found = TestMedia.quarterBrightness(file, atMs)
        assumeTrue("this device gives no frame to look at", found != null)
        return found!![0] to found[3]
    }

    @Test
    fun aFadeThroughBlackDarkensTheEndOfOneClipAndTheStartOfTheNext() {
        // One second in all: the last half second of the first clip and the first half second of the second.
        val output = export(twoClips { ProjectEditor.setTransitionAfter(it, "a", TransitionKind.FADE_BLACK, 1_000) }, "through-black.mp4")
        val (_, plainBefore) = darkAndBright(output, 500)
        val (_, goingOut) = darkAndBright(output, 1_250)
        val (_, atTheJoinBefore) = darkAndBright(output, 1_440)
        val (_, atTheJoinAfter) = darkAndBright(output, 1_560)
        val (_, comingIn) = darkAndBright(output, 1_750)
        val (_, plainAfter) = darkAndBright(output, 2_500)
        val text = "bright quarter: $plainBefore, $goingOut, $atTheJoinBefore | $atTheJoinAfter, $comingIn, $plainAfter"
        assertTrue(text, plainBefore > 170 && plainAfter > 170)
        assertTrue(text, goingOut in (atTheJoinBefore + 30)..(plainBefore - 15))
        assertTrue(text, comingIn in (atTheJoinAfter + 30)..(plainAfter - 15))
        assertTrue(text, atTheJoinBefore < 110 && atTheJoinAfter < 110)
    }

    @Test
    fun aFadeThroughWhiteBrightensTowardsTheJoin() {
        val output = export(twoClips { ProjectEditor.setTransitionAfter(it, "a", TransitionKind.FADE_WHITE, 1_000) }, "through-white.mp4")
        val (plainBefore, _) = darkAndBright(output, 500)
        val (atTheJoinBefore, _) = darkAndBright(output, 1_440)
        val (atTheJoinAfter, _) = darkAndBright(output, 1_560)
        val (plainAfter, _) = darkAndBright(output, 2_500)
        val text = "dark quarter: $plainBefore, $atTheJoinBefore | $atTheJoinAfter, $plainAfter"
        assertTrue(text, plainBefore < 90 && plainAfter < 90)
        assertTrue(text, atTheJoinBefore > 180 && atTheJoinAfter > 180)
    }

    @Test
    fun aTransitionAfterTheLastClipFadesTheProjectOut() {
        // One clip of 1.5 s whose last 0.6 s goes to black.
        val output = export(
            twoClips { project -> ProjectEditor.setTransitionAfter(ProjectEditor.removeClip(project, "b"), "a", TransitionKind.FADE_BLACK, 600) },
            "fade-out.mp4",
        )
        val (_, plain) = darkAndBright(output, 400)
        val (_, nearTheEnd) = darkAndBright(output, 1_420)
        assertTrue("bright quarter: $plain, then $nearTheEnd", plain > 170 && nearTheEnd < 110)
    }

    @Test
    fun withoutATransitionAJoinIsAStraightCut() {
        val output = export(twoClips { it }, "straight-cut.mp4")
        val (_, before) = darkAndBright(output, 1_440)
        val (_, after) = darkAndBright(output, 1_560)
        assertTrue("bright quarter round the join: $before, $after", before > 170 && after > 170)
    }
}
