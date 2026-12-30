package com.acegears.drifter.app

import android.Manifest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * The phone's font size at its largest (200 %) on the screens that only exist with a sound
 * or a video open: Now Playing, the queue, the equalizer, the lyrics, the sound editor, the
 * Video Editor with each of its panels, and the video player with its sheets. Drifter's own
 * words must all fit; a name the user gave (here: the test's files) may be shortened.
 *
 * Every screen is tried even when an earlier one could not be reached, so that one run says
 * everything there is to say.
 */
@RunWith(AndroidJUnit4::class)
class LargeTextWithMediaTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val tone = "Drifter test large tone"
    private val toneFolder = "Music/DrifterTest"
    private val clip = "Drifter test large clip"
    private val clipFolder = "Movies/DrifterTest"

    private val found = LinkedHashMap<String, List<String>>()
    private val notReached = LinkedHashMap<String, String>()

    @Before
    fun allowWhatAUserWouldAndSetTheLargestFont() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission, readVideoPermission, Manifest.permission.POST_NOTIFICATIONS)
        removeEverything()
        emptyTheQueue()
        shell("settings put system font_scale 2.0")
        Thread.sleep(1_500)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        shell("settings put system font_scale 1.0")
        emptyTheQueue()
        scenario?.close()
        removeEverything()
    }

    private fun removeEverything() {
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", toneFolder, tone)
        TestMedia.removeFromLibrary(appContext, "video/mp4", clipFolder, clip)
    }

    private fun shows(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String, substring: Boolean = false) =
        compose.onAllNodes(hasContentDescription(description, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun openMode(mode: AppMode) {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(mode.shortLabel) and isSelectable()).performClick()
    }

    /** Presses the first control with this text, scrolled into view where its row scrolls. */
    private fun press(text: String) {
        val node = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
    }

    /** Presses the first control a screen reader would call this, scrolled into view where its row scrolls. */
    private fun pressNamed(description: String, substring: Boolean = false) {
        val node = compose.onAllNodes(hasContentDescription(description, substring = substring)).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
    }

    /** One screen: [reach] it, note what is cut off there, [leave] it. A screen not reached is noted, not thrown. */
    private fun survey(screen: String, leave: () -> Unit = {}, reach: () -> Unit) {
        try {
            reach()
            found[screen] = compose.cutOffTextScrollingWithoutTouch()
        } catch (error: Throwable) {
            notReached[screen] = error.message?.let { if (it.length > 900) it.take(300) + " … " + it.takeLast(600) else it } ?: error.javaClass.simpleName
        }
        runCatching { leave() }
    }

    private fun report(name: String) {
        val lines = found.entries.joinToString("\n") { (screen, cut) -> "$screen: " + if (cut.isEmpty()) "nothing" else cut.joinToString(" | ") }
        val missed = notReached.entries.joinToString("\n") { (screen, why) -> "$screen: NOT REACHED ($why)" }
        TestMedia.writeReport(appContext, name, "At the largest font size (200 %):\n$lines\n$missed")
        assertTrue("screens not reached: $notReached", notReached.isEmpty())
        // The test's own files stand for names a user gave: a title, a file name, a line that carries one.
        // A track's line of artist and album is such a line, also when the file names no artist and
        // Drifter says so in the artist's place: it is one line beside the title and may be shortened.
        val problems = found.mapValues { (_, cut) -> cut.filterNot { "Drifter test" in it || "Unknown artist" in it } }.filterValues { it.isNotEmpty() }
        assertTrue("Drifter's own text cut off at the largest font size: $problems", problems.isEmpty())
    }

    private fun closeTheSheet() {
        compose.onNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test
    fun atTheLargestFontSizeTheMusicScreensStillFit() {
        val file = TestMedia.scratch(appContext, "large-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 20, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$tone.wav", "audio/x-wav", toneFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            survey("Now Playing") {
                openMode(AppMode.MUSIC_PLAYER)
                compose.waitFor("the tone on the music home", timeoutMs = 60_000) { shows(tone) }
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
            }
            survey("The queue", leave = { closeTheSheet() }) {
                pressNamed("Show queue")
                compose.waitFor("the queue") { says("Close sheet") }
            }
            survey("The equalizer", leave = { Espresso.pressBack() }) {
                press("Equalizer")
                compose.waitFor("the equalizer") { shows("Audio enhancement") && says("Frequency response curve") }
                // Switched on, so that all of its settings are there.
                if (!shows("Reset")) press("Audio enhancement")
                compose.waitForIdle()
            }
            survey("The lyrics", leave = { Espresso.pressBack() }) {
                compose.waitFor("Now Playing after the equalizer") { says("Show queue") && !shows("Audio enhancement") }
                press("Lyrics")
                compose.waitFor("the lyrics screen") { shows("No lyrics for this track") }
            }
            survey("The sound editor", leave = { pressNamed("Back") }) {
                compose.waitFor("Now Playing after the lyrics") { says("Close Now Playing") && !shows("No lyrics for this track") }
                pressNamed("Close Now Playing")
                openMode(AppMode.MUSIC_EDITOR)
                compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
                press("Edit a song from your library")
                compose.waitFor("the tone among the songs to pick", timeoutMs = 60_000) { shows(tone) }
                compose.onAllNodes(hasText(tone) and hasClickAction()).onFirst().performClick()
                compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
            }
        } finally {
            report("large-text-music.txt")
        }
    }

    @Test
    fun atTheLargestFontSizeTheVideoScreensStillFit() {
        val file = TestMedia.scratch(appContext, "large-clip.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 240))
        TestMedia.addToLibrary(appContext, file, "$clip.mp4", "video/mp4", clipFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            survey("The video player") {
                openMode(AppMode.VIDEO_PLAYER)
                compose.waitFor("the clip in the video library", timeoutMs = 60_000) { says(clip, substring = true) }
                compose.onAllNodes(hasContentDescription(clip, substring = true)).onFirst().performClick()
                compose.waitFor("the video to play", timeoutMs = 30_000) { says("Pause") }
                // Paused, the video cannot end under the test and its controls stay on screen.
                compose.onNode(hasContentDescription("Pause")).performClick()
                compose.waitFor("the video to pause") { says("Play") && !says("Pause") }
            }
            survey("The video player's speeds", leave = { closeTheSheet() }) {
                pressNamed("Playback speed", substring = true)
                compose.waitFor("the speeds") { shows("1× (normal)") }
            }
            survey("The video player's subtitle options", leave = { closeTheSheet() }) {
                pressNamed("Subtitles, off")
                compose.waitFor("the subtitle options") { shows("Choose a subtitle file") }
            }
            survey("The video player's sleep timer", leave = { closeTheSheet() }) {
                pressNamed("Sleep timer, off")
                compose.waitFor("the sleep timer's choices") { shows("2 hours") }
            }
            scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitFor("the player to close") { !says("Subtitles, ", substring = true) }

            survey("The Video Editor") {
                openMode(AppMode.VIDEO_EDITOR)
                compose.waitFor("the Video Editor's home") { shows("New project from your videos") }
                press("New project from your videos")
                compose.waitFor("the clip among the videos to choose from", timeoutMs = 60_000) { shows(clip) }
                // The last one in the tree: the Video tab beside this one may have the clip listed too.
                compose.onAllNodes(hasText(clip)).onLast().performClick()
                compose.waitFor("the button that starts the project") { shows("Start: 1 video") }
                press("Start: 1 video")
                compose.waitFor("the editor with its clip", timeoutMs = 30_000) { says("Preview") && says("Clip 1 of 1", substring = true) }
                compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
                compose.waitFor("the clip's tools") { shows("Transition") }
            }
            for (panel in listOf("Trim", "Speed", "Sound", "Picture", "Transition", "Text")) {
                survey("The Video Editor's panel $panel", leave = { press("Done") }) {
                    // The page scrolls down and the tools' row sideways: the page first, by a line of its own.
                    compose.onAllNodes(hasText("320 × 240", substring = true)).onFirst().performScrollTo()
                    press(panel)
                    compose.waitFor("the panel $panel") { shows("Done") }
                }
            }
            runCatching { pressNamed("Close the editor") }
        } finally {
            report("large-text-video.txt")
        }
    }
}
