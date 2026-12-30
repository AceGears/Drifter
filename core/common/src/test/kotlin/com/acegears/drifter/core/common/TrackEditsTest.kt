package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEditsTest {

    private val file = Track(
        id = 7, uri = "content://media/external/audio/media/7", title = "track 03", artist = "Unknwon", album = "Live",
        albumArtist = "", genre = "", composer = "", albumId = 4, durationMs = 180_000, trackNumber = 3, discNumber = 1,
        year = 0, sizeBytes = 1, mimeType = "audio/flac", folderPath = "/music", fileName = "03.flac",
        dateAddedSec = 1, dateModifiedSec = 2, bitrate = 0, artworkUri = "",
    )

    private fun form(
        title: String = "track 03", artist: String = "Unknwon", albumArtist: String = "", genre: String = "",
        year: String = "", trackNumber: String = "3",
    ) = TrackForm(title, artist, albumArtist, genre, year, trackNumber)

    @Test
    fun noEditLeavesTheTrackAsItIs() {
        assertSame(file, TrackEdits.apply(file, null))
        assertSame(file, TrackEdits.apply(file, TrackEdit()))
        assertTrue(TrackEdit().isEmpty)
        assertFalse(TrackEdit(year = 1999).isEmpty)
    }

    @Test
    fun anEditIsLaidOverOnlyTheFieldsItHas() {
        val shown = TrackEdits.apply(file, TrackEdit(title = "Morning", artist = "Unknown", year = 1999))
        assertEquals("Morning", shown.title)
        assertEquals("Unknown", shown.artist)
        assertEquals(1999, shown.year)
        // What was not edited, and everything that is the file's own, stays.
        assertEquals(3, shown.trackNumber)
        assertEquals("Live", shown.album)
        assertEquals(4L, shown.albumId)
        assertEquals(file.uri, shown.uri)
        assertEquals(file.fileName, shown.fileName)
        assertEquals(file.dateModifiedSec, shown.dateModifiedSec)
    }

    @Test
    fun theFormShowsWhatIsShownAndLeavesUnknownNumbersEmpty() {
        assertEquals(form(), TrackEdits.form(file))
        val edited = TrackEdits.apply(file, TrackEdit(title = "Morning", genre = "Jazz", year = 2001, trackNumber = 12))
        assertEquals(form(title = "Morning", genre = "Jazz", year = "2001", trackNumber = "12"), TrackEdits.form(edited))
    }

    @Test
    fun onlyWhatDiffersFromTheFileIsAnEdit() {
        assertTrue(TrackEdits.fromForm(file, form()).isEmpty)
        assertEquals(
            TrackEdit(title = "Morning", artist = "Unknown", albumArtist = "Various", genre = "Jazz", year = 1999, trackNumber = 4),
            TrackEdits.fromForm(file, form("Morning", "Unknown", "Various", "Jazz", "1999", "4")),
        )
        // Typed spaces are tidied before comparing, so they are not an edit by themselves.
        assertTrue(TrackEdits.fromForm(file, form(title = "  track   03 ")).isEmpty)
        assertEquals("A B", TrackEdits.fromForm(file, form(title = " A   B ")).title)
    }

    @Test
    fun anEmptyFieldMeansAsInTheFile() {
        val edit = TrackEdits.fromForm(file, form(title = "", artist = "  ", trackNumber = ""))
        assertTrue(edit.isEmpty)
        // So a field edited before is put back by emptying it.
        val shown = TrackEdits.apply(file, TrackEdits.fromForm(file, form(title = "Morning", artist = "")))
        assertEquals("Morning", shown.title)
        assertEquals("Unknwon", shown.artist)
    }

    @Test
    fun retypingWhatTheFileSaysTakesTheEditAway() {
        val first = TrackEdits.fromForm(file, form(title = "Morning", year = "1999"))
        val shown = TrackEdits.apply(file, first)
        val second = TrackEdits.fromForm(file, TrackEdits.form(shown).copy(title = "track 03"))
        assertEquals(TrackEdit(year = 1999), second)
    }

    @Test
    fun aNumberThatIsNotOneIsSaidInWordsAndNeverSaved() {
        assertNull(TrackEdits.problem(form()))
        assertNull(TrackEdits.problem(form(year = "1999", trackNumber = "12")))
        assertNull(TrackEdits.problem(form(year = " 1999 ")))
        assertEquals("The year must be a number from 1 to 9999.", TrackEdits.problem(form(year = "19x9")))
        assertEquals("The year must be a number from 1 to 9999.", TrackEdits.problem(form(year = "0")))
        assertEquals("The year must be a number from 1 to 9999.", TrackEdits.problem(form(year = "12345")))
        assertEquals("The track number must be from 1 to 999.", TrackEdits.problem(form(trackNumber = "-2")))
        assertEquals("The track number must be from 1 to 999.", TrackEdits.problem(form(trackNumber = "1000")))
        // A form with a problem gives no edit for that field.
        assertNull(TrackEdits.fromForm(file, form(year = "19x9")).year)
    }

    @Test
    fun longTextIsCutToWhatIsKept() {
        val edit = TrackEdits.fromForm(file, form(title = "x".repeat(500)))
        assertEquals(TrackEdits.MAX_TEXT, edit.title!!.length)
    }

    @Test
    fun anAlbumsNewNameIsLaidOverItsTracksAndLeavesTheAlbumItself() {
        val renamed = TrackEdits.apply(file, null, albumTitle = "Live at Home")
        assertEquals("Live at Home", renamed.album)
        // Still the same album to Android: its tracks stay together and its artwork stays.
        assertEquals(4L, renamed.albumId)
        assertEquals(file.title, renamed.title)
        assertSame(file, TrackEdits.apply(file, null, albumTitle = null))
        // Together with an edit of the track itself.
        val both = TrackEdits.apply(file, TrackEdit(title = "Morning"), albumTitle = "Live at Home")
        assertEquals("Morning", both.title)
        assertEquals("Live at Home", both.album)
    }

    @Test
    fun anAlbumNameIsAnEditOnlyWhenItDiffersFromTheFiles() {
        assertNull(TrackEdits.albumTitle("Live", " Live "))
        assertNull(TrackEdits.albumTitle("Live", "   "))
        assertEquals("Live at Home", TrackEdits.albumTitle("Live", " Live  at   Home "))
        assertEquals("Demos", TrackEdits.albumTitle("", "Demos"))
        assertEquals(TrackEdits.MAX_TEXT, TrackEdits.albumTitle("Live", "y".repeat(900))!!.length)
    }

    @Test
    fun whatWasEditedIsSaidInWords() {
        assertEquals("", TrackEdits.inWords(null))
        assertEquals("", TrackEdits.inWords(TrackEdit()))
        assertEquals("Edited in Drifter: title.", TrackEdits.inWords(TrackEdit(title = "Morning")))
        assertEquals("Edited in Drifter: title, artist and year.", TrackEdits.inWords(TrackEdit(title = "a", artist = "b", year = 3)))
        assertEquals(
            "Edited in Drifter: title, artist, album artist, genre, year and track number.",
            TrackEdits.inWords(TrackEdit("a", "b", "c", "d", 1, 2)),
        )
    }
}
