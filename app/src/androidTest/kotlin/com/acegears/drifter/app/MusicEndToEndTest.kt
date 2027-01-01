package com.acegears.drifter.app

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.TrackEdit
import com.acegears.drifter.core.database.AlbumEditEntity
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.TrackEntity
import com.acegears.drifter.core.database.toEntity
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.library.LibrarySyncer
import com.acegears.drifter.media.library.MediaStoreAudioSource
import kotlinx.coroutines.runBlocking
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
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * seconds, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$title.wav", mime, folder)
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (launched == null) return
        emptyTheQueue()
        scenario.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun rowWith(text: String) =
        compose.onAllNodes(hasText(text, substring = true) and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()

    private fun openTheEditorFor(shownTitle: String) {
        compose.onAllNodes(hasContentDescription("More options for $shownTitle")).onFirst().performClick()
        compose.waitFor("the track's menu") { shows("Edit details") }
        compose.onNode(hasText("Edit details")).performClick()
        // The fields can be saved once what the file says has been read.
        compose.waitFor("the edit screen, with the file read") { rowWith("Kept in Drifter only") }
    }

    @Test
    fun aTracksDetailsAreEditedShownFoundBySearchAndPutBack() {
        val renamed = "Drifter test morning"
        val artist = "Drifter test players"
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }

        // Found by search, where each result has its menu.
        compose.onNode(hasContentDescription("Search music")).performClick()
        compose.waitFor("the search field") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("test tone")
        compose.waitFor("the tone among the search results") { says("More options for $title") }

        // A new title and an artist.
        openTheEditorFor(title)
        compose.onNode(hasSetTextAction() and hasText("Title")).performTextReplacement(renamed)
        compose.onNode(hasSetTextAction() and hasText("Artist")).performTextReplacement(artist)
        compose.onNode(hasText("Save")).performClick()

        // The same result (it still matches by its file's name) now shows them.
        compose.waitFor("the result under its new title") { says("More options for $renamed") && rowWith(artist) }
        // Search finds it by the new title and by the new artist.
        compose.onNode(hasSetTextAction()).performTextReplacement("test morning")
        compose.waitFor("the track found by its new title") { says("More options for $renamed") }
        compose.onNode(hasSetTextAction()).performTextReplacement("test players")
        compose.waitFor("the track found by its new artist") { says("More options for $renamed") }

        // The edit screen says what was edited, and "As in the file" puts the file's own back.
        openTheEditorFor(renamed)
        compose.waitFor("what was edited, in words") { rowWith("Edited in Drifter: title and artist.") }
        compose.onNode(hasText("As in the file")).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("test tone")
        compose.waitFor("the track under its file's title again") { says("More options for $title") && !rowWith(artist) }
        compose.onNode(hasSetTextAction()).performTextReplacement("test players")
        compose.waitFor("nothing found by the artist that was taken away") { !says("More options for $title") && !says("More options for $renamed") }
    }

    @Test
    fun aPlayingTracksNewDetailsReachThePlayerWithoutStoppingIt() {
        val renamed = "Drifter test evening"
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }
        // The tone is eight seconds long: it follows itself so that it is still playing at the end of the test.
        onPlayer { it.repeatMode = Player.REPEAT_MODE_ONE }
        try {
            compose.onNode(hasContentDescription("Search music")).performClick()
            compose.waitFor("the search field") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).performTextInput("test tone")
            compose.waitFor("the tone among the search results") { says("More options for $title") }
            openTheEditorFor(title)
            compose.onNode(hasSetTextAction() and hasText("Title")).performTextReplacement(renamed)
            compose.onNode(hasText("Save")).performClick()

            // The queue's own copy of the track is given the new title, and playback goes on.
            compose.waitFor("the player to carry the new title") { onPlayer { it.mediaMetadata.title?.toString() } == renamed }
            val (playing, error, count) = onPlayer { Triple(it.isPlaying, it.playerError?.errorCodeName, it.mediaItemCount) }
            assertTrue("playing $playing, error $error", playing && error == null)
            assertEquals("the queue's length changed", 1, count)
            val first = onPlayer { it.currentPosition }
            Thread.sleep(1_200)
            assertTrue("time stood still at $first ms", onPlayer { it.currentPosition } != first)

            // Put back, the player has the file's title again.
            openTheEditorFor(renamed)
            compose.waitFor("what was edited, in words") { rowWith("Edited in Drifter: title.") }
            compose.onNode(hasText("As in the file")).performClick()
            compose.waitFor("the player to carry the file's title again") { onPlayer { it.mediaMetadata.title?.toString() } == title }
            assertTrue("no longer playing", onPlayer { it.isPlaying })
        } finally {
            onPlayer { it.repeatMode = Player.REPEAT_MODE_OFF }
        }
    }

    /** The test tone as the library's own reading of the phone lists it, in [database]. */
    private suspend fun theTonesRow(database: DrifterDatabase): TrackEntity {
        val syncer = LibrarySyncer(MediaStoreAudioSource(appContext), database, UserPreferencesRepository(appContext))
        val deadline = System.currentTimeMillis() + 60_000
        // Android lists a new file a moment after it is added, and its length a moment after that.
        while (System.currentTimeMillis() < deadline) {
            syncer.sync()
            database.trackDao().visible().firstOrNull { it.fileName.startsWith(title) }?.let { return it }
            Thread.sleep(500)
        }
        throw AssertionError("the library never listed the test tone")
    }

    @Test
    fun anAlbumIsRenamedAsAWholeAndPutBack() {
        val renamed = "Drifter test album"
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }

        // What Android calls the tone's album (for a file without tags, usually its folder), read
        // the way the library reads it, into a database of the test's.
        val name = "drifter-test-albums.db"
        appContext.deleteDatabase(name)
        val database = Room.databaseBuilder(appContext, DrifterDatabase::class.java, name).addMigrations(*DrifterDatabase.MIGRATIONS).build()
        val album = try {
            runBlocking { theTonesRow(database).album }.ifEmpty { "Unknown album" }
        } finally {
            database.close()
            appContext.deleteDatabase(name)
        }

        // The library's albums, and the tone's among them.
        compose.onNode(hasText("Albums") and hasClickAction()).performScrollTo().performClick()
        val card = hasClickAction() and hasText(album) and !isSelectable()
        compose.waitFor("the tone's album, \"$album\", in the library") { compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(card).onFirst().performClick()
        compose.waitFor("the album's own screen") { says("Rename this album") }

        // A new name for the whole album.
        compose.onNode(hasContentDescription("Rename this album")).performClick()
        compose.waitFor("the rename screen, with the files read") { rowWith("Kept in Drifter only") }
        compose.onNode(hasSetTextAction() and hasText("Album name")).performTextReplacement(renamed)
        compose.onNode(hasText("Save")).performClick()
        // The open album's heading follows, and its track is still in it.
        compose.waitFor("the album under its new name") { shows(renamed) && says("More options for $title") }

        // So does the list of albums.
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the albums, with the new name") { !says("Rename this album") && rowWith(renamed) }
        compose.onNode(hasClickAction() and hasText(renamed)).performClick()
        compose.waitFor("the renamed album's screen") { says("Rename this album") && says("More options for $title") }

        // The rename screen says what the files call it, and puts that back.
        compose.onNode(hasContentDescription("Rename this album")).performClick()
        compose.waitFor("that it was renamed here") { rowWith("Renamed in Drifter.") }
        compose.onNode(hasText("As in the files")).performClick()
        compose.waitFor("the album under its files' name again") { !shows(renamed) && says("More options for $title") }
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitFor("the albums, without the new name") { !says("Rename this album") && !rowWith(renamed) }
    }

    /** The library's own reading of the phone, with a database of the test's: an edit is still there after the file's row is written again. */
    @Test
    fun anEditedTrackKeepsItsDetailsWhenTheLibraryReadsItsFileAgain() = runBlocking {
        val name = "drifter-test-library.db"
        appContext.deleteDatabase(name)
        val database = Room.databaseBuilder(appContext, DrifterDatabase::class.java, name).addMigrations(*DrifterDatabase.MIGRATIONS).build()
        try {
            val syncer = LibrarySyncer(MediaStoreAudioSource(appContext), database, UserPreferencesRepository(appContext))
            val found = theTonesRow(database)
            assertEquals(title, found.title)

            // Edited, then the file's row is written again, as when the file changes or comes back.
            database.trackEditDao().put(TrackEdit(title = "Drifter test evening", year = 1984).toEntity(found.id))
            database.trackDao().deleteByIds(listOf(found.id))
            syncer.sync()
            val again = database.trackDao().byIds(listOf(found.id)).single()
            assertEquals("Drifter test evening", again.title)
            assertEquals(1984, again.year)
            // What was not edited is the file's, and the row sorts by the title it shows.
            assertEquals(found.artist, again.artist)
            assertEquals(found.durationMs, again.durationMs)
            assertTrue("sorted as ${again.sortTitle}", again.sortTitle.contains("evening"))

            // Without the edit, the file's own title is back.
            database.trackEditDao().delete(found.id)
            database.trackDao().deleteByIds(listOf(found.id))
            syncer.sync()
            assertEquals(title, database.trackDao().byIds(listOf(found.id)).single().title)

            // The same for a name given to the track's whole album: laid over, the album still the same album.
            database.trackEditDao().putAlbum(AlbumEditEntity(found.albumId, "Drifter test album"))
            database.trackDao().deleteByIds(listOf(found.id))
            syncer.sync()
            val inRenamed = database.trackDao().byIds(listOf(found.id)).single()
            assertEquals("Drifter test album", inRenamed.album)
            assertEquals(found.albumId, inRenamed.albumId)
            assertEquals(title, inRenamed.title)
            database.trackEditDao().deleteAlbum(found.albumId)
            database.trackDao().deleteByIds(listOf(found.id))
            syncer.sync()
            assertEquals(found.album, database.trackDao().byIds(listOf(found.id)).single().album)
        } finally {
            database.close()
            appContext.deleteDatabase(name)
        }
    }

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
        // The visualizer has the screen to itself when asked, with nothing of Now Playing left
        // under it; Back brings Now Playing back. On the emulator animations are off, so it
        // says why nothing moves where the picture would be.
        compose.onNode(hasContentDescription("Full-screen visualizer")).performClick()
        compose.waitFor("the full-screen visualizer") { says("Close the full-screen visualizer") && !says("Show queue") }
        assertTrue("it does not say why it rests: ${compose.screenText()}", shows("Visualizers rest while animations are off."))
        assertTrue("it does not name what plays: ${compose.screenText()}", shows(title))
        Espresso.pressBack()
        compose.waitFor("Now Playing after the full-screen visualizer") { shows("Now playing") && says("Show queue") && !says("Close the full-screen visualizer") }
        compose.onNode(hasContentDescription("Full-screen visualizer")).performClick()
        compose.waitFor("the full-screen visualizer again") { says("Close the full-screen visualizer") }
        compose.onNode(hasContentDescription("Close the full-screen visualizer")).performClick()
        compose.waitFor("Now Playing after the visualizer's own button") { says("Show queue") && !says("Close the full-screen visualizer") }
        compose.onNode(hasContentDescription("Show queue")).performClick()
        compose.waitFor("the queue with the tone in it") {
            compose.onAllNodes(hasText(title, substring = true) or hasContentDescription(title, substring = true)).fetchSemanticsNodes().size >= 2
        }
        // The queue is a sheet in its own window: the phone's Back key closes it, then Now Playing.
        // On Android 16 a press has, six times now, left the sheet open, twice with a Back key
        // through Android's own input doing nothing either while a press outside the sheet
        // closed it. Whether that is the app's doing is not known, so a press that does
        // nothing is written down with what could be seen of the windows and of where the
        // sheet lay, and pressed again as a person would; three presses that all do nothing
        // fail the test.
        compose.waitFor("the queue's sheet") { says("Close sheet") }
        // A sheet is there for a test from the moment it is composed, also while it still lies
        // below the screen's foot, where a person sees nothing of it; and Material's sheet
        // (read in its source) takes Back only once it is more up than down. So this waits as
        // a person would, until the sheet's heading is on the screen, and says how long that
        // took. A sheet that does not come up is the fault itself, said as such.
        val heading = "Queue  ·"
        fun up(place: Triple<Int, Int, Int>?) = place != null && place.second <= place.third
        val asked = System.currentTimeMillis()
        var place = compose.placeOf(heading)
        while (!up(place) && System.currentTimeMillis() < asked + 10_000) {
            Thread.sleep(100)
            place = compose.placeOf(heading)
        }
        val cameUpAfter = System.currentTimeMillis() - asked
        if (!up(place)) {
            throw AssertionError(
                "the queue's sheet was asked for and had not come up ten seconds later: its heading lies ${place.inWords()}. " +
                    "The keyboard: ${keyboard()}. On screen: ${compose.screenText()}",
            )
        }
        if (cameUpAfter > 2_000) {
            TestMedia.writeReport(
                appContext,
                "queue-sheet-slow.txt",
                "Android ${android.os.Build.VERSION.RELEASE}. The queue's sheet took $cameUpAfter ms to come up after it was there for the test; its heading then lay ${place.inWords()}. The keyboard: ${keyboard()}.",
            )
        }
        var presses = 0
        val unanswered = StringBuilder()
        while (says("Close sheet") && presses < 3) {
            presses++
            Espresso.pressBack()
            val until = System.currentTimeMillis() + 5_000
            while (says("Close sheet") && System.currentTimeMillis() < until) Thread.sleep(250)
            if (says("Close sheet")) {
                var focused = false
                scenario.onActivity { focused = it.hasWindowFocus() }
                // Which window Android itself says has the focus: the sheet's own, the activity's, or something of the system's.
                val windows = shell("dumpsys window").lineSequence()
                    .filter { "mCurrentFocus" in it || "mFocusedApp" in it || "mFocusedWindow" in it }
                    .map { it.trim().take(160) }.distinct().take(4).joinToString("; ")
                unanswered.append(
                    "Press $presses of Back left the queue's sheet open five seconds later; the activity's own window had the focus: $focused; " +
                        "Android's windows: $windows; the sheet's heading lay ${compose.placeOf(heading).inWords()}; the keyboard: ${keyboard()}. ",
                )
            }
        }
        if (says("Close sheet")) {
            // Before the test fails: does anything still close the sheet? A Back key as a finger's
            // would arrive (through Android's own input), then the sheet's own way without any Back.
            fun goes(): Boolean {
                val until = System.currentTimeMillis() + 5_000
                while (says("Close sheet") && System.currentTimeMillis() < until) Thread.sleep(250)
                return !says("Close sheet")
            }
            shell("input keyevent 4")
            val byKey = goes()
            var byPress = false
            if (!byKey) {
                compose.onAllNodesWithContentDescription("Close sheet").onFirst().performSemanticsAction(SemanticsActions.OnClick)
                byPress = goes()
            }
            val after = when {
                byKey -> "A Back key through Android's input then closed it."
                byPress -> "A Back key through Android's input did nothing either; a press outside the sheet then closed it."
                else -> "Neither a Back key through Android's input nor a press outside the sheet closed it."
            }
            throw AssertionError("three presses of Back did not close the queue's sheet. $unanswered$after On screen: ${compose.screenText()}")
        }
        if (unanswered.isNotEmpty()) {
            TestMedia.writeReport(appContext, "back-and-the-queue.txt", "Android ${android.os.Build.VERSION.RELEASE}. ${unanswered}Press $presses closed it.")
        }
        // A press that was only late may have closed Now Playing as well.
        if (says("Show queue")) Espresso.pressBack()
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

    @Test
    fun withAFadeBetweenTracksSetATrackThatFollowsItselfGoesOnPlaying() {
        val preferences = UserPreferencesRepository(appContext)
        runBlocking { preferences.setTrackFadeSeconds(2) }
        try {
            compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
            compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
            compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }
            val play = hasText("Play") or hasContentDescription("Play")
            compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(play).onFirst().performClick()
            compose.waitFor("the player to say it is playing") { says("Pause") }

            // The one track is set to follow itself, and playback is moved near its end: what comes
            // next is its last seconds going down, the join, and its first seconds coming up.
            onPlayer {
                it.repeatMode = Player.REPEAT_MODE_ONE
                it.seekTo((seconds - 3) * 1_000L)
            }
            val deadline = System.currentTimeMillis() + 20_000
            var position = onPlayer { it.currentPosition }
            while (position >= (seconds - 4) * 1_000L && System.currentTimeMillis() < deadline) {
                Thread.sleep(250)
                position = onPlayer { it.currentPosition }
            }
            assertTrue("the track did not start again: position $position ms", position < (seconds - 4) * 1_000L)
            // Past the join it is still playing, without an error, and time passes in it.
            Thread.sleep(1_500)
            val (playing, error, later) = onPlayer { Triple(it.isPlaying, it.playerError?.errorCodeName, it.currentPosition) }
            assertTrue("playing $playing, error $error", playing && error == null)
            assertTrue("position went from $position to $later ms in 1.5 s", later - position in 900..3_500)
        } finally {
            onPlayer { it.repeatMode = Player.REPEAT_MODE_OFF }
            runBlocking { preferences.setTrackFadeSeconds(0) }
        }
    }
}
