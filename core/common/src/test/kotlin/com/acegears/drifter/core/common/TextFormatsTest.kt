package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uTest {
    @Test fun parsesExtendedPlaylistWithBomAndCrlf() {
        val text = "\uFEFF#EXTM3U\r\n#EXTINF:123,Artist - Title\r\nMusic/a.mp3\r\n\r\n# comment\r\n../b.flac\r\n"
        assertEquals(
            listOf(M3uEntry("Music/a.mp3", 123, "Artist - Title"), M3uEntry("../b.flac", null, null)),
            M3u.parse(text),
        )
    }

    @Test fun toleratesOddExtinfLines() {
        val text = "#EXTINF:-1,Live\nx.mp3\n#EXTINF:210 tvg-id=\"x\",Named\ny.mp3\n#EXTINF:abc\nz.mp3\n#EXTINF:5,Dangling"
        assertEquals(
            listOf(M3uEntry("x.mp3", null, "Live"), M3uEntry("y.mp3", 210, "Named"), M3uEntry("z.mp3", null, null)),
            M3u.parse(text),
        )
    }

    @Test fun writeThenParseRoundTrips() {
        val entries = listOf(M3uEntry("/a/b.mp3", 61, "One"), M3uEntry("c.ogg", null, null))
        val text = M3u.write(entries)
        assertTrue(text.startsWith("#EXTM3U\n"))
        assertEquals(entries, M3u.parse(text))
    }

    @Test fun emptyAndGarbageInputGiveNoEntries() {
        assertTrue(M3u.parse("").isEmpty())
        assertTrue(M3u.parse("#EXTM3U\n#only comments\n\n").isEmpty())
    }

    @Test fun resolvesRelativeAbsoluteAndForeignPaths() {
        val base = "/storage/emulated/0/Playlists"
        assertEquals("/storage/emulated/0/Music/a.mp3", M3u.resolve(base, "../Music/a.mp3"))
        assertEquals("/storage/emulated/0/Playlists/sub/x.mp3", M3u.resolve("$base/", "sub\\x.mp3"))
        assertEquals("/abs/x.mp3", M3u.resolve(base, "/abs/x.mp3"))
        assertEquals("C:/Music/a.mp3", M3u.resolve(base, "C:\\Music\\a.mp3"))
        assertEquals("content://media/1", M3u.resolve(base, "content://media/1"))
        assertEquals("/storage/a b.mp3", M3u.resolve(base, "file:///storage/a%20b.mp3"))
        assertEquals("/x.mp3", M3u.resolve("/", "../../x.mp3"))
    }
}

class LrcTest {
    private val sample = "[ti:Song]\n[offset:+500]\n[00:01.00]one\n[00:05.50][00:10.00]chorus\n[00:03]mid\n"

    @Test fun parsesTagsOffsetAndRepeatedStamps() {
        val lyrics = LrcParser.parse(sample)
        assertTrue(lyrics.synced)
        assertEquals("Song", lyrics.tags["ti"])
        assertEquals(500L, lyrics.offsetMs)
        assertEquals(
            listOf(LrcLine(1_000, "one"), LrcLine(3_000, "mid"), LrcLine(5_500, "chorus"), LrcLine(10_000, "chorus")),
            lyrics.lines,
        )
    }

    @Test fun activeIndexAppliesFileAndUserOffsets() {
        val lyrics = LrcParser.parse(sample)
        assertEquals(-1, lyrics.activeIndex(0))
        assertEquals(0, lyrics.activeIndex(500))
        assertEquals(1, lyrics.activeIndex(2_600))
        assertEquals(3, lyrics.activeIndex(99_999))
        assertEquals(-1, lyrics.activeIndex(500, userOffsetMs = -100))
        assertEquals(0, lyrics.activeIndex(0, userOffsetMs = 600))
    }

    @Test fun fractionWidthsAndColonSeparator() {
        val lyrics = LrcParser.parse("[00:01.250]a\n[00:02.5]b\n[01:02:03]c\n[00:04.00]")
        assertEquals(listOf(1_250L, 2_500L, 4_000L, 62_030L), lyrics.lines.map { it.timeMs })
        assertEquals("", lyrics.lines[2].text)
    }

    @Test fun plainTextIsUnsyncedAndKeepsStanzaBreaks() {
        val lyrics = LrcParser.parse("line one\r\n\r\nline two\n\n")
        assertFalse(lyrics.synced)
        assertEquals(listOf("line one", "", "line two"), lyrics.lines.map { it.text })
        assertEquals(-1, lyrics.activeIndex(10_000))
    }

    @Test fun junkNeverThrows() {
        val lyrics = LrcParser.parse("\uFEFF[00:01.00]a <00:01.20>b\nno stamp\n[xx:yy]bad\n[99999:00.00]far\n[00:99999999999999999999.00]overflow")
        assertTrue(lyrics.synced)
        assertEquals(listOf("a b", "far"), lyrics.lines.map { it.text })
        assertEquals(99_999L * 60_000L, lyrics.lines[1].timeMs)
        assertTrue(LrcParser.parse("").lines.isEmpty())
    }
}

class QueueSnapshotTest {
    @Test fun encodeAndDecodeRoundTrip() {
        val snapshot = QueueSnapshot(listOf(5, 9, 2), 1, 1_234)
        assertEquals("v1;1;1234;5,9,2", snapshot.encode())
        assertEquals(snapshot, QueueSnapshot.decode(snapshot.encode()))
    }

    @Test fun decodeIsLenient() {
        assertNull(QueueSnapshot.decode(""))
        assertNull(QueueSnapshot.decode("garbage"))
        assertNull(QueueSnapshot.decode("v1;0;0;"))
        assertNull(QueueSnapshot.decode("v2;0;0;1"))
        assertEquals(QueueSnapshot(listOf(1, 2), 1, 10), QueueSnapshot.decode("v1;7;10;1,2"))
        assertEquals(QueueSnapshot(listOf(1, 3), 0, 0), QueueSnapshot.decode("v1;-4;-9;1,x,3"))
    }

    @Test fun retainingKeepsPlaceWhenCurrentSurvives() {
        val snapshot = QueueSnapshot(listOf(1, 2, 3, 4), 2, 500)
        assertEquals(QueueSnapshot(listOf(1, 3, 4), 1, 500), snapshot.retaining(setOf(1, 3, 4)))
    }

    @Test fun retainingMovesToNextWhenCurrentIsGone() {
        assertEquals(QueueSnapshot(listOf(1, 2, 4), 2, 0), QueueSnapshot(listOf(1, 2, 3, 4), 2, 500).retaining(setOf(1, 2, 4)))
        assertEquals(QueueSnapshot(listOf(1, 2), 1, 0), QueueSnapshot(listOf(1, 2, 3), 2, 500).retaining(setOf(1, 2)))
        assertNull(QueueSnapshot(listOf(1, 2), 0, 5).retaining(emptySet()))
    }
}
