package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistMatcherTest {
    private val tracks = listOf(
        track(1, fileName = "a.mp3"),
        track(2, fileName = "b.mp3"),
        track(3, fileName = "b.mp3", folder = "/storage/emulated/0/Other/"),
        track(4, fileName = "Só Danço.flac"),
    )

    private fun entries(vararg locations: String) = locations.map { M3uEntry(it, null, null) }

    @Test fun absolutePathsMatchIgnoringCase() {
        val match = PlaylistMatcher.match(entries("/storage/emulated/0/music/A.MP3", "/storage/emulated/0/Other/b.mp3"), null, tracks)
        assertEquals(listOf(1L, 3L), match.trackIds)
        assertEquals(emptyList<String>(), match.missing)
    }

    @Test fun relativePathsResolveAgainstBaseDirectory() {
        val match = PlaylistMatcher.match(entries("../Music/b.mp3", "a.mp3"), "/storage/emulated/0/Music", tracks)
        assertEquals(listOf(2L, 1L), match.trackIds)
    }

    @Test fun fileNameIsUsedOnlyWhenItIsUnambiguous() {
        val match = PlaylistMatcher.match(entries("D:\\Rips\\a.mp3", "Rips/b.mp3", "x/Só Danço.flac", "http://example.com/stream"), null, tracks)
        assertEquals(listOf(1L, 4L), match.trackIds)
        assertEquals(listOf("Rips/b.mp3", "http://example.com/stream"), match.missing)
    }

    @Test fun keepsPlaylistOrderAndRepeats() {
        val match = PlaylistMatcher.match(entries("a.mp3", "Só Danço.flac", "a.mp3"), null, tracks)
        assertEquals(listOf(1L, 4L, 1L), match.trackIds)
    }
}
