package com.acegears.drifter.app

import android.content.ComponentName
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.playback.PlaybackService
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * From a sound file on the phone to that sound playing: the file is put into the phone's
 * media library, the app is allowed to read it, and everything after that is done through
 * the screen as a person would. What is checked at the end is the player itself.
 */
@RunWith(AndroidJUnit4::class)
class MusicEndToEndTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val title = "Drifter test tone"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"
    private val seconds = 8
    private var launched: ActivityScenario<MainActivity>? = null
    private val scenario: ActivityScenario<MainActivity> get() = launched!!

    @Before
    fun putASoundOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        val file = TestMedia.scratch(appContext, "tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * seconds, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$title.wav", mime, folder)
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (launched == null) return
        onPlayer { it.pause() }
        scenario.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
    }

    /** Runs [block] with a controller of the playback service, on the thread the player lives on. */
    private fun <T> onPlayer(block: (MediaController) -> T): T {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val controller = MediaController.Builder(appContext, token).buildAsync().get(30, TimeUnit.SECONDS)
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            result = runCatching { block(controller) }
            controller.release()
        }
        return result!!.getOrThrow()
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aSoundOnThePhoneIsFoundListedAndPlayed() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()

        // Found by the scan and shown on the music home, by its name.
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }

        // Search finds it by a word from the middle of its name.
        compose.onNode(hasContentDescription("Search music")).performClick()
        compose.waitFor("the search field") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("test tone")
        compose.waitFor("the tone among the search results") {
            compose.onAllNodes(hasText(title, substring = true) or hasContentDescription(title, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the music home again") { says("Search music") }

        // Play it.
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }

        // The player agrees, has this sound, and time is passing in it.
        val (playing, playingTitle, first) = onPlayer { Triple(it.isPlaying, it.mediaMetadata.title?.toString(), it.currentPosition) }
        assertTrue("the screen says playing, the player does not", playing)
        Thread.sleep(1_500)
        val second = onPlayer { it.currentPosition }
        assertTrue("position went from $first to $second ms in 1.5 s", second - first in 900..3_000)
        val queued = onPlayer { player -> (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.title?.toString() } }
        assertTrue("queue: $queued, playing: $playingTitle", title in queued)

        // The mini player above the tabs shows what plays; pause through it.
        compose.onAllNodesWithContentDescription("Pause").onFirst().performClick()
        compose.waitFor("the player to say it is paused") { !says("Pause") && says("Play") }
        assertFalse(onPlayer { it.isPlaying })
        val paused = onPlayer { it.currentPosition }
        Thread.sleep(700)
        assertEquals("the position moved while paused", paused, onPlayer { it.currentPosition })

        // The mini player opens Now Playing, which shows the same sound and closes with Back.
        // Its name is tapped, not its middle: on a narrow screen the middle is the Previous button.
        val names = compose.onAllNodes(hasText(title), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { shows("Now playing") && says("Show queue") && says("Artwork for $title") }
        compose.onNode(hasContentDescription("Show queue")).performClick()
        compose.waitFor("the queue with the tone in it") {
            compose.onAllNodes(hasText(title, substring = true) or hasContentDescription(title, substring = true)).fetchSemanticsNodes().size >= 2
        }
        // The queue is a sheet in its own window: the phone's Back key closes it, then Now Playing.
        Espresso.pressBack()
        compose.waitFor("the queue to close") { says("Show queue") }
        Espresso.pressBack()
        compose.waitFor("the music home after Now Playing") { !shows("Now playing") && says("Search music") }

        // A widget on the home screen shows the same sound, and its Play button plays it.
        val widget = HostedWidget.place(widthDp = 300, heightDp = 140)
        if (widget != null) {
            try {
                val drawn = widget.waitFor { title in it && "Play" in it }
                assertTrue("the widget drew: $drawn", title in drawn && "Play" in drawn && "Next track" in drawn)
                assertTrue("the widget's Play button could not be pressed", widget.press("Play"))
                val deadline = System.currentTimeMillis() + 20_000
                while (!onPlayer { it.isPlaying } && System.currentTimeMillis() < deadline) Thread.sleep(300)
                assertTrue("the widget's Play button did not start playback", onPlayer { it.isPlaying })
                // And the widget follows: its button becomes Pause.
                val after = widget.waitFor(timeoutMs = 20_000) { "Pause" in it }
                assertTrue("the widget still drew: $after", "Pause" in after)
            } finally {
                widget.remove()
            }
        }
    }
}
