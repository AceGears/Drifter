package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun track(
    id: Long,
    title: String = "Title $id",
    artist: String = "Artist",
    durationMs: Long = 200_000,
    modified: Long = 100,
    size: Long = 1_000,
    fileName: String = "file$id.mp3",
    folder: String = "/storage/emulated/0/Music",
) = Track(
    id = id, uri = "content://media/external/audio/media/$id", title = title, artist = artist,
    album = "Album", albumArtist = "", genre = "", composer = "", albumId = 1, durationMs = durationMs,
    trackNumber = 0, discNumber = 0, year = 0, sizeBytes = size, mimeType = "audio/mpeg",
    folderPath = folder, fileName = fileName, dateAddedSec = 1,
    dateModifiedSec = modified, bitrate = 0, artworkUri = "",
)

class LibraryDifferTest {
    @Test fun newChangedUnchangedAndRemoved() {
        val existing = listOf(
            TrackStamp(1, 100, 1_000), // unchanged
            TrackStamp(2, 100, 1_000), // modified time changes
            TrackStamp(3, 100, 1_000), // size changes
            TrackStamp(4, 100, 1_000), // gone
        )
        val scanned = listOf(track(1), track(2, modified = 200), track(3, size = 2_000), track(5))
        val diff = LibraryDiffer.diff(existing, scanned)
        assertEquals(listOf(2L, 3L, 5L), diff.toUpsert.map { it.id })
        assertEquals(listOf(4L), diff.toDeleteIds)
        assertEquals(1, diff.unchanged)
    }

    @Test fun emptyScanDeletesEverything() {
        val diff = LibraryDiffer.diff(listOf(TrackStamp(1, 1, 1), TrackStamp(2, 1, 1)), emptyList())
        assertEquals(listOf(1L, 2L), diff.toDeleteIds.sorted())
        assertTrue(diff.toUpsert.isEmpty())
    }

    @Test fun duplicateIdsInScanKeepLast() {
        val diff = LibraryDiffer.diff(emptyList(), listOf(track(1, title = "a"), track(1, title = "b")))
        assertEquals(listOf("b"), diff.toUpsert.map { it.title })
    }
}

class FolderFilterTest {
    private val roots = listOf("/storage/emulated/0/Music/Ringtones/", "  ", "/storage/emulated/0/Notifications")

    @Test fun exactAndChildFoldersAreExcluded() {
        assertTrue(FolderFilter.isExcluded("/storage/emulated/0/Music/Ringtones", roots))
        assertTrue(FolderFilter.isExcluded("/storage/emulated/0/Music/Ringtones/Old", roots))
        assertTrue(FolderFilter.isExcluded("/storage/emulated/0/music/ringtones/", roots))
    }

    @Test fun siblingWithSamePrefixIsNotExcluded() {
        assertFalse(FolderFilter.isExcluded("/storage/emulated/0/Music/RingtonesX", roots))
        assertFalse(FolderFilter.isExcluded("/storage/emulated/0/Music", roots))
    }

    @Test fun noRootsExcludesNothing() {
        assertFalse(FolderFilter.isExcluded("/storage/emulated/0/Music", emptyList()))
        assertFalse(FolderFilter.isExcluded("", listOf("")))
    }
}

class SortKeysTest {
    @Test fun leadingArticlesAndPunctuationAreIgnored() {
        assertEquals("beatles", SortKeys.sortKey("The Beatles"))
        assertEquals("day in the life", SortKeys.sortKey("A Day in the Life"))
        assertEquals("apple", SortKeys.sortKey("  An Apple"))
        assertEquals("theory", SortKeys.sortKey("Theory"))
        assertTrue(SortKeys.sortKey("\"Heroes\"").startsWith("heroes"))
    }

    @Test fun articleAloneIsKept() {
        assertEquals("a", SortKeys.sortKey("A"))
        assertEquals("the", SortKeys.sortKey("The"))
        assertEquals("", SortKeys.sortKey(""))
        assertEquals("", SortKeys.sortKey("   "))
    }

    @Test fun naturalOrderComparesNumbersByValue() {
        val sorted = listOf("Track 10", "Track 2", "track 1", "Track 2b").sortedWith(SortKeys.NATURAL)
        assertEquals(listOf("track 1", "Track 2", "Track 2b", "Track 10"), sorted)
    }

    @Test fun naturalOrderHandlesHugeNumbersAndLeadingZeros() {
        val big = "9".repeat(40)
        assertTrue(SortKeys.NATURAL.compare("a$big", "a1") > 0)
        assertTrue(SortKeys.NATURAL.compare("a002", "a10") < 0)
        assertEquals(0, SortKeys.NATURAL.compare("Abc", "abc"))
    }
}

class DuplicateFinderTest {
    @Test fun groupsSameSongWithinTolerance() {
        val tracks = listOf(
            track(1, title = "Blue  Sky", artist = "ELO", durationMs = 200_000),
            track(2, title = "blue sky ", artist = "elo", durationMs = 201_500),
            track(3, title = "Blue Sky", artist = "ELO", durationMs = 260_000),
            track(4, title = "Blue Sky", artist = "Someone Else", durationMs = 200_000),
        )
        val groups = DuplicateFinder.find(tracks)
        assertEquals(1, groups.size)
        assertEquals(listOf(1L, 2L), groups[0].map { it.id })
    }

    @Test fun blankTitleFallsBackToFileName() {
        val tracks = listOf(
            track(1, title = "", fileName = "rec.m4a"),
            track(2, title = "", fileName = "REC.m4a"),
            track(3, title = "", fileName = "other.m4a"),
        )
        assertEquals(listOf(listOf(1L, 2L)), DuplicateFinder.find(tracks).map { g -> g.map { it.id } })
    }

    @Test fun noDuplicates() {
        assertTrue(DuplicateFinder.find(listOf(track(1), track(2))).isEmpty())
        assertTrue(DuplicateFinder.find(emptyList()).isEmpty())
    }
}

class TimeFormatTest {
    @Test fun formatsMinutesAndHours() {
        assertEquals("0:00", TimeFormat.duration(0))
        assertEquals("0:59", TimeFormat.duration(59_999))
        assertEquals("1:01", TimeFormat.duration(61_000))
        assertEquals("1:00:00", TimeFormat.duration(3_600_000))
        assertEquals("1:02:05", TimeFormat.duration(3_725_000))
        assertEquals("0:00", TimeFormat.duration(-5))
    }
}
