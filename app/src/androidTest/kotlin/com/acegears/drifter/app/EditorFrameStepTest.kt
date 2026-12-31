package com.acegears.drifter.app

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.export.ProjectStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * One picture at a time in the Video Editor, through the screen. A project of two clips
 * from one file of thirty pictures a second is opened; the playhead's place, shown to the
 * hundredth of a second, moves a thirtieth of a second at each press, across the join to
 * the second clip's first picture and back to the first clip's last, and stops at the
 * project's first picture. The file lies in the app's cache, so this runs on every Android
 * version that has an encoder to make it with. Which picture is on screen is not looked at.
 */
@RunWith(AndroidJUnit4::class)
class EditorFrameStepTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val store = ProjectStore(appContext)
    private val id = store.newId()
    private val name = "Drifter test frame steps"
    private var video: File? = null

    @After
    fun tidyUp() {
        scenario?.close()
        runBlocking { store.delete(id) }
        video?.delete()
    }

    private fun says(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun step(forward: Boolean, to: String) {
        compose.onNode(hasContentDescription(if (forward) "Forward one frame" else "Back one frame") and hasClickAction()).performClick()
        compose.waitFor("the playhead at $to after a step ${if (forward) "forward" else "back"}") { says("Playhead at $to") }
    }

    @Test
    fun thePlayheadMovesOnePictureAtATimeAlsoAcrossAJoin() {
        val file = TestMedia.scratch(appContext, "frame-steps.mp4").also { video = it }
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 180))
        val uri = Uri.fromFile(file).toString()
        val now = System.currentTimeMillis()
        // The first clip is the file's first second, the second its third: a join at one second.
        val project = Project(
            id = id,
            name = name,
            kind = ProjectKind.VIDEO,
            createdAtMs = now,
            updatedAtMs = now,
            clips = listOf(
                Clip(id = "a", sourceUri = uri, sourceName = "frame-steps.mp4", sourceDurationMs = 6_000, startMs = 0, endMs = 1_000, width = 320, height = 240),
                Clip(id = "b", sourceUri = uri, sourceName = "frame-steps.mp4", sourceDurationMs = 6_000, startMs = 2_000, endMs = 3_000, width = 320, height = 240),
            ),
        )
        assertTrue(runBlocking { store.save(project) })

        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.VIDEO_EDITOR.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the Video Editor's home") { shows("New project from your videos") }
        compose.waitFor("the project in the Video Editor's list") {
            val lists = compose.onAllNodes(hasScrollToNodeAction())
            (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(name)) }.isSuccess }
        }
        compose.onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor with its two clips", timeoutMs = 60_000) { says("Preview") && shows("0:00 / 0:02") }
        assertTrue(compose.screenText(), says("Playhead at 0:00.00"))

        // At the project's first picture there is none before it.
        compose.onNode(hasContentDescription("Back one frame") and hasClickAction()).performClick()
        // Thirty pictures a second: each begins a thirtieth of a second after the one before.
        step(forward = true, to = "0:00.03")
        step(forward = true, to = "0:00.06")
        step(forward = true, to = "0:00.10")
        step(forward = false, to = "0:00.06")
        step(forward = false, to = "0:00.03")
        step(forward = false, to = "0:00.00")

        // Nine tenths of a second in (the slider's own step lands inside a picture), then on:
        // the first clip's last two pictures, the second clip's first at the join, and its next.
        compose.onNode(hasContentDescription("Position in the project")).performSemanticsAction(SemanticsActions.SetProgress) { it(910f) }
        compose.waitFor("the playhead where the slider put it") { says("Playhead at 0:00.91") }
        step(forward = true, to = "0:00.93")
        step(forward = true, to = "0:00.96")
        step(forward = true, to = "0:01.00")
        step(forward = true, to = "0:01.03")
        // And back across the join to the picture before it.
        step(forward = false, to = "0:01.00")
        step(forward = false, to = "0:00.96")

        assertTrue("the preview reported a failure: ${compose.screenText()}", compose.onAllNodes(hasText("cannot be", substring = true)).fetchSemanticsNodes().isEmpty())
        compose.onNode(hasContentDescription("Close the editor")).performClick()
        // The home's list stands where it was scrolled to (on a small screen its first rows are
        // out of sight), so the editor is seen to be gone and the project's own row to be there.
        compose.waitFor("the editor to have closed and the Video Editor's home to be back") { !says("Preview") && shows(name) }
    }
}
