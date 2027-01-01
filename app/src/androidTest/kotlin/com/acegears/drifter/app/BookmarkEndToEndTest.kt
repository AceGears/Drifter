package com.acegears.drifter.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bookmarks in the music player, through the screen: a place in the track that plays is
 * kept with a name, a second one without, the same place is refused, a press on one moves
 * the player there, one is removed after a question, and what is left is in the database
 * under the track's id.
 */
@RunWith(AndroidJUnit4::class)
class BookmarkEndToEndTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var launched: ActivityScenario<MainActivity>? = null
    private val title = "Drifter test bookmark tone"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"

    @Before
    fun putASoundOnThePhoneAndOpenTheApp() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "bookmark-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 40, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$title.wav", mime, folder)
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (launched == null) return
        emptyTheQueue()
        launched?.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun openTheBookmarks(chip: String) {
        compose.onNode(hasText(chip) and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the bookmarks' sheet") { shows("Name (optional)") }
    }

    private fun closeTheSheet() {
        compose.onNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("the sheet to close") { !shows("Name (optional)") }
    }

    private fun keepThisPlace() {
        compose.onNode(hasText("Bookmark this place", substring = true) and hasClickAction()).performClick()
    }

    @Test
    fun aPlaceInATrackIsKeptGoneBackToAndRemoved() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }
        // Paused, so that the place is where the test puts it.
        compose.onAllNodesWithContentDescription("Pause").onFirst().performClick()
        compose.waitFor("the player to say it is paused") { !says("Pause") && says("Play") }
        val trackId = onPlayer { it.seekTo(12_000); it.currentMediaItem?.mediaId?.toLongOrNull() }
        assertTrue("the playing track has no id", trackId != null && trackId > 0)

        // Now Playing, by the name in the mini player (the lowest on screen).
        val names = compose.onAllNodes(hasText(title), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { says("Show queue") }

        // Twelve seconds in, with a name.
        openTheBookmarks("Bookmarks")
        compose.waitFor("the button to say where the player is") { shows("Bookmark this place, 0:12") }
        assertTrue(compose.screenText(), compose.onAllNodes(hasText("No place in this track is kept yet", substring = true)).fetchSemanticsNodes().isNotEmpty())
        compose.onNode(hasSetTextAction() and hasText("Name (optional)")).performTextReplacement("  The   solo ")
        // Seen before it is used, as a person would: once (Android 15) the field was empty and the list
        // unchanged twenty seconds after this step, and what was on screen could not say which was lost.
        compose.waitFor("the name in its field") { shows("  The   solo ") }
        keepThisPlace()
        compose.waitFor("the bookmark in the list, named and placed") { says("The solo, at 0:12") }
        // The same place again is refused, with the reason, and nothing is added.
        keepThisPlace()
        compose.waitFor("the reason") { shows("There is already a bookmark here: The solo.") }
        closeTheSheet()

        // Thirty seconds in, without a name: called by its place.
        onPlayer { it.seekTo(30_000) }
        openTheBookmarks("Bookmarks · 1")
        compose.waitFor("the button to say the new place") { shows("Bookmark this place, 0:30") }
        keepThisPlace()
        compose.waitFor("the second bookmark") { says("Bookmark at 0:30") && says("The solo, at 0:12") }

        // A press on the first takes the player back there. On its name, where a finger goes: on a
        // narrow screen the row's middle is its Rename button.
        compose.onNode(hasContentDescription("The solo, at 0:12") and hasClickAction()).performTouchInput { click(Offset(width * 0.15f, height / 2f)) }
        compose.waitFor("the sheet to close after going there") { !shows("Name (optional)") }
        compose.waitFor("the player to be at the bookmark") { onPlayer { it.currentPosition } in 11_500L..12_500L }

        // Removing asks first, and takes that one only.
        openTheBookmarks("Bookmarks · 2")
        compose.onAllNodes(hasText("Remove") and hasClickAction()).onFirst().performClick()
        compose.waitFor("the question") { shows("Remove this bookmark?") }
        assertTrue(compose.screenText(), shows("The solo, at 0:12. Only the bookmark is removed; the track is not changed."))
        // The question's own button: the one whose window also holds the question.
        compose.onNode(hasText("Remove") and hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasText("Remove this bookmark?")))).performClick()
        compose.waitFor("the first bookmark to be gone and the second to stay") { !says("The solo, at 0:12") && says("Bookmark at 0:30") }

        // The one that is left is given a name, tidied like a new one's; the place stays.
        compose.onAllNodes(hasText("Rename") and hasClickAction()).onFirst().performClick()
        compose.waitFor("the question for a name") { shows("Name this bookmark") }
        assertTrue(compose.screenText(), shows("At 0:30. Without a name it is called by its place."))
        compose.onNode(hasSetTextAction() and hasText("Bookmark name")).performTextReplacement("  Last   chorus ")
        compose.onNode(hasText("Save") and hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasText("Name this bookmark")))).performClick()
        compose.waitFor("the bookmark under its new name") { says("Last chorus, at 0:30") && !says("Bookmark at 0:30") }
        closeTheSheet()
        compose.waitFor("the chip to count one") { shows("Bookmarks · 1") }

        // What is kept is in Drifter's database, under the track's id.
        val kept = Room.databaseBuilder(appContext, DrifterDatabase::class.java, "drifter.db").addMigrations(*DrifterDatabase.MIGRATIONS).build().run {
            try {
                runBlocking { bookmarkDao().of(trackId!!) }
            } finally {
                close()
            }
        }
        assertEquals("kept: $kept", 1, kept.size)
        assertTrue("kept: $kept", kept.single().label == "Last chorus" && kept.single().positionMs in 29_500L..30_500L)
        // Tidied away again, so that the next run starts without it.
        Room.databaseBuilder(appContext, DrifterDatabase::class.java, "drifter.db").addMigrations(*DrifterDatabase.MIGRATIONS).build().run {
            try {
                runBlocking { kept.forEach { bookmarkDao().delete(it.id) } }
            } finally {
                close()
            }
        }
    }
}
