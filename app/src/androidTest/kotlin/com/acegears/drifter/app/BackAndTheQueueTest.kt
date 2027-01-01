package com.acegears.drifter.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Evidence for an open question, not yet a rule. On Android 16 a press of Back has several
 * times left the queue's sheet open, once three presses in a row, always after the
 * full-screen visualizer had been opened and closed earlier. Whether that is the test
 * harness or something a person can meet is not known.
 *
 * So the sequence is done here many times over in one go, first without the visualizer and
 * then with it, and every round is written into the job's test reports: whether Back closed
 * the sheet, which window Android says has the focus and what it knows of the windows' back
 * callbacks before the press; and where Back did nothing, what did close the sheet: a Back
 * key sent through Android's own input (as a finger's would be), or a press on the dimmed
 * area outside the sheet, which asks the sheet to close without any Back at all. Which of
 * those work says where the fault lies.
 *
 * Only what must hold for the rounds to go on is asserted: the screens open, and the sheet
 * can be closed in the end by some means. A Back that did nothing is reported, not failed:
 * a failing known oddity teaches nothing, the report does.
 */
@RunWith(AndroidJUnit4::class)
class BackAndTheQueueTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val title = "Drifter test back"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"
    private var launched: ActivityScenario<MainActivity>? = null

    @Before
    fun putASoundOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "back-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 8, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$title.wav", mime, folder)
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        val scenario = launched ?: return
        emptyTheQueue()
        scenario.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun sheetOpen() = says("Close sheet")

    /** Waits up to five seconds for the sheet to go; how long it took, or null if it stayed. */
    private fun sheetGone(): Long? {
        val from = System.currentTimeMillis()
        while (System.currentTimeMillis() < from + 5_000) {
            if (!sheetOpen()) return System.currentTimeMillis() - from
            Thread.sleep(200)
        }
        return if (sheetOpen()) null else System.currentTimeMillis() - from
    }

    /** What Android says of the focus and of Drifter's windows' back callbacks, in a few lines. */
    private fun windows(): String =
        shell("dumpsys window").lineSequence()
            .filter { "mCurrentFocus" in it || "mFocusedApp" in it || "OnBackInvoked" in it }
            .map { it.trim().take(170) }
            .distinct()
            .take(8)
            .joinToString(" ; ")
            .ifEmpty { "nothing of the focus or of back callbacks in dumpsys window" }

    @Test
    fun backIsPressedOnTheQueueManyTimesAndEveryRoundIsWrittenDown() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }
        compose.onAllNodesWithContentDescription("Pause").onFirst().performClick()
        compose.waitFor("the player to say it is paused") { !says("Pause") && says("Play") }

        // The mini player's name opens Now Playing (its middle is the Previous button on a narrow screen).
        val names = compose.onAllNodes(hasText(title), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { shows("Now playing") && says("Show queue") }

        val report = StringBuilder("Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}).\n")
        var unanswered = 0
        var stuck = false
        // Two rounds before the visualizer has ever been opened, then six that open and close it first.
        for (round in 1..8) {
            val withVisualizer = round > 2
            if (withVisualizer) {
                compose.onNode(hasContentDescription("Full-screen visualizer")).performClick()
                compose.waitFor("the full-screen visualizer, round $round") { says("Close the full-screen visualizer") && !says("Show queue") }
                Espresso.pressBack()
                compose.waitFor("Now Playing after Back, round $round") { says("Show queue") && !says("Close the full-screen visualizer") }
                compose.onNode(hasContentDescription("Full-screen visualizer")).performClick()
                compose.waitFor("the full-screen visualizer again, round $round") { says("Close the full-screen visualizer") }
                compose.onNode(hasContentDescription("Close the full-screen visualizer")).performClick()
                compose.waitFor("Now Playing after the visualizer's button, round $round") { says("Show queue") && !says("Close the full-screen visualizer") }
            }
            compose.onNode(hasContentDescription("Show queue")).performClick()
            compose.waitFor("the queue's sheet, round $round") { sheetOpen() && shows("Hold a row and drag it to move it, or use its arrows.") }
            // Where the sheet lies when Back is pressed: composed is not yet up (see MusicEndToEndTest).
            val before = "the sheet's heading ${compose.placeOf("Queue  ·").inWords()}; " + windows()
            Espresso.pressBack()
            val took = sheetGone()
            report.append("Round $round (${if (withVisualizer) "after the visualizer" else "no visualizer yet"}): ")
            if (took != null) {
                report.append("Back closed the sheet in $took ms. Before the press: $before\n")
                compose.waitFor("Now Playing after the queue, round $round") { says("Show queue") }
                continue
            }
            unanswered++
            report.append("BACK DID NOTHING. Before the press: $before ; five seconds after it: the sheet's heading ${compose.placeOf("Queue  ·").inWords()}; ${windows()}; the keyboard: ${keyboard()}. ")
            // As a finger's Back would arrive: through Android's own input.
            shell("input keyevent 4")
            val byKey = sheetGone()
            if (byKey != null) {
                report.append("A Back key through Android's input closed it in $byKey ms.\n")
            } else {
                report.append("A Back key through Android's input did nothing either. ")
                // No Back at all: the dimmed area outside the sheet asks the sheet to close.
                // Asked of the node itself, not pressed at its middle, which the sheet covers.
                compose.onAllNodesWithContentDescription("Close sheet").onFirst().performSemanticsAction(SemanticsActions.OnClick)
                val byPress = sheetGone()
                if (byPress != null) {
                    report.append("A press outside the sheet closed it in $byPress ms.\n")
                } else {
                    report.append("A press outside the sheet did not close it either: the rounds end here.\n")
                    stuck = true
                    break
                }
            }
            compose.waitFor("Now Playing after the queue, round $round") { says("Show queue") }
        }
        report.append(if (unanswered == 0) "Back closed the sheet in every round." else "Back did nothing in $unanswered of the rounds.")
        TestMedia.writeReport(appContext, "back-and-the-queue-rounds.txt", report.toString())
        assertTrue("the queue's sheet could not be closed by any means. $report", !stuck)
    }
}
