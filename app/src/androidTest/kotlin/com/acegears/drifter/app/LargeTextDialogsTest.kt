package com.acegears.drifter.app

import android.Manifest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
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
 * The phone's font size at its largest (200 %) on what opens over a screen: dialogs and
 * sheets, and the export setup. Two things are asked of each. Drifter's own words must all
 * fit (a name the user gave, here the test's files, may be shortened). And, of a dialog or a
 * sheet, every control must be within a finger's reach: a dialog grows with its words, and
 * one that has grown past the screen without scrolling keeps its lowest buttons where nobody
 * can press them.
 *
 * Every one is tried even when an earlier one could not be reached, so that one run says
 * everything there is to say.
 */
@RunWith(AndroidJUnit4::class)
class LargeTextDialogsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val tone = "Drifter test dialog tone"
    private val toneFolder = "Music/DrifterTest"
    private val clip = "Drifter test dialog clip"
    private val clipFolder = "Movies/DrifterTest"

    private val found = LinkedHashMap<String, List<String>>()
    private val notReached = LinkedHashMap<String, String>()
    private val looked = LinkedHashMap<String, Int>()
    private val scrollsVertically = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @Before
    fun allowWhatAUserWouldAndSetTheLargestFont() {
        allow(readAudioPermission, readVideoPermission, Manifest.permission.POST_NOTIFICATIONS)
        removeEverything()
        emptyTheQueue()
        shell("settings put system font_scale 2.0")
        Thread.sleep(1_500)
    }

    @After
    fun tidyUp() {
        shell("settings put system font_scale 1.0")
        emptyTheQueue()
        scenario?.close()
        removeEverything()
    }

    private fun removeEverything() {
        if (!canAddToLibrary) return
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", toneFolder, tone)
        TestMedia.removeFromLibrary(appContext, "video/mp4", clipFolder, clip)
    }

    private fun shows(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String, substring: Boolean = false) =
        compose.onAllNodes(hasContentDescription(description, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun aFieldIsThere() = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()

    private fun openMode(mode: AppMode) {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(mode.shortLabel) and isSelectable()).performClick()
    }

    /** Presses the first thing that matches, brought into view through everything that scrolls round it. */
    private fun pressThe(what: SemanticsMatcher) {
        val node = compose.onAllNodes(what).onFirst()
        compose.bringIntoView(node)
        node.performClick()
    }

    private fun press(text: String, substring: Boolean = false) = pressThe(hasText(text, substring = substring) and hasClickAction())

    private fun pressNamed(description: String) = pressThe(hasContentDescription(description))

    /** Presses a button of the dialog that is open (its Cancel, its Close). */
    private fun pressInTheDialog(text: String) {
        compose.onAllNodes(hasText(text) and hasClickAction() and hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog))).onLast().performClick()
        compose.waitForIdle()
    }

    private fun closeTheSheet() {
        compose.onAllNodes(hasContentDescription("Close sheet")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /**
     * One dialog, sheet or screen: [reach] it, note what is cut off there and, of a dialog or
     * sheet (named by words only it shows, [dialogWith]), which of its controls are out of
     * reach, with nothing outside its window moved or looked at; then [leave] it. One that is
     * not reached is noted, not thrown.
     */
    private fun survey(what: String, dialogWith: String? = null, leave: () -> Unit = {}, reach: () -> Unit) {
        try {
            reach()
            if (dialogWith == null) {
                found[what] = compose.cutOffTextScrollingWithoutTouch()
            } else {
                // Its window is found before anything moves, and only that window is moved and looked at.
                val window = compose.dialogShowing(dialogWith) ?: throw AssertionError("no dialog shows \"$dialogWith\". On screen: ${compose.screenText()}")
                val cut = compose.cutOffTextScrollingWithoutTouch(window)
                val (controls, out) = compose.outOfReach(window)
                looked[what] = controls
                found[what] = cut + out.map { OUT_OF_REACH + it }
            }
        } catch (error: Throwable) {
            notReached[what] = error.message?.let { if (it.length > 900) it.take(300) + " … " + it.takeLast(600) else it } ?: error.javaClass.simpleName
        }
        runCatching { leave() }
    }

    private fun report(name: String) {
        val lines = found.entries.joinToString("\n") { (what, wrong) ->
            val controls = looked[what]?.let { " ($it controls tried)" }.orEmpty()
            "$what$controls: " + if (wrong.isEmpty()) "nothing" else wrong.joinToString(" | ")
        }
        val missed = notReached.entries.joinToString("\n") { (what, why) -> "$what: NOT REACHED ($why)" }
        TestMedia.writeReport(appContext, name, "At the largest font size (200 %):\n$lines\n$missed")
        assertTrue("not reached: $notReached", notReached.isEmpty())
        // A dialog without a single control was not looked at rightly, whatever else was found.
        assertTrue("dialogs in which no control was found: $looked", looked.values.none { it == 0 })
        // The test's own files stand for names a user gave, and a track's line of artist and
        // album may be shortened also where it says "Unknown artist" (as in LargeTextWithMediaTest).
        // A control out of reach is a fault whatever it is called.
        val problems = found.mapValues { (_, wrong) ->
            wrong.filter { it.startsWith(OUT_OF_REACH) || !("Drifter test" in it || "Unknown artist" in it) }
        }.filterValues { it.isNotEmpty() }
        assertTrue("at the largest font size, words cut off or controls out of reach: $problems", problems.isEmpty())
    }

    @Test
    fun atTheLargestFontSizeTheMusicDialogsFitAndCanBeUsed() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        val file = TestMedia.scratch(appContext, "dialog-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 20, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$tone.wav", "audio/x-wav", toneFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val menu = "More options for $tone"
        try {
            // A track's menu is on its row among the search results.
            survey("A track's details to edit", dialogWith = "Kept in Drifter only", leave = { pressInTheDialog("Cancel") }) {
                openMode(AppMode.MUSIC_PLAYER)
                compose.waitFor("the tone on the music home", timeoutMs = 60_000) { shows(tone) }
                compose.onNode(hasContentDescription("Search music")).performClick()
                compose.waitFor("the search field") { aFieldIsThere() }
                compose.onNode(hasSetTextAction()).performTextInput("dialog tone")
                compose.waitFor("the tone among the search results") { says(menu) }
                pressNamed(menu)
                compose.waitFor("the track's menu") { shows("Edit details") }
                press("Edit details")
                compose.waitFor("the details to edit, with the file read") { shows("Kept in Drifter only", substring = true) }
            }
            survey("A track's details", dialogWith = "Length", leave = { pressInTheDialog("Close") }) {
                compose.waitFor("the search results again") { says(menu) && !shows("Kept in Drifter only", substring = true) }
                pressNamed(menu)
                compose.waitFor("the track's menu") { shows("Hide from library") }
                press("Details")
                compose.waitFor("the track's details") { shows("Length") && shows("Close") }
            }
            survey("The playlists to add a track to", dialogWith = "New playlist", leave = { pressInTheDialog("Cancel") }) {
                compose.waitFor("the search results again") { says(menu) && !shows("Length") }
                pressNamed(menu)
                compose.waitFor("the track's menu") { shows("Hide from library") }
                press("Add to playlist")
                compose.waitFor("the playlists") { shows("New playlist") }
            }
            scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            survey("The bookmarks' sheet", dialogWith = "Name (optional)") {
                compose.waitFor("the music home again") { says("Search music") }
                val play = hasText("Play") or hasContentDescription("Play")
                compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(play).onFirst().performClick()
                compose.waitFor("the player to say it is playing") { says("Pause") }
                onPlayer { it.pause() }
                // Now Playing, by the name in the mini player (the lowest one on screen).
                val names = compose.onAllNodes(hasText(tone), useUnmergedTree = true)
                val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
                names[lowest].performClick()
                compose.waitFor("Now Playing") { says("Close Now Playing") && says("Show queue") }
                press("Bookmarks")
                compose.waitFor("the bookmarks' sheet") { shows("Name (optional)") }
                // With a bookmark in it, so that a row with its two buttons is there.
                press("Bookmark this place", substring = true)
                compose.waitFor("the bookmark in the list") { shows("Rename") && shows("Remove") }
            }
            survey("The name of a bookmark", dialogWith = "Without a name it is called by its place", leave = { pressInTheDialog("Cancel") }) {
                press("Rename")
                compose.waitFor("the dialog that asks for a name") { shows("Name this bookmark") }
            }
            survey(
                "The question before a bookmark is removed",
                dialogWith = "Remove this bookmark?",
                // Answered with yes: the bookmark was the test's.
                leave = {
                    compose.onNode(hasText("Remove") and hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasText("Remove this bookmark?")))).performClick()
                    compose.waitForIdle()
                },
            ) {
                compose.waitFor("the sheet again") { !shows("Name this bookmark") && shows("Rename") }
                press("Remove")
                compose.waitFor("the question") { shows("Remove this bookmark?") }
            }
            runCatching { closeTheSheet() }

            survey("The lyrics to write", dialogWith = "Lyrics", leave = { pressInTheDialog("Cancel") }) {
                compose.waitFor("Now Playing after the bookmarks") { says("Show queue") && !shows("Name (optional)") }
                press("Lyrics")
                compose.waitFor("the lyrics screen") { shows("No lyrics for this track") }
                press("Write or paste")
                compose.waitFor("the field to write lyrics in") { aFieldIsThere() }
            }
            runCatching {
                compose.waitFor("the lyrics screen again") { !aFieldIsThere() }
                Espresso.pressBack()
                compose.waitFor("Now Playing after the lyrics") { says("Close Now Playing") && !shows("No lyrics for this track") }
                pressNamed("Close Now Playing")
            }

            survey("The sound editor's export dialog", dialogWith = "Export the edited sound", leave = { pressInTheDialog("Cancel") }) {
                openMode(AppMode.MUSIC_EDITOR)
                compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
                press("Edit a song from your library")
                compose.waitFor("the tone among the songs to pick", timeoutMs = 60_000) { shows(tone) }
                compose.onAllNodes(hasText(tone) and hasClickAction()).onFirst().performClick()
                compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
                press("Export")
                compose.waitFor("the export dialog") { shows("Export the edited sound") }
            }
            survey("The sound editor's tempo dialog", dialogWith = "Tempo of the whole sound", leave = { pressInTheDialog("Cancel") }) {
                compose.waitFor("the editor again") { !shows("Export the edited sound") }
                press("Tempo")
                compose.waitFor("the tempo dialog") { shows("Tempo of the whole sound") }
            }
            survey("The sound editor's equalizer dialog", dialogWith = "Equalizer of the whole sound", leave = { pressInTheDialog("Cancel") }) {
                compose.waitFor("the editor again") { !shows("Tempo of the whole sound") }
                press("Equalizer")
                compose.waitFor("the equalizer dialog") { shows("Equalizer of the whole sound") }
            }
            runCatching { pressNamed("Back") }
        } finally {
            report("large-text-music-dialogs.txt")
        }
    }

    @Test
    fun atTheLargestFontSizeTheExportSetupFits() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        val file = TestMedia.scratch(appContext, "dialog-clip.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 90))
        TestMedia.addToLibrary(appContext, file, "$clip.mp4", "video/mp4", clipFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            // A screen, not a dialog: it is in the activity's window with everything under it,
            // so only its words are looked at, all the way down.
            survey("The export setup", leave = { scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() } }) {
                openMode(AppMode.VIDEO_EDITOR)
                compose.waitFor("the Video Editor's home") { shows("New project from your videos") }
                press("New project from your videos")
                compose.waitFor("the clip among the videos to choose from", timeoutMs = 60_000) { shows(clip) }
                // The last one in the tree: the Video tab beside this one may have the clip listed too.
                compose.onAllNodes(hasText(clip)).onLast().performClick()
                compose.waitFor("the button that starts the project") { shows("Start: 1 video") }
                press("Start: 1 video")
                compose.waitFor("the editor with its clip", timeoutMs = 30_000) { says("Preview") && says("Clip 1 of 1", substring = true) }
                press("Export")
                // Its file name's field may be further down than is built at this size; its own Export button is there at once.
                compose.waitFor("the export setup") { shows("File name") || compose.onAllNodes(hasText("Export") and hasClickAction()).fetchSemanticsNodes().size >= 2 }
            }
            runCatching { pressNamed("Close the editor") }
        } finally {
            report("large-text-export-setup.txt")
        }
    }

    @Test
    fun atTheLargestFontSizeANameForALookCanBeGiven() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            survey("The name for a look", dialogWith = "Name of the look", leave = { pressInTheDialog("Cancel") }) {
                openMode(AppMode.MUSIC_EDITOR)
                compose.waitFor("the Music Editor's home") { says("Settings") }
                // The pager may have the next tab's screen ready beside this one, with a Settings
                // button of its own; the first in the tree is the one on screen.
                compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
                compose.waitFor("the settings screen") { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
                val save = hasText("Save the look now in use")
                compose.onAllNodes(hasScrollToNodeAction() and scrollsVertically).onLast().performScrollToNode(save)
                pressThe(save)
                compose.waitFor("the dialog that asks for a name") { compose.onAllNodes(hasSetTextAction() and hasText("Name of the look")).fetchSemanticsNodes().isNotEmpty() }
            }
            runCatching { Espresso.pressBack() }
        } finally {
            report("large-text-settings-dialogs.txt")
        }
    }

    private companion object {
        const val OUT_OF_REACH = "OUT OF REACH: "
    }
}
