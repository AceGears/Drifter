package com.acegears.drifter.app

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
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
 * What the lyrics screen does with lyrics once they are there, through the screen. Lines
 * with times: the line being sung follows the player's place, the timing is moved earlier
 * and later in half seconds and said in words, a press on a line plays from it. Lyrics
 * edited into plain lines: shown as written, with no timing to correct. And removing them,
 * which asks first and can be called off.
 *
 * The player stands still throughout, so that "the player's place" is where the test put it.
 */
@RunWith(AndroidJUnit4::class)
class LyricsScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val tone = "Drifter test lyrics"
    private val folder = "Music/DrifterTest"
    private val one = "First line of the song"
    private val two = "Second line of the song"
    private val three = "Third line of the song"

    @Before
    fun putASoundOnThePhone() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", folder, tone)
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "lyrics-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 20, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$tone.wav", "audio/x-wav", folder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        emptyTheQueue()
        scenario?.close()
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", folder, tone)
    }

    private fun isThere(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun shows(text: String) = isThere(hasText(text))

    /** Whether the line with these words is marked as the one being sung. */
    private fun sung(line: String) = isThere(hasText(line) and isSelected())

    private fun pressThe(what: SemanticsMatcher) {
        val node = compose.onAllNodes(what).onFirst()
        compose.bringIntoView(node)
        node.performClick()
    }

    private fun press(text: String) = pressThe(hasText(text) and hasClickAction())

    private fun pressInTheDialog(text: String) {
        compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
    }

    private fun openTheMenu() {
        pressThe(hasContentDescription("Lyrics options"))
        compose.waitFor("the lyrics' menu") { shows("Import a file (.lrc or .txt)") }
    }

    @Test
    fun timedLyricsFollowThePlayerAreRetimedEditedAndRemovedOnlyAfterAQuestion() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the tone on the music home", timeoutMs = 60_000) { shows(tone) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { isThere(play) }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { isThere(hasContentDescription("Pause")) }
        onPlayer { it.pause() }
        // Now Playing, by the name in the mini player (the lowest one on screen).
        val names = compose.onAllNodes(hasText(tone), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { shows("Now playing") && shows("Lyrics") }
        press("Lyrics")
        compose.waitFor("the lyrics screen without lyrics") { shows("No lyrics for this track") }

        try {
            // Three lines with their times, typed in.
            press("Write or paste")
            compose.waitFor("the lyrics editor") { isThere(hasSetTextAction()) }
            compose.onNode(hasSetTextAction()).performTextReplacement("[00:02.00] $one\n[00:08.00] $two\n[00:14.00] $three")
            pressInTheDialog("Save")
            compose.waitFor("the three lines and the timing's line") { shows(one) && shows(two) && shows(three) && shows("Timing: as written") }

            // The line being sung is the last one whose time has come.
            onPlayer { it.seekTo(7_600) }
            compose.waitFor("the first line to be the one sung at 7.6 s") { sung(one) && !sung(two) && !sung(three) }
            onPlayer { it.seekTo(14_500) }
            compose.waitFor("the third line to be the one sung at 14.5 s") { sung(three) && !sung(one) && !sung(two) }
            onPlayer { it.seekTo(7_600) }
            compose.waitFor("the first line again at 7.6 s") { sung(one) && !sung(two) }

            // Lyrics half a second earlier: the second line, written for 8 s, is sung from 7.5 s.
            press("Earlier")
            compose.waitFor("the timing half a second earlier, and the second line sung") {
                shows("Timing: lyrics 0.5 s earlier") && sung(two) && !sung(one)
            }
            // And back, and half a second the other way.
            press("Later")
            compose.waitFor("the timing as written, and the first line sung") { shows("Timing: as written") && sung(one) && !sung(two) }
            press("Later")
            compose.waitFor("the timing half a second later") { shows("Timing: lyrics 0.5 s later") && sung(one) }
            press("Earlier")
            compose.waitFor("the timing as written again") { shows("Timing: as written") }

            // A press on a line plays from it: the player is put where that line begins.
            press(three)
            compose.waitFor("the third line to be the one sung after a press on it") { sung(three) && !sung(one) }
            val place = onPlayer { it.currentPosition }
            assertTrue("a press on the line written for 14 s put the player at $place ms", place in 13_900..14_300)

            // Edited: the field holds what was typed, times and all; plain lines take its place.
            openTheMenu()
            press("Edit lyrics")
            compose.waitFor("the editor with the lines as they were typed") { isThere(hasSetTextAction() and hasText("[00:08.00] $two", substring = true)) }
            compose.onNode(hasSetTextAction()).performTextReplacement("A plain first line\nA plain second line")
            pressInTheDialog("Save")
            compose.waitFor("the plain lines, with nothing to press and no timing to correct") {
                shows("A plain first line") && shows("A plain second line") && !shows(one) &&
                    !isThere(hasText("Timing", substring = true)) && !isThere(hasText("A plain first line") and hasClickAction())
            }

            // Removing asks first, and Cancel leaves the lyrics where they are.
            openTheMenu()
            press("Remove lyrics")
            compose.waitFor("the question, with the lyrics still there") { shows("Remove these lyrics?") && shows("A plain first line") }
            pressInTheDialog("Cancel")
            compose.waitFor("the lyrics still there after Cancel") { !shows("Remove these lyrics?") && shows("A plain second line") }
            openTheMenu()
            press("Remove lyrics")
            compose.waitFor("the question again") { shows("Remove these lyrics?") }
            pressInTheDialog("Remove")
            compose.waitFor("the screen to say there are no lyrics") { shows("No lyrics for this track") && !shows("A plain first line") }
        } finally {
            // Nothing of the test's is left in the app's own database.
            runCatching {
                if (!shows("No lyrics for this track")) {
                    openTheMenu()
                    press("Remove lyrics")
                    compose.waitFor("the question") { shows("Remove these lyrics?") }
                    pressInTheDialog("Remove")
                    compose.waitFor("the lyrics to be gone") { shows("No lyrics for this track") }
                }
            }
        }
    }
}
