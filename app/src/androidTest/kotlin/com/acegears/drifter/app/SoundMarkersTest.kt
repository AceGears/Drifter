package com.acegears.drifter.app

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioMarker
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Markers in the Music Editor, through the screen: one is put at the playhead, a second at
 * the same place is refused, one is named, both move with their sound when something is
 * pasted before them and come back with Undo, the playhead steps from one to the next, one
 * is removed, and what is left is saved with the project. The sound is a file in the app's
 * cache, so this runs on every Android version.
 */
@RunWith(AndroidJUnit4::class)
class SoundMarkersTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val store = ProjectStore(appContext)
    private val id = store.newId()
    private val name = "Drifter test markers"
    private val rate = 44_100
    private var tone: File? = null

    @After
    fun tidyUp() {
        scenario?.close()
        runBlocking { store.delete(id) }
        tone?.delete()
    }

    private fun shows(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    /** Brings a heading of the editor's page to the top, so that the row under it is on screen. */
    private fun under(heading: String) {
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasText(heading)).performScrollTo()
    }

    private fun press(label: String) {
        compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
    }

    private fun playheadTo(seconds: Int) {
        compose.onNode(hasContentDescription("Playhead")).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(seconds * rate.toFloat()) }
        compose.waitFor("the playhead at $seconds s") { shows("0:0$seconds.0 / ", substring = true) }
    }

    @Test
    fun markersArePutNamedSteppedBetweenAndStayWithTheirSound() {
        val file = TestMedia.scratch(appContext, "markers-tone.wav").also { tone = it }
        TestMedia.writeWav(file, TestMedia.toneSamples(rate * 10, rate, 2), rate, 2)
        val now = System.currentTimeMillis()
        val project = Project(
            id = id,
            name = name,
            kind = ProjectKind.AUDIO,
            createdAtMs = now,
            updatedAtMs = now,
            clips = listOf(Clip("source", Uri.fromFile(file).toString(), "markers-tone.wav", 10_000, 0, 10_000)),
            audioEdit = AudioEditor.initial(rate, 2, rate * 10L),
        )
        assertTrue(runBlocking { store.save(project) })

        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_EDITOR.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.waitFor("the project in the Music Editor's list") {
            val lists = compose.onAllNodes(hasScrollToNodeAction())
            (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(name)) }.isSuccess }
        }
        compose.onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }

        // None yet, and the page says what a marker is. The first goes where the playhead is: the start.
        under("Markers")
        assertTrue(compose.screenText(), shows("No markers yet", substring = true))
        press("Add marker at playhead")
        compose.waitFor("a marker at the start, called by its place") { says("Marker at 0:00.0") }
        // A second one at the same place is refused, with the reason.
        press("Add marker at playhead")
        compose.waitFor("the reason") { shows("There is already a marker here: At 0:00.0.") }

        // Four seconds in, a second marker, and a name for it.
        playheadTo(4)
        under("Markers")
        press("Add marker at playhead")
        compose.waitFor("the second marker") { says("Marker at 0:04.0") && !shows("There is already a marker here", substring = true) }
        compose.onAllNodes(hasText("Rename") and hasClickAction())[1].performScrollTo().performClick()
        compose.waitFor("the question for a name") { shows("Name this marker") }
        compose.onNode(hasSetTextAction() and hasText("Marker name")).performTextReplacement("  Chorus ")
        compose.onNode(hasText("Save") and hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasText("Name this marker")))).performClick()
        compose.waitFor("the marker under its name") { says("Chorus, at 0:04.0") }

        // The whole sound is copied and pasted in two seconds from the start: the marker at the
        // start stays, the one after the place moves with its sound, ten seconds on.
        // "Select all" is in a row that scrolls sideways: the page is brought to the slider above it first.
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasContentDescription("Playhead")).performScrollTo()
        compose.onNode(hasText("Select all") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("everything to be selected") { shows("Selected 0:00.0 to 0:10.0", substring = true) }
        under("Cut and arrange")
        press("Copy")
        playheadTo(2)
        under("Cut and arrange")
        press("Paste at playhead")
        compose.waitFor("the sound to be twenty seconds long") { shows(" / 0:20.0", substring = true) }
        under("Markers")
        compose.waitFor("the markers after the paste") { says("Marker at 0:00.0") && says("Chorus, at 0:14.0") }
        // Undo takes the paste back, and the marker with it.
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("the marker back where it was") { says("Chorus, at 0:04.0") && shows(" / 0:10.0", substring = true) }

        // From two seconds in: the marker before is the start, the one after it the chorus.
        playheadTo(2)
        under("Markers")
        press("Previous marker")
        compose.waitFor("the playhead at the first marker") { shows("0:00.0 / 0:10.0") }
        under("Markers")
        press("Next marker")
        compose.waitFor("the playhead at the second marker") { shows("0:04.0 / 0:10.0") }

        // Removing the first leaves the second, and that is what the project is saved with.
        under("Markers")
        compose.onAllNodes(hasText("Remove") and hasClickAction()).onFirst().performScrollTo().performClick()
        compose.waitFor("only the named marker to be left") { !says("Marker at 0:00.0") && says("Chorus, at 0:04.0") }
        compose.waitFor("the project to be saved with its marker", timeoutMs = 20_000) {
            runBlocking { store.load(id) }.project?.audioEdit?.markers == listOf(AudioMarker(4L * rate, "Chorus"))
        }
    }
}
