package com.acegears.drifter.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The two editors' shortest whole journeys, through the screen: open a file from the phone,
 * change it, export it, and find the new file in the phone's library with the length the
 * edit should give. This is the export service, its queue, the encoders and the saving of
 * the file, run for real. The originals are checked to be untouched.
 */
@RunWith(AndroidJUnit4::class)
class EditAndExportEndToEndTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    private val soundTitle = "Drifter test edit tone"

    /**
     * What the title adds to an exported WAV file: the export dialog offers the project's name,
     * which is the song's, as the file's title, and the file carries it after its sound.
     */
    private val titleInTheFile = SoundTagWriter.wavInfo(SoundTags(title = soundTitle)).size
    private val soundFolder = "Music/DrifterTest"
    private val videoTitle = "Drifter test convert clip"
    private val videoFolder = "Movies/DrifterTest"

    @Before
    fun allowWhatAUserWould() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission, readVideoPermission, Manifest.permission.POST_NOTIFICATIONS)
        removeEverything()
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        scenario?.close()
        removeEverything()
    }

    private fun removeEverything() {
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", soundFolder, soundTitle)
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", "Music/Drifter", soundTitle)
        TestMedia.removeFromLibrary(appContext, "video/mp4", videoFolder, videoTitle)
        TestMedia.removeFromLibrary(appContext, "video/mp4", "Movies/Drifter", videoTitle)
    }

    private fun shows(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    private fun openMode(mode: AppMode) {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(mode.shortLabel) and isSelectable()).performClick()
    }

    /**
     * Starting an export leads to the exports list. The list also holds earlier exports, so
     * what is waited for is the new file itself appearing in the phone's library, which
     * happens only once it is complete.
     */
    private fun waitForExportedFile(mimeType: String, folder: String, namePrefix: String): TestMedia.LibraryFile {
        // By a heading only the exports list has: the editors' homes carry "Exports and projects" too.
        compose.waitFor("the exports list") { shows("Exports") }
        compose.waitFor("the exported file in the phone's library", timeoutMs = 120_000) {
            TestMedia.findInLibrary(appContext, mimeType, folder, namePrefix).isNotEmpty()
        }
        compose.waitFor("the list to say it was saved") { shows("Saved · ", substring = true) }
        // The library reads a new file's length a moment after it appears (on Android 10 only when asked).
        compose.waitFor("the library to know the file's length", timeoutMs = 30_000) {
            TestMedia.findInLibrary(appContext, mimeType, folder, namePrefix).all { it.durationMs > 0 }
        }
        val made = TestMedia.findInLibrary(appContext, mimeType, folder, namePrefix)
        assertEquals("exported files: $made", 1, made.size)
        return made.single()
    }

    @Test
    fun aSoundIsDoubledInTheMusicEditorAndExportedAsANewFile() {
        val seconds = 3
        val file = TestMedia.scratch(appContext, "edit-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * seconds, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$soundTitle.wav", "audio/x-wav", soundFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        // The library has to know the file before the editor can offer it.
        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the music library to have scanned", timeoutMs = 60_000) { compose.onAllNodes(hasContentDescription("Search music")).fetchSemanticsNodes().isNotEmpty() }

        openMode(AppMode.MUSIC_EDITOR)
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.onNode(hasText("Edit a song from your library")).performClick()
        compose.waitFor("the tone among the songs to pick", timeoutMs = 60_000) { shows(soundTitle) }
        compose.onAllNodes(hasText(soundTitle) and hasClickAction()).onFirst().performClick()

        // Decoded and shown; then everything is selected and duplicated: twice as long.
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
        compose.onNode(hasText("Select all")).performClick()
        compose.onNode(hasText("Duplicate")).performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNode(hasText("Export") and hasClickAction()).performClick()
        compose.waitFor("the export dialog") { shows("Export the edited sound") }
        compose.onNode(hasText("WAV (uncompressed, exact)")).performClick()
        compose.onNode(hasText("Export") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        val made = waitForExportedFile("audio/x-wav", "Music/Drifter", soundTitle)
        assertTrue("length ${made.durationMs} ms", made.durationMs in (seconds * 2_000L - 100)..(seconds * 2_000L + 100))
        assertEquals(44L + seconds * 2 * 44_100 * 4 + titleInTheFile, made.sizeBytes)
        // The original is as it was.
        val original = TestMedia.findInLibrary(appContext, "audio/x-wav", soundFolder, soundTitle)
        assertEquals(listOf(file.length()), original.map { it.sizeBytes })
    }

    @Test
    fun aSoundIsSetToTwiceTheTempoAndExportedHalfAsLong() {
        val seconds = 3
        val file = TestMedia.scratch(appContext, "edit-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * seconds, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$soundTitle.wav", "audio/x-wav", soundFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the music library to have scanned", timeoutMs = 60_000) { compose.onAllNodes(hasContentDescription("Search music")).fetchSemanticsNodes().isNotEmpty() }
        openMode(AppMode.MUSIC_EDITOR)
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.onNode(hasText("Edit a song from your library")).performClick()
        compose.waitFor("the tone among the songs to pick", timeoutMs = 60_000) { shows(soundTitle) }
        compose.onAllNodes(hasText(soundTitle) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }

        // The tempo is asked for with a slider and applied; the screen then says what will be heard.
        // The tools are in rows that scroll sideways inside a page that scrolls down, and scrolling to a
        // button only moves its row. The page is taken to its end by its last line first.
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasText("Tempo") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the tempo dialog") { shows("Tempo of the whole sound") }
        compose.onNode(hasContentDescription("Tempo of the whole sound")).performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.waitFor("the dialog to say what was chosen") { shows("2.0 times as fast, at the same pitch") }
        compose.onNode(hasText("Apply")).performClick()
        compose.waitFor("the editor to say how the sound now plays") { shows("Plays 2.0 times as fast: 0:01.5 long.") }
        // It is one edit, and can be taken back and made again.
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("the note to go with the undo") { !shows("Plays 2.0 times as fast", substring = true) }
        compose.onNode(hasText("Redo")).performClick()
        compose.waitFor("the note to come back") { shows("Plays 2.0 times as fast: 0:01.5 long.") }

        compose.onNode(hasText("Export") and hasClickAction()).performClick()
        compose.waitFor("the export dialog") { shows("Export the edited sound") }
        compose.onNode(hasText("WAV (uncompressed, exact)")).performClick()
        compose.onNode(hasText("Export") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        val made = waitForExportedFile("audio/x-wav", "Music/Drifter", soundTitle)
        assertTrue("length ${made.durationMs} ms", made.durationMs in (seconds * 500L - 100)..(seconds * 500L + 100))
        assertEquals(44L + seconds * 44_100 / 2 * 4 + titleInTheFile, made.sizeBytes)
        val original = TestMedia.findInLibrary(appContext, "audio/x-wav", soundFolder, soundTitle)
        assertEquals(listOf(file.length()), original.map { it.sizeBytes })
    }

    @Test
    fun aSoundIsGivenAnEqualizerAndItsCutsAreSmoothed() {
        val seconds = 3
        val file = TestMedia.scratch(appContext, "edit-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * seconds, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$soundTitle.wav", "audio/x-wav", soundFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the music library to have scanned", timeoutMs = 60_000) { compose.onAllNodes(hasContentDescription("Search music")).fetchSemanticsNodes().isNotEmpty() }
        openMode(AppMode.MUSIC_EDITOR)
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.onNode(hasText("Edit a song from your library")).performClick()
        compose.waitFor("the tone among the songs to pick", timeoutMs = 60_000) { shows(soundTitle) }
        compose.onAllNodes(hasText(soundTitle) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
        // A new project smooths its cuts.
        assertTrue(shows("Smooth cuts on"))

        // The equalizer: one of its own settings, then one slider more, applied as one step.
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasText("Equalizer") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the equalizer") { shows("Equalizer of the whole sound") }
        compose.onNode(hasText("Bass boost") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the first band to follow the setting") { shows("31 Hz: +6 dB") }
        compose.onNode(hasContentDescription("Treble")).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(-3f) }
        compose.waitFor("treble to be set") { shows("Treble: -3 dB") }
        compose.onNode(hasText("Apply")).performClick()
        val words = "Equalizer: 31 Hz +6 dB, 62 Hz +5 dB, 125 Hz +4 dB, 250 Hz +2 dB, treble -3 dB."
        compose.waitFor("the editor to say what the equalizer does") { shows(words) }
        // Flat takes it off; Undo brings it back.
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasText("Flat") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the equalizer to be off") { !shows("Equalizer: ", substring = true) }
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("the equalizer to be back") { shows(words) }

        // Smoothing is a switch, and an edit like any other.
        // The page is at its end: scrolling up to the row's heading leaves the row itself in view under it.
        compose.onNode(hasText("Cut and arrange")).performScrollTo()
        compose.onNode(hasText("Smooth cuts on")).performScrollTo().performClick()
        compose.waitFor("smoothing to be off") { shows("Smooth cuts off") }
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("smoothing to be on again") { shows("Smooth cuts on") }

        compose.onNode(hasText("Export") and hasClickAction()).performClick()
        compose.waitFor("the export dialog") { shows("Export the edited sound") }
        compose.onNode(hasText("WAV (uncompressed, exact)")).performClick()
        compose.onNode(hasText("Export") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        val made = waitForExportedFile("audio/x-wav", "Music/Drifter", soundTitle)
        // The equalizer changes how it sounds, not how long it is.
        assertTrue("length ${made.durationMs} ms", made.durationMs in (seconds * 1_000L - 100)..(seconds * 1_000L + 100))
        assertEquals(44L + seconds * 44_100 * 4 + titleInTheFile, made.sizeBytes)
    }

    @Test
    fun aSecondSoundIsJoinedToTheFirstAndTheTwoAreExportedAsOne() {
        // Three seconds in stereo, and two seconds of another kind: one channel at half the rate.
        val file = TestMedia.scratch(appContext, "edit-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 3, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$soundTitle.wav", "audio/x-wav", soundFolder)
        val other = TestMedia.scratch(appContext, "edit-tone-two.wav")
        TestMedia.writeWav(other, TestMedia.toneSamples(22_050 * 2, 22_050, 1, hertz = 880.0), 22_050, 1)
        TestMedia.addToLibrary(appContext, other, "$soundTitle two.wav", "audio/x-wav", soundFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the music library to have scanned", timeoutMs = 60_000) { compose.onAllNodes(hasContentDescription("Search music")).fetchSemanticsNodes().isNotEmpty() }
        openMode(AppMode.MUSIC_EDITOR)
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.onNode(hasText("Edit a song from your library")).performClick()
        compose.waitFor("the tones among the songs to pick", timeoutMs = 60_000) { shows(soundTitle) && shows("$soundTitle two") }
        compose.onAllNodes(hasText(soundTitle) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
        compose.waitFor("the first sound's length") { shows("0:00.0 / 0:03.0") }

        // The second sound is chosen from the library's list, which takes the editor's place while choosing.
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        compose.onNode(hasText("From your library") and hasClickAction()).performScrollTo().performClick()
        compose.waitFor("the songs to add from", timeoutMs = 60_000) { shows("$soundTitle two") && !shows("Select all") }
        compose.onAllNodes(hasText("$soundTitle two") and hasClickAction()).onFirst().performClick()
        compose.waitFor("the two sounds as one", timeoutMs = 60_000) { shows("0:00.0 / 0:05.0") }
        val words = "Made of 2 sounds: $soundTitle.wav, $soundTitle two.wav (converted from 22.05 kHz mono)."
        compose.waitFor("the editor to say what it is made of") { shows(words) }
        // Adding a sound is an edit: it can be taken back and made again.
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("the first sound alone again") { shows("0:00.0 / 0:03.0") && !shows(words) }
        compose.onNode(hasText("Redo")).performClick()
        compose.waitFor("the two sounds as one again") { shows("0:00.0 / 0:05.0") && shows(words) }

        compose.onNode(hasText("Export") and hasClickAction()).performClick()
        compose.waitFor("the export dialog") { shows("Export the edited sound") }
        compose.onNode(hasText("WAV (uncompressed, exact)")).performClick()
        compose.onNode(hasText("Export") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        // Both sounds are under one name's beginning; the new file is the one in Music/Drifter.
        val made = waitForExportedFile("audio/x-wav", "Music/Drifter", soundTitle)
        assertTrue("length ${made.durationMs} ms", made.durationMs in 4_900L..5_100L)
        // Five seconds at the first sound's rate and channels.
        assertEquals(44L + 5 * 44_100 * 4 + titleInTheFile, made.sizeBytes)
    }

    @Test
    fun aSecondSoundIsPutUnderTheFirstSetAndTakenAwayAgain() {
        val file = TestMedia.scratch(appContext, "edit-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 3, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$soundTitle.wav", "audio/x-wav", soundFolder)
        val other = TestMedia.scratch(appContext, "edit-tone-two.wav")
        TestMedia.writeWav(other, TestMedia.toneSamples(22_050 * 2, 22_050, 1, hertz = 880.0), 22_050, 1)
        TestMedia.addToLibrary(appContext, other, "$soundTitle two.wav", "audio/x-wav", soundFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.MUSIC_PLAYER)
        compose.waitFor("the music library to have scanned", timeoutMs = 60_000) { compose.onAllNodes(hasContentDescription("Search music")).fetchSemanticsNodes().isNotEmpty() }
        openMode(AppMode.MUSIC_EDITOR)
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.onNode(hasText("Edit a song from your library")).performClick()
        compose.waitFor("the tones among the songs to pick", timeoutMs = 60_000) { shows(soundTitle) && shows("$soundTitle two") }
        compose.onAllNodes(hasText(soundTitle) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }

        // The page's last line brings its last rows into view; a button in a row is then scrolled to sideways.
        fun press(label: String) {
            compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
            compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
        }
        val name = "$soundTitle two.wav (converted from 22.05 kHz mono)"
        press("Under: from your library")
        compose.waitFor("the songs to choose from", timeoutMs = 60_000) { shows("$soundTitle two") && !shows("Select all") }
        compose.onAllNodes(hasText("$soundTitle two") and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor to say what is under", timeoutMs = 60_000) { shows("Under it: $name, from 0:00.0, at 50 %, its ends faded.") }
        // A sound under the edit does not make it longer.
        assertTrue(shows("0:00.0 / 0:03.0"))

        press("Level")
        compose.waitFor("the level dialog") { shows("Level of the sound under this one") }
        compose.onNode(hasContentDescription("Level of the sound under this one")).performSemanticsAction(SemanticsActions.SetProgress) { it(100f) }
        compose.waitFor("the dialog to say what was chosen") { shows("100 %") }
        compose.onNode(hasText("Apply")).performClick()
        compose.waitFor("the new level") { shows("Under it: $name, from 0:00.0, at 100 %, its ends faded.") }
        press("Repeat off")
        compose.waitFor("it to repeat") { shows("Under it: $name, from 0:00.0, at 100 %, repeating to the end, its ends faded.") }
        press("Fade ends on")
        compose.waitFor("its ends not to fade") { shows("Under it: $name, from 0:00.0, at 100 %, repeating to the end.") }
        // Taken away, and brought back by Undo.
        press("Remove")
        compose.waitFor("nothing under") { !shows("Under it: ", substring = true) }
        compose.onNode(hasText("Undo")).performClick()
        compose.waitFor("it to be back") { shows("Under it: $name, from 0:00.0, at 100 %, repeating to the end.") }

        compose.onNode(hasText("Export") and hasClickAction()).performClick()
        compose.waitFor("the export dialog") { shows("Export the edited sound") }
        compose.onNode(hasText("WAV (uncompressed, exact)")).performClick()
        compose.onNode(hasText("Export") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        val made = waitForExportedFile("audio/x-wav", "Music/Drifter", soundTitle)
        assertTrue("length ${made.durationMs} ms", made.durationMs in 2_900L..3_100L)
        assertEquals(44L + 3 * 44_100 * 4 + titleInTheFile, made.sizeBytes)
    }

    @Test
    fun aVideoIsShortenedAndExportedAsANewFile() {
        val file = TestMedia.scratch(appContext, "convert-clip.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 180))
        TestMedia.addToLibrary(appContext, file, "$videoTitle.mp4", "video/mp4", videoFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.VIDEO_PLAYER)
        val menu = hasContentDescription("More for $videoTitle")
        compose.waitFor("the clip in the video library", timeoutMs = 60_000) { compose.onAllNodes(menu).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(menu).onFirst().performClick()
        compose.waitFor("the clip's menu") { shows("Trim, convert or extract sound") }
        compose.onNode(hasText("Trim, convert or extract sound")).performClick()

        // Six seconds long; a second comes off each end.
        compose.waitFor("the export screen") { shows("From 0:00") && shows("To 0:0", substring = true) }
        compose.onAllNodesWithText("+1 s")[0].performClick()
        compose.onAllNodesWithText("−1 s")[1].performClick()
        compose.waitFor("the cut to show") { shows("From 0:01") && shows("Length 0:0", substring = true) }

        val export = compose.onNode(hasText("Export") and hasClickAction())
        // Scrolled into view where the screen scrolls; where it does not, it is already in view.
        runCatching { export.performScrollTo() }
        export.performClick()
        val made = waitForExportedFile("video/mp4", "Movies/Drifter", videoTitle)
        assertTrue("length ${made.durationMs} ms", made.durationMs in 3_700L..4_300L)
        val original = TestMedia.findInLibrary(appContext, "video/mp4", videoFolder, videoTitle)
        assertEquals(listOf(file.length()), original.map { it.sizeBytes })
    }

    /**
     * An export runs in a foreground service so that it goes on when the user leaves
     * Drifter. Here the user does just that: Export is pressed, then Home, and the file
     * still has to arrive. (Whether the export was still running at the moment of leaving
     * is not known to the test; the clip is made long enough to make that likely.)
     */
    @Test
    fun aVideoExportGoesOnAfterLeavingTheApp() {
        val file = TestMedia.scratch(appContext, "convert-clip.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 450))
        TestMedia.addToLibrary(appContext, file, "$videoTitle.mp4", "video/mp4", videoFolder)
        scenario = ActivityScenario.launch(MainActivity::class.java)

        openMode(AppMode.VIDEO_PLAYER)
        val menu = hasContentDescription("More for $videoTitle")
        compose.waitFor("the clip in the video library", timeoutMs = 60_000) { compose.onAllNodes(menu).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(menu).onFirst().performClick()
        compose.waitFor("the clip's menu") { shows("Trim, convert or extract sound") }
        compose.onNode(hasText("Trim, convert or extract sound")).performClick()

        // Fifteen seconds long; a second comes off the start, so that it has to be re-encoded.
        compose.waitFor("the export screen") { shows("From 0:00") }
        compose.onAllNodesWithText("+1 s")[0].performClick()
        compose.waitFor("the cut to show") { shows("From 0:01") }
        val export = compose.onNode(hasText("Export") and hasClickAction())
        runCatching { export.performScrollTo() }
        export.performClick()

        // Left at once, and nothing of the screen is looked at again. Under this test rule a
        // screen's own coroutines only run while the test looks at the screen, so from here on
        // the export has to get on without the screen: by itself, as it must when a person
        // presses Export and leaves.
        shell("input keyevent KEYCODE_HOME")

        // Drifter is no longer on screen, so the library is asked directly.
        val deadline = System.currentTimeMillis() + 180_000
        var made = emptyList<TestMedia.LibraryFile>()
        while (System.currentTimeMillis() < deadline) {
            made = TestMedia.findInLibrary(appContext, "video/mp4", "Movies/Drifter", videoTitle)
            if (made.isNotEmpty() && made.all { it.durationMs > 0 }) break
            Thread.sleep(500)
        }
        if (made.isEmpty()) {
            // Seen twice in many runs and never explained: say what the app itself knows of the export.
            val state = whatBecameOfTheExport()
            TestMedia.writeReport(appContext, "export-after-leaving.txt", "Android ${Build.VERSION.RELEASE}. $state")
            fail("no exported file three minutes after leaving the app. $state")
        }
        assertEquals("exported files: $made", 1, made.size)
        assertTrue("length ${made.single().durationMs} ms", made.single().durationMs in 13_500L..14_500L)
    }

    /**
     * For a failure's message: what the exports list holds for the newest exports, whether the
     * working file is still growing, and what Android says of the export service.
     */
    private fun whatBecameOfTheExport(): String {
        val rows = Room.databaseBuilder(appContext, DrifterDatabase::class.java, "drifter.db").addMigrations(*DrifterDatabase.MIGRATIONS).build().run {
            try {
                runBlocking { exportDao().observeAll().first() }
            } finally {
                close()
            }
        }
        val listed = rows.take(3).joinToString("; ") { "\"${it.title}\" ${it.status} \"${it.message.take(300)}\" (asked ${(System.currentTimeMillis() - it.createdAtMs) / 1000} s ago)" }
        val working = File(appContext.cacheDir, "export-tmp")
        fun sizes() = working.listFiles().orEmpty().joinToString(", ") { "${it.name} ${it.length()} bytes" }.ifEmpty { "none" }
        val before = sizes()
        Thread.sleep(3_000)
        val service = shell("dumpsys activity services ${appContext.packageName}").lineSequence()
            .dropWhile { "ExportService" !in it }
            .filter { line -> listOf("ExportService", "isForeground", "startRequested", "createTime", "lastActivity", "foregroundId").any { it in line } }
            .take(8).joinToString(" | ") { it.trim().take(160) }
        return "Exports listed, newest first: [$listed]. Working files: $before; three seconds later: ${sizes()}. " +
            "The export service, as Android has it: ${service.ifEmpty { "not running" }}."
    }
}
