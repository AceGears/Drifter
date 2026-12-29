package com.acegears.drifter.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From a video file on the phone to that video playing in Drifter's player, through the screen. */
@RunWith(AndroidJUnit4::class)
class VideoEndToEndTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val title = "Drifter test clip"
    private val folder = "Movies/DrifterTest"
    private val mime = "video/mp4"
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun putAVideoOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readVideoPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        val file = TestMedia.scratch(appContext, "clip.mp4")
        // Eight seconds, so that it is still playing while the test looks.
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 240))
        TestMedia.addToLibrary(appContext, file, "$title.mp4", mime, folder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        scenario?.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String, substring: Boolean = false) =
        compose.onAllNodes(hasContentDescription(description, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aVideoOnThePhoneIsListedOpensAndPlays() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.VIDEO_PLAYER.shortLabel) and isSelectable()).performClick()

        // Listed with its name and its length.
        compose.waitFor("the test clip in the video library", timeoutMs = 60_000) { says(title, substring = true) }
        compose.waitFor("the clip's length beside its name") { says("$title, 0:0", substring = true) }

        compose.onAllNodes(hasContentDescription(title, substring = true)).onFirst().performClick()

        // The player opens and reports that the video is playing.
        compose.waitFor("the video to play", timeoutMs = 30_000) { says("Pause") }

        // The subtitle options open from the player's controls and close with Back.
        compose.onNode(hasContentDescription("Subtitles, off")).performClick()
        compose.waitFor("the subtitle options") { shows("Subtitles") && shows("Off") && shows("Choose a subtitle file") }
        // Closed the way a tap beside the sheet closes it. (Not with Back: on the Android 10
        // emulator a Back key press did not reach the sheet over the video; see known-limitations.md.)
        compose.onNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("the subtitle options to close") { !shows("Choose a subtitle file") }

        // Back closes the player and returns to the library.
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the video library again") { says(title, substring = true) && !says("Pause") }
    }
}
