package com.acegears.drifter.app

import android.content.ContentUris
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.common.FrameStep
import com.acegears.drifter.core.common.SleepTimer
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.library.StillResult
import com.acegears.drifter.media.library.VideoRepository
import com.acegears.drifter.media.library.VideoStills
import com.acegears.drifter.media.playback.VideoPlayerController
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
    private var videoId = -1L

    @Before
    fun putAVideoOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readVideoPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        TestMedia.removeFromLibrary(appContext, "image/jpeg", "Pictures/Drifter", "Drifter test clip at")
        val file = TestMedia.scratch(appContext, "clip.mp4")
        // Eight seconds, so that it is still playing while the test looks.
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 240))
        videoId = ContentUris.parseId(TestMedia.addToLibrary(appContext, file, "$title.mp4", mime, folder))
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        scenario?.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        TestMedia.removeFromLibrary(appContext, "image/jpeg", "Pictures/Drifter", "Drifter test clip at")
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String, substring: Boolean = false) =
        compose.onAllNodes(hasContentDescription(description, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun openTheVideoLibrary() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.VIDEO_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test clip in the video library", timeoutMs = 60_000) { says(title, substring = true) }
    }

    private fun playTheClip() {
        compose.onAllNodes(hasContentDescription(title, substring = true)).onFirst().performClick()
        compose.waitFor("the video to play", timeoutMs = 30_000) { says("Pause") }
    }

    /** Paused, the video cannot end under the test and the player's controls stay on screen. */
    private fun pauseTheVideo() {
        compose.onNode(hasContentDescription("Pause")).performClick()
        compose.waitFor("the video to pause") { says("Play") && !says("Pause") }
    }

    private fun leaveThePlayer() {
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the player to close") { !says("Subtitles, ", substring = true) }
    }

    private fun closeTheSheet() {
        compose.onNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("the sheet to close") { !shows("Choose another file") }
    }

    private fun openThePlaylistsTab() {
        // The tabs are in a row that scrolls sideways; this one starts off its edge on a narrow screen.
        compose.onNode(hasText("Playlists") and isSelectable()).performScrollTo().performClick()
    }

    @Test
    fun aVideoIsPutInANewPlaylistPlayedFromItAndThePlaylistDeleted() {
        val list = "Drifter test list"
        openTheVideoLibrary()

        // From the video's menu: a new playlist that starts with this video.
        compose.onAllNodes(hasContentDescription("More for $title", substring = true)).onFirst().performClick()
        compose.waitFor("the video's menu") { shows("Add to a playlist") }
        compose.onNode(hasText("Add to a playlist")).performClick()
        compose.waitFor("the playlists of this video") { shows("Create with this video") }
        compose.onNode(hasSetTextAction()).performTextInput(list)
        compose.onNode(hasText("Create with this video")).performClick()
        // It is listed, ticked: the video is in it.
        compose.waitFor("the new playlist, ticked") {
            compose.onAllNodes(hasText(list) and isToggleable() and isOn()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Done")).performClick()

        // The Playlists tab lists it with its one video; opened, it shows the video.
        openThePlaylistsTab()
        compose.waitFor("the playlist with one video") { shows(list) && shows("1 video") }
        compose.onNode(hasText(list)).performClick()
        compose.waitFor("the playlist's own screen") { shows("Take out") && says(title, substring = true) }

        // Played from the playlist, and back to it.
        playTheClip()
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the playlist again") { shows("Take out") && !says("Pause") }

        // Taken out, the playlist is empty but still there; then it is deleted, after a question.
        compose.onNode(hasText("Take out")).performClick()
        compose.waitFor("the empty playlist") { shows("No videos in this playlist") }
        compose.onNode(hasContentDescription("More for this playlist")).performClick()
        compose.waitFor("the playlist's menu") { shows("Delete this playlist") }
        compose.onNode(hasText("Delete this playlist")).performClick()
        compose.waitFor("the question before deleting") { shows("Delete \"$list\"?") }
        compose.onNode(hasText("Delete")).performClick()
        compose.waitFor("the library again") { !shows("Delete this playlist") && compose.onAllNodes(hasText("Playlists") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
        openThePlaylistsTab()
        compose.waitFor("no playlists left") { shows("No playlists yet") }
        // The video itself is still in the library.
        compose.onNode(hasText("All videos") and isSelectable()).performScrollTo().performClick()
        compose.waitFor("the test clip, still listed") { says(title, substring = true) }
    }

    @Test
    fun theTimingOfASubtitleFileIsRememberedWithItsVideo() {
        openTheVideoLibrary()
        // A subtitle file of the test's own, kept for this video the way a chosen file is. (The
        // file chooser is Android's and cannot be pressed from here.)
        val words = TestMedia.scratch(appContext, "Drifter test words.srt")
        words.writeText("1\n00:00:00,000 --> 00:00:08,000\nDrifter test words\n")
        Room.databaseBuilder(appContext, DrifterDatabase::class.java, "drifter.db").addMigrations(*DrifterDatabase.MIGRATIONS).build().apply {
            runBlocking { videoStateDao().setSubtitle(videoId, Uri.fromFile(words).toString()) }
            close()
        }
        try {
            playTheClip()
            pauseTheVideo()
            compose.waitFor("the kept subtitle file to be read") { says("Subtitles, on") }
            compose.onNode(hasContentDescription("Subtitles, on")).performClick()
            compose.waitFor("the file's timing") { shows("Timing") && shows("No delay") }
            compose.onNode(hasText("+0.5 s")).performClick()
            compose.waitFor("half a second later") { shows("0.5 s later") }
            closeTheSheet()
            leaveThePlayer()

            // Opened again, the video has its file and the timing found for it.
            compose.waitFor("the video library again") { says(title, substring = true) }
            playTheClip()
            pauseTheVideo()
            compose.waitFor("the kept subtitle file to be read again") { says("Subtitles, on") }
            compose.onNode(hasContentDescription("Subtitles, on")).performClick()
            compose.waitFor("the timing as it was left") { shows("0.5 s later") }
            compose.onNode(hasText("Reset timing")).performClick()
            compose.waitFor("no delay again") { shows("No delay") }
            // Forgetting the file ends the test as it began.
            compose.onNode(hasText("Forget this file")).performClick()
            compose.waitFor("the file to be forgotten") { shows("Choose a subtitle file") }
            compose.onNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitFor("the sheet to close") { !shows("Choose a subtitle file") }
            leaveThePlayer()
        } finally {
            words.delete()
        }
    }

    @Test
    fun aSleepTimerIsSetSaidOnItsButtonAndTakenOff() {
        openTheVideoLibrary()
        playTheClip()
        pauseTheVideo()
        // The button is in a row that scrolls sideways.
        compose.onNode(hasContentDescription("Sleep timer, off")).performScrollTo().performClick()
        compose.waitFor("the sleep timer's choices") { shows("Sleep timer") && shows("15 minutes") && shows("2 hours") }
        compose.onNode(hasText("15 minutes")).performSemanticsAction(SemanticsActions.OnClick)
        // What is left is said in whole minutes, rounded up: fifteen for the first minute.
        compose.waitFor("the timer to be said on its button") { says("Sleep timer. Stops in 15 min") }
        assertTrue("the choices did not close", !shows("2 hours"))

        compose.onNode(hasContentDescription("Sleep timer. Stops in", substring = true)).performScrollTo().performClick()
        compose.waitFor("the sleep timer's choices again") { shows("2 hours") }
        compose.onAllNodes(hasText("Off")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("the timer to be off") { says("Sleep timer, off") }
        leaveThePlayer()
    }

    /**
     * A timer that is over pauses the video. Shown with a player of the test's own, built as
     * the app builds its one, and a timer of a second and a half: the screen offers nothing
     * shorter than five minutes.
     */
    @Test
    fun aSleepTimerThatIsOverPausesTheVideo() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val name = "drifter-test-sleep.db"
        appContext.deleteDatabase(name)
        val database = Room.databaseBuilder(appContext, DrifterDatabase::class.java, name).addMigrations(*DrifterDatabase.MIGRATIONS).build()
        val controller = VideoPlayerController(appContext, VideoRepository(appContext, database.videoStateDao(), UserPreferencesRepository(appContext)))
        try {
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoId).toString()
            val video = Video(videoId, uri, title, "$title.mp4", folder, 8_000, 320, 240, 0, mime, 0, 0)
            instrumentation.runOnMainSync { controller.open(listOf(video), 0, resume = false) }
            compose.waitFor("the video to play in the test's own player", timeoutMs = 30_000) { controller.state.value.isPlaying }

            instrumentation.runOnMainSync { controller.setSleepTimer(SleepTimer(System.currentTimeMillis() + 1_500)) }
            assertNotNull("no timer was set", controller.sleepTimer.value)
            compose.waitFor("the timer to pause the video") { !controller.state.value.isPlaying && controller.sleepTimer.value == null }
            // Paused where it was, not played to its end: the clip is eight seconds long.
            assertFalse("the video ended", controller.state.value.ended)
            var first = 0L
            var later = 0L
            instrumentation.runOnMainSync { first = controller.positionMs.value }
            Thread.sleep(800)
            instrumentation.runOnMainSync { later = controller.positionMs.value }
            assertEquals("the video went on after the timer", first, later)
            assertTrue("it stopped at $first ms, which is not within the clip", first in 1..7_500)

            // A timer taken off before it is over pauses nothing.
            instrumentation.runOnMainSync {
                controller.play()
                controller.setSleepTimer(SleepTimer(System.currentTimeMillis() + 1_000))
                controller.setSleepTimer(null)
            }
            Thread.sleep(1_800)
            assertTrue("a timer that was taken off paused the video", controller.state.value.isPlaying)
        } finally {
            instrumentation.runOnMainSync { controller.close() }
            // Closing saves the place the video was at, a moment later and on another thread: the
            // test's database must still be open then (closed too soon, that write failed one run).
            Thread.sleep(800)
            database.close()
            appContext.deleteDatabase(name)
        }
    }

    @Test
    fun aStepOfOneFramePausesThePlayingVideo() {
        openTheVideoLibrary()
        playTheClip()
        // The buttons are in a row that scrolls sideways.
        compose.onNode(hasContentDescription("Forward one frame. Pauses the video.")).performScrollTo().performClick()
        compose.waitFor("the video to be paused by the step") { says("Play") && !says("Pause") }
        compose.onNode(hasContentDescription("Back one frame. Pauses the video.")).performScrollTo().performClick()
        compose.waitFor("the video still paused") { says("Play") && !says("Pause") }
        leaveThePlayer()
    }

    /**
     * Steps of one frame move the player to the places the rule gives, forward and back, and
     * stop at the start. Shown with a player of the test's own, where the place can be read
     * to the millisecond; which picture is then on the screen no test looks at.
     */
    @Test
    fun stepsOfOneFrameMoveThePlayerByAFrameEachWay() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val name = "drifter-test-frames.db"
        appContext.deleteDatabase(name)
        val database = Room.databaseBuilder(appContext, DrifterDatabase::class.java, name).addMigrations(*DrifterDatabase.MIGRATIONS).build()
        val controller = VideoPlayerController(appContext, VideoRepository(appContext, database.videoStateDao(), UserPreferencesRepository(appContext)))
        fun place(): Long {
            var at = 0L
            instrumentation.runOnMainSync { at = controller.positionMs.value }
            return at
        }
        try {
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoId).toString()
            val video = Video(videoId, uri, title, "$title.mp4", folder, 8_000, 320, 240, 0, mime, 0, 0)
            instrumentation.runOnMainSync { controller.open(listOf(video), 0, resume = false) }
            compose.waitFor("the video to play in the test's own player", timeoutMs = 30_000) { controller.state.value.isPlaying }

            // A step pauses a playing video.
            instrumentation.runOnMainSync { controller.stepFrame(forward = true) }
            compose.waitFor("the step to pause the video") { !controller.state.value.isPlaying }

            instrumentation.runOnMainSync { controller.seekTo(1_000) }
            val rate = controller.state.value.frameRate
            val length = controller.state.value.durationMs
            var expected = 1_000L
            repeat(3) {
                expected = FrameStep.forward(expected, length, rate)
                instrumentation.runOnMainSync { controller.stepFrame(forward = true) }
                Thread.sleep(400)
                assertEquals("after step ${it + 1} forward (frame rate $rate)", expected, place())
            }
            // Three frames of a clip made at thirty a second are a tenth of a second, whatever rate the file states.
            assertTrue("three frames forward came to $expected ms (frame rate $rate)", expected in 1_040L..1_160L)
            expected = FrameStep.back(expected, rate)
            instrumentation.runOnMainSync { controller.stepFrame(forward = false) }
            Thread.sleep(400)
            assertEquals("after a step back", expected, place())
            assertFalse("a step started the video", controller.state.value.isPlaying)

            // At the start a step back stays there.
            instrumentation.runOnMainSync {
                controller.seekTo(0)
                controller.stepFrame(forward = false)
            }
            Thread.sleep(400)
            assertEquals("a step back at the start", 0L, place())
        } finally {
            instrumentation.runOnMainSync { controller.close() }
            // Closing saves the place the video was at, a moment later and on another thread: the
            // test's database must still be open then (closed too soon, that write failed one run).
            Thread.sleep(800)
            database.close()
            appContext.deleteDatabase(name)
        }
    }

    private val stillsFolder = "Pictures/Drifter"
    private val stillsPrefix = "Drifter test clip at"

    /** The mean brightness (0 to 255) of a saved picture, and its size. */
    private fun brightnessAndSize(uri: String): Triple<Int, Int, Int> {
        val bitmap = appContext.contentResolver.openInputStream(Uri.parse(uri)).use { BitmapFactory.decodeStream(it) }
        var sum = 0L
        for (y in 0 until bitmap.height step 4) {
            for (x in 0 until bitmap.width step 4) {
                val pixel = bitmap.getPixel(x, y)
                sum += (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
            }
        }
        val count = ((bitmap.height + 3) / 4) * ((bitmap.width + 3) / 4)
        return Triple((sum / count).toInt(), bitmap.width, bitmap.height)
    }

    /**
     * The test's video grows brighter from its first frame to its last, so a picture saved
     * early is dark and one saved late is light: that is how the moment is told.
     */
    @Test
    fun aPictureSavedFromAVideoIsANewFileOfTheMomentAsked() {
        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoId).toString()
        val video = Video(videoId, uri, title, "$title.mp4", folder, 8_000, 320, 240, 0, mime, 0, 0)
        val before = TestMedia.findInLibrary(appContext, mime, folder, title).map { it.sizeBytes }
        val stills = VideoStills(appContext)
        val early = runBlocking { stills.save(video, 1_000) }
        val late = runBlocking { stills.save(video, 6_000) }
        assertTrue("the early picture: $early", early is StillResult.Saved)
        assertTrue("the late picture: $late", late is StillResult.Saved)
        early as StillResult.Saved
        late as StillResult.Saved
        assertEquals("Drifter test clip at 0.01.000.jpg", early.name)
        assertEquals("Drifter test clip at 0.06.000.jpg", late.name)
        assertEquals(stillsFolder, early.where)
        assertTrue("not listed among the phone's pictures", early.inLibrary)
        assertEquals(2, TestMedia.findInLibrary(appContext, "image/jpeg", stillsFolder, stillsPrefix).size)

        val (dark, width, height) = brightnessAndSize(early.uri)
        val (light, _, _) = brightnessAndSize(late.uri)
        assertEquals("the picture's width", 320, width)
        assertEquals("the picture's height", 240, height)
        assertEquals("what the result says of its size", 320 to 240, early.width to early.height)
        // Frame 30 of 240 and frame 180 of 240, on a brightness that runs from 40 to 210.
        assertTrue("the early picture's brightness $dark", dark in 30..90)
        assertTrue("the late picture's brightness $light", light in 140..200)

        // The same moment again is one more file, not the first one written over.
        val again = runBlocking { stills.save(video, 1_000) }
        assertTrue("the second picture of the same moment: $again", again is StillResult.Saved)
        assertTrue("the same name twice", (again as StillResult.Saved).name != early.name)
        assertEquals(2, TestMedia.findInLibrary(appContext, "image/jpeg", stillsFolder, "Drifter test clip at 0.01.000").size)
        // The video is as it was.
        assertEquals(before, TestMedia.findInLibrary(appContext, mime, folder, title).map { it.sizeBytes })
    }

    @Test
    fun aPictureSavedFromThePlayerIsSaidInThePlayerAndIsThere() {
        openTheVideoLibrary()
        playTheClip()
        // The button is in a row that scrolls sideways. It pauses the video: the picture saved is the one that stays.
        compose.onNode(hasContentDescription("Save this picture as a new file. Pauses the video.")).performScrollTo().performClick()
        compose.waitFor("the player to say where the picture went", timeoutMs = 30_000) {
            compose.onAllNodes(hasText("Picture saved to Pictures/Drifter as Drifter test clip at 0.0", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("the video was not paused", says("Play") && !says("Pause"))
        assertEquals(1, TestMedia.findInLibrary(appContext, "image/jpeg", stillsFolder, stillsPrefix).size)
        leaveThePlayer()
    }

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
