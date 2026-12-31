package com.acegears.drifter.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The queue's order is changed in its sheet, by a row's arrows and by holding a row and
 * dragging it, and what is checked is the player's own order.
 */
@RunWith(AndroidJUnit4::class)
class QueueOrderTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val prefix = "Drifter test queue"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"
    private var launched: ActivityScenario<MainActivity>? = null

    @Before
    fun putThreeSoundsOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
        emptyTheQueue()
        for (name in listOf("alpha", "bravo", "charlie")) {
            val file = TestMedia.scratch(appContext, "queue-$name.wav")
            TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 6, 44_100, 2), 44_100, 2)
            TestMedia.addToLibrary(appContext, file, "$prefix $name.wav", mime, folder)
        }
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (launched == null) return
        emptyTheQueue()
        launched?.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
    }

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    /** The titles of the player's queue, in the player's order. */
    private fun order(): List<String> =
        onPlayer { player -> (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.title?.toString().orEmpty() } }

    @Test
    fun aRowOfTheQueueIsMovedByItsArrowAndByHoldingAndDraggingIt() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        val ours = hasText(prefix, substring = true) or hasContentDescription(prefix, substring = true)
        compose.waitFor("one of the three sounds on the music home", timeoutMs = 60_000) { compose.onAllNodes(ours).fetchSemanticsNodes().isNotEmpty() }

        // Played from the home, the whole library is the queue; then paused, so that nothing moves
        // by itself. The library learns of the three files one after another: until the queue
        // has all three it is emptied and started again.
        val play = hasText("Play") or hasContentDescription("Play")
        val deadline = System.currentTimeMillis() + 60_000
        var before = emptyList<String>()
        while (true) {
            compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(play).onFirst().performClick()
            compose.waitFor("the player to say it is playing") { says("Pause") }
            compose.onAllNodesWithContentDescription("Pause").onFirst().performClick()
            compose.waitFor("the player to say it is paused") { !says("Pause") && says("Play") }
            before = order()
            if (before.count { it.startsWith(prefix) } >= 3 || System.currentTimeMillis() > deadline) break
            emptyTheQueue()
            Thread.sleep(1_500)
        }
        assertTrue("the queue is $before", before.count { it.startsWith(prefix) } >= 3)
        val (first, second, third) = before

        // Now Playing, by the name in the mini player (the lowest on screen), and its queue.
        val playing = onPlayer { it.mediaMetadata.title?.toString().orEmpty() }
        val names = compose.onAllNodes(hasText(playing), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { says("Show queue") }
        compose.onNode(hasContentDescription("Show queue")).performClick()
        compose.waitFor("the queue's rows, each with its arrows") { says("Move $first down") && says("Move $third up") }
        assertTrue("the queue does not say that a row can be dragged: ${compose.screenText()}",
            compose.onAllNodes(hasText("Hold a row and drag it", substring = true)).fetchSemanticsNodes().isNotEmpty())

        // The way without a gesture: the first row's arrow puts it second.
        compose.onNode(hasContentDescription("Move $first down")).performClick()
        compose.waitFor("the first two to have changed places in the player") { order().take(3) == listOf(second, first, third) }

        // Held and dragged: the third row, taken up by its name and carried two rows up, lands first.
        val row = hasText(third) and hasClickAction() and hasAnyDescendant(hasContentDescription("Move $third up"))
        compose.waitFor("the third row") { compose.onAllNodes(row).fetchSemanticsNodes().size == 1 }
        compose.onNode(row).performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            // A first small step, as a finger makes: it is what tells the list that this is not a scroll.
            moveBy(Offset(0f, -2f))
            repeat(10) { moveBy(Offset(0f, -height * 2f / 10f)) }
            up()
        }
        compose.waitFor("the third row to be first in the player") { order().take(3) == listOf(third, second, first) }
        // Nothing was started by letting go: the player is still paused, on the track it was on.
        assertEquals(playing, onPlayer { it.mediaMetadata.title?.toString().orEmpty() })
        assertTrue("letting the row go started playback", !onPlayer { it.isPlaying })
    }
}
