package com.acegears.drifter.app

import android.Manifest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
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
 * Screens the other tests do not open: the equalizer and the lyrics from Now Playing, and
 * the Video Editor's own screen with its timeline. Each is opened the way a user would and
 * made to do one real thing.
 */
@RunWith(AndroidJUnit4::class)
class MoreScreensTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val tone = "Drifter test screens tone"
    private val toneFolder = "Music/DrifterTest"
    private val clip = "Drifter test editor clip"
    private val clipFolder = "Movies/DrifterTest"

    @Before
    fun allowWhatAUserWould() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission, readVideoPermission, Manifest.permission.POST_NOTIFICATIONS)
        removeEverything()
        emptyTheQueue()
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        emptyTheQueue()
        scenario?.close()
        removeEverything()
    }

    private fun removeEverything() {
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", toneFolder, tone)
        TestMedia.removeFromLibrary(appContext, "video/mp4", clipFolder, clip)
        TestMedia.removeFromLibrary(appContext, "video/mp4", "Movies/Drifter", clip)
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

    @Test
    fun theEqualizerAndTheLyricsOpenFromNowPlaying() {
        val file = TestMedia.scratch(appContext, "screens-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 20, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$tone.wav", "audio/x-wav", toneFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the tone on the music home", timeoutMs = 60_000) { shows(tone) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }

        // Now Playing, by the name in the mini player (the lowest one on screen).
        val names = compose.onAllNodes(hasText(tone), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { shows("Now playing") && shows("Equalizer") && shows("Lyrics") }

        // The equalizer: its switch, its curve, and a setting that can be changed.
        press("Equalizer")
        compose.waitFor("the equalizer") { shows("Audio enhancement") && says("Frequency response curve") }
        press("Audio enhancement")
        compose.waitFor("the equalizer's settings") { shows("Mono audio") || shows("Reset") }
        Espresso.pressBack()
        compose.waitFor("Now Playing after the equalizer") { shows("Now playing") && !shows("Audio enhancement") }

        // Lyrics: none yet; typed in, saved, and shown as lines.
        press("Lyrics")
        compose.waitFor("the lyrics screen without lyrics") { shows("No lyrics for this track") }
        press("Write or paste")
        compose.waitFor("the lyrics editor") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("[00:00.50] First line of the test\n[00:15.00] Second line of the test")
        press("Save")
        compose.waitFor("the typed lyrics on screen") {
            shows("First line of the test", substring = true) && shows("Second line of the test", substring = true)
        }
        // The time stamps were understood, not shown.
        compose.waitFor("the time stamps to be gone") { !shows("[00:00.50]", substring = true) }
    }

    /** Makes a six-second video, starts a Video Editor project from it and waits for the editor. */
    private fun openTheEditorWithOneClip() {
        val file = TestMedia.scratch(appContext, "editor-clip.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 180))
        TestMedia.addToLibrary(appContext, file, "$clip.mp4", "video/mp4", clipFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.VIDEO_EDITOR)
        compose.waitFor("the Video Editor's home") { shows("New project from your videos") }
        press("New project from your videos")
        compose.waitFor("the list of videos to choose from") { shows("Tick the videos to use") }
        compose.waitFor("the clip among the videos to choose from", timeoutMs = 60_000) { shows(clip) }
        // The last one in the tree: the Video tab beside this one may have the clip listed too.
        compose.onAllNodes(hasText(clip)).onLast().performClick()
        compose.waitFor("the button that starts the project") { shows("Start: 1 video") }
        press("Start: 1 video")

        // The editor: a preview, a timeline with the one clip, nothing to undo yet.
        compose.waitFor("the editor with its clip", timeoutMs = 30_000) { says("Preview") && says("Clip 1 of 1", substring = true) }
    }

    @Test
    fun theEditorsPreviewPlaysTheProject() {
        openTheEditorWithOneClip()
        // Pressing the picture plays; the clock leaves zero, which only a playing preview does.
        compose.onNode(hasContentDescription("Preview")).performClick()
        compose.waitFor("the preview to be playing and past its first second", timeoutMs = 90_000) {
            !shows("0:00 / 0:06") && !shows("cannot be", substring = true)
        }
        compose.onNode(hasContentDescription("Preview")).performClick()
        compose.waitFor("the preview to be paused") { says("Play") }
        assertTrue("the preview reported a failure", !shows("cannot be", substring = true))
        compose.onNode(hasContentDescription("Close the editor")).performClick()
        compose.waitFor("the Video Editor's home again") { shows("New project from your videos") }
    }

    @Test
    fun theClipToolsChangeTheClipAndWhatIsExported() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Speed") && shows("Sound") && shows("Picture") }

        // Twice as fast: the six seconds become three, and the clip says what was done to it.
        press("Speed")
        compose.waitFor("the speeds") { shows("2×") && shows("0.5×") }
        press("2×")
        compose.waitFor("the project at half its length") { shows("0:00 / 0:03") && shows("2× speed", substring = true) }
        press("Done")

        // The picture: turned, mirrored, and put back.
        press("Picture")
        compose.waitFor("the picture's tools") { shows("Turn right") && shows("Mirror") && shows("Crop") }
        press("Turn right")
        compose.waitFor("the clip to say it is turned") { shows("turned", substring = true) }
        press("Mirror")
        compose.waitFor("the clip to say it is mirrored") { shows("mirrored", substring = true) }
        press("Crop")
        compose.waitFor("the four sides to cut") { says("Cut from the left") && says("Cut from the bottom") }
        compose.onNode(hasContentDescription("Cut from the left")).performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        compose.waitFor("the clip to say it is cropped") { shows("cropped", substring = true) }
        press("Done")
        compose.waitFor("the picture's tools again") { shows("Reset picture") }
        press("Reset picture")
        compose.waitFor("the picture as it was") {
            !shows("turned", substring = true) && !shows("mirrored", substring = true) && !shows("cropped", substring = true)
        }
        press("Done")

        // The sound: half as loud.
        press("Sound")
        compose.waitFor("the sound's tools") { says("Clip volume") && says("Fade in") && says("Fade out") }
        compose.onNode(hasContentDescription("Clip volume")).performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        compose.waitFor("the clip to say its volume") { shows("volume 50 %", substring = true) }
        press("Done")

        // The preview plays the changed clip.
        compose.onNode(hasContentDescription("Preview")).performClick()
        compose.waitFor("the preview to be playing the faster clip", timeoutMs = 90_000) {
            !shows("0:00 / 0:03") && !shows("cannot be", substring = true)
        }
        compose.onNode(hasContentDescription("Preview")).performClick()

        // And the export is the three seconds, as a new file; the original is as it was.
        val original = TestMedia.findInLibrary(appContext, "video/mp4", clipFolder, clip).map { it.sizeBytes }
        press("Export")
        compose.waitFor("the export screen") { shows("File name") || compose.onAllNodes(hasText("Export") and hasClickAction()).fetchSemanticsNodes().size >= 2 }
        val export = compose.onAllNodes(hasText("Export") and hasClickAction()).onLast()
        runCatching { export.performScrollTo() }
        export.performClick()
        // By a heading only the exports list has: the editors' homes carry "Exports and projects" too.
        compose.waitFor("the exports list") { shows("Exports") }
        compose.waitFor("the exported file in the phone's library", timeoutMs = 180_000) {
            TestMedia.findInLibrary(appContext, "video/mp4", "Movies/Drifter", clip).isNotEmpty()
        }
        compose.waitFor("the library to know the file's length", timeoutMs = 30_000) {
            TestMedia.findInLibrary(appContext, "video/mp4", "Movies/Drifter", clip).all { it.durationMs > 0 }
        }
        val made = TestMedia.findInLibrary(appContext, "video/mp4", "Movies/Drifter", clip).single()
        assertTrue("length ${made.durationMs} ms", made.durationMs in 2_600L..3_400L)
        assertEquals(original, TestMedia.findInLibrary(appContext, "video/mp4", clipFolder, clip).map { it.sizeBytes })
    }

    @Test
    fun aTransitionIsChosenForAClipAndThePreviewStillPlays() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Transition") }
        press("Transition")
        compose.waitFor("the kinds of transition") { shows("Cut") && shows("Fade through black") && shows("Fade through white") }
        press("Fade through black")
        compose.waitFor("the clip to say how it ends") { shows("then fades through black", substring = true) && shows("Transition length 1 s") }
        compose.onNode(hasContentDescription("Transition length")).performSemanticsAction(SemanticsActions.SetProgress) { it(2_000f) }
        compose.waitFor("the new length") { shows("Transition length 2 s") }
        press("Fade through white")
        compose.waitFor("the other colour, at the length already set") {
            shows("then fades through white", substring = true) && shows("Transition length 2 s")
        }
        press("Done")

        // The preview plays the project with its fade, through to a later second.
        compose.onNode(hasContentDescription("Preview")).performClick()
        compose.waitFor("the preview to be playing", timeoutMs = 90_000) { !shows("0:00 / 0:06") && !shows("cannot be", substring = true) }
        compose.onNode(hasContentDescription("Preview")).performClick()

        // And a cut takes it away again.
        press("Transition")
        compose.waitFor("the kinds of transition again") { shows("Cut") }
        press("Cut")
        compose.waitFor("the clip without a transition") { !shows("then fades", substring = true) }
        compose.onNode(hasContentDescription("Close the editor")).performClick()
        compose.waitFor("the Video Editor's home again") { shows("New project from your videos") }
    }

    @Test
    fun wordsArePutOnAClipChangedAndRemoved() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Text") }
        press("Text")
        compose.waitFor("somewhere to type") { shows("Words to show") && shows("Add text") }
        compose.onNode(hasSetTextAction()).performTextInput("Hello there")
        press("Add text")
        compose.waitFor("the clip to say it carries a text") { shows("1 text", substring = true) && shows("Shown from 0:00.0 to 0:06.0 of this clip.") }

        // Its four sides open one at a time; where it stands and how it looks can be set.
        press("When")
        compose.waitFor("the time it shows") { says("When the text shows") && shows("Show for the whole clip") }
        press("Where")
        compose.waitFor("its place") { says("Across") && says("Down") && shows("Top") }
        press("Top")
        compose.waitFor("the text near the top") { shows("Down 12 %") }
        press("Look")
        compose.waitFor("its size and colours") { says("Text size") && shows("Yellow") }
        press("Yellow")

        // Other words.
        press("Words")
        compose.waitFor("the words to change") { shows("Set words") }
        compose.onNode(hasSetTextAction()).performTextReplacement("Second words")
        press("Set words")
        compose.waitFor("the new words on the text's chip") { says("Text 1 of 1: Second words") }

        // The preview plays the clip with its text.
        compose.onNode(hasContentDescription("Preview")).performClick()
        compose.waitFor("the preview to be playing", timeoutMs = 90_000) { !shows("0:00 / 0:06") && !shows("cannot be", substring = true) }
        compose.onNode(hasContentDescription("Preview")).performClick()

        press("Remove text")
        compose.waitFor("the clip without a text") { !shows("1 text", substring = true) && shows("Words to show") }
        compose.onNode(hasContentDescription("Close the editor")).performClick()
        compose.waitFor("the Video Editor's home again") { shows("New project from your videos") }
    }

    @Test
    fun aMessageAtTheFootOfTheScreenCanBeClosed() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Split") }
        // The playhead is put at the very start, where a clip cannot be cut: the editor says so in a message.
        val position = compose.onNode(hasContentDescription("Position in the project"))
        val range = position.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!!.range
        position.performSemanticsAction(SemanticsActions.SetProgress) { it(range.start) }
        compose.waitFor("the playhead at the start") { shows("0:00 / 0:06") }
        press("Split")
        compose.waitFor("the message") { shows("Move the playhead inside a clip", substring = true) }
        // Under a test, as with a screen reader, a message stays for a long time. It has a button that closes it.
        compose.onNode(hasContentDescription("Dismiss")).performClick()
        compose.waitFor("the message to be gone") { !shows("Move the playhead inside a clip", substring = true) }
        assertTrue("the clip was cut after all", says("Clip 1 of 1", substring = true))
        compose.onNode(hasContentDescription("Close the editor")).performClick()
    }

    @Test
    fun aLongTimelineDrawsOnlyTheClipsNearTheView() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Duplicate") }
        // Four clips of six seconds, drawn as large as the timeline goes: many screens wide.
        for (count in 2..4) {
            press("Duplicate")
            compose.waitFor("$count clips") { says("Clip 1 of $count", substring = true) && shows("/ 0:${count * 6}", substring = true) }
        }
        repeat(4) { press("Zoom in") }
        compose.waitForIdle()

        val position = compose.onNode(hasContentDescription("Position in the project"))
        val range = position.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!!.range
        // At the start the first clip is there and the last, screens away, is not drawn at all.
        position.performSemanticsAction(SemanticsActions.SetProgress) { it(range.start) }
        compose.waitFor("the start of the timeline: the first clip drawn, the last not") {
            says("Clip 1 of 4", substring = true) && !says("Clip 4 of 4", substring = true)
        }
        // At the end it is the other way round: the row has followed the playhead.
        position.performSemanticsAction(SemanticsActions.SetProgress) { it(range.endInclusive) }
        compose.waitFor("the end of the timeline: the last clip drawn, the first not", timeoutMs = 30_000) {
            says("Clip 4 of 4", substring = true) && !says("Clip 1 of 4", substring = true)
        }
        // And back, so that what was left out is drawn again when it is wanted.
        position.performSemanticsAction(SemanticsActions.SetProgress) { it(range.start) }
        compose.waitFor("the start again", timeoutMs = 30_000) { says("Clip 1 of 4", substring = true) && !says("Clip 4 of 4", substring = true) }
        compose.onNode(hasContentDescription("Close the editor")).performClick()
    }

    @Test
    fun aVideoEditorProjectIsMadeSplitAndUndone() {
        openTheEditorWithOneClip()
        compose.onAllNodes(hasContentDescription("Clip 1 of 1", substring = true)).onFirst().performClick()
        compose.waitFor("the clip's tools") { shows("Split") && shows("Trim") }

        // The playhead goes to the middle of the six seconds, and the clip is cut there.
        val position = compose.onNode(hasContentDescription("Position in the project"))
        val range = position.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!!.range
        position.performSemanticsAction(SemanticsActions.SetProgress) { it((range.start + range.endInclusive) / 2) }
        compose.waitFor("the playhead in the middle", timeoutMs = 30_000) { shows("0:03 / 0:06") || shows("0:02 / 0:06") }
        press("Split")
        compose.waitFor("two clips after the split") { says("Clip 1 of 2", substring = true) && says("Clip 2 of 2", substring = true) }

        // Undo takes the cut back; redo makes it again.
        press("Undo")
        compose.waitFor("one clip after undo") { says("Clip 1 of 1", substring = true) }
        press("Redo")
        compose.waitFor("two clips after redo") { says("Clip 2 of 2", substring = true) }

        // Closing keeps the project: it is listed on the editor's home.
        compose.onNode(hasContentDescription("Close the editor")).performClick()
        compose.waitFor("the Video Editor's home again") { shows("New project from your videos") }
        // On a small screen the project is below what the list has built; scrolling there builds it.
        compose.waitFor("the project on the Video Editor's home") {
            runCatching { compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("2 clips", substring = true)) }
            shows("2 clips", substring = true)
        }
    }
}
