package com.acegears.drifter.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp4DetailsTest {
    private fun ByteArray.at(index: Int) = this[index].toInt() and 0xFF
    private fun ByteArray.big(index: Int): Long = (0 until 4).fold(0L) { sum, i -> (sum shl 8) or at(index + i).toLong() }
    private fun ByteArray.big8(index: Int): Long = (0 until 8).fold(0L) { sum, i -> (sum shl 8) or at(index + i).toLong() }
    private fun ByteArray.text(from: Int, length: Int) = String(this, from, length, Charsets.ISO_8859_1)

    private fun number(value: Long, bytes: Int = 4) = ByteArray(bytes) { (value shr (8 * (bytes - 1 - it))).toByte() }
    private fun box(kind: String, payload: ByteArray = ByteArray(0)) =
        number(payload.size + 8L) + kind.toByteArray(Charsets.ISO_8859_1) + payload

    /** A table of places in the file, four bytes each, as a track's index keeps them. */
    private fun places(vararg at: Long) = box("stco", number(0) + number(at.size.toLong()) + at.fold(ByteArray(0)) { all, one -> all + number(one) })

    /** The same with eight bytes a place, as a large file has them. */
    private fun farPlaces(vararg at: Long) = box("co64", number(0) + number(at.size.toLong()) + at.fold(ByteArray(0)) { all, one -> all + number(one, 8) })

    private fun track(table: ByteArray) = box("trak", box("tkhd", ByteArray(12)) + box("mdia", box("mdhd", ByteArray(8)) + box("minf", box("smhd", ByteArray(4)) + box("stbl", box("stsz", ByteArray(12)) + table))))

    private val description = box("mvhd", ByteArray(20) { it.toByte() })

    /** The boxes straight inside [within], by kind, in order. */
    private fun inside(within: ByteArray, from: Int = 8): List<Pair<String, ByteArray>> =
        Mp4Details.boxes(within, from, within.size)!!.map { it.kind to within.copyOfRange(it.at.toInt(), (it.at + it.size).toInt()) }

    // ---- boxes

    @Test fun aHeadingSaysABoxsKindAndLength() {
        val plain = Mp4Details.heading(number(24) + "ftyp".toByteArray() + ByteArray(8), left = 100)
        assertEquals(Mp4Box("ftyp", 0, 24, 8), plain)
        // A length of one: the real length follows in eight bytes.
        val large = Mp4Details.heading(number(1) + "mdat".toByteArray() + number(5_000_000_000L, 8), left = 6_000_000_000L)
        assertEquals(Mp4Box("mdat", 0, 5_000_000_000L, 16), large)
        // A length of nothing: the box runs to the end.
        val last = Mp4Details.heading(number(0) + "mdat".toByteArray() + ByteArray(8), left = 777)
        assertEquals(Mp4Box("mdat", 0, 777, 8), last)
    }

    @Test fun aHeadingThatCannotBeIsNone() {
        // Shorter than its own heading, longer than what is left, or too few bytes to say.
        assertNull(Mp4Details.heading(number(7) + "free".toByteArray() + ByteArray(8), left = 100))
        assertNull(Mp4Details.heading(number(101) + "free".toByteArray() + ByteArray(8), left = 100))
        assertNull(Mp4Details.heading(number(1) + "mdat".toByteArray() + number(15, 8), left = 100))
        assertNull(Mp4Details.heading(ByteArray(7), left = 100))
        assertNull(Mp4Details.heading(number(1) + "mdat".toByteArray(), left = 100))
    }

    @Test fun theBoxesOfAStretchAreListedInOrder() {
        val bytes = box("ftyp", ByteArray(4)) + box("free") + box("moov", description)
        val found = Mp4Details.boxes(bytes, 0, bytes.size)!!
        assertEquals(listOf("ftyp", "free", "moov"), found.map { it.kind })
        assertEquals(listOf(0L, 12L, 20L), found.map { it.at })
        assertEquals(listOf(12L, 8L, 36L), found.map { it.size })
        // A stretch that does not end where a box ends is not a list of boxes.
        assertNull(Mp4Details.boxes(bytes, 0, bytes.size - 1))
        assertNull(Mp4Details.boxes(bytes + ByteArray(3), 0, bytes.size + 3))
        assertEquals(emptyList<Mp4Box>(), Mp4Details.boxes(bytes, 5, 5))
    }

    @Test fun aFilesOutermostBoxesSayWhereItsIndexIsAndWhetherSoundLiesBehindIt() {
        fun file(vararg kinds: String): List<Mp4Box> = kinds.mapIndexed { i, kind -> Mp4Box(kind, i * 100L, 100, 8) }
        // As the phone's writer leaves it: the index last.
        assertEquals(Mp4Plan(Mp4Box("moov", 300, 100, 8), soundFollows = false), Mp4Details.plan(file("ftyp", "free", "mdat", "moov")))
        // As a file made for the web has it: the index first.
        assertEquals(Mp4Plan(Mp4Box("moov", 100, 100, 8), soundFollows = true), Mp4Details.plan(file("ftyp", "moov", "free", "mdat")))
        assertEquals(true, Mp4Details.plan(file("ftyp", "mdat", "moov", "mdat"))!!.soundFollows)
        // No index, two of them, or a file whose index comes in pieces: not a file to put details into.
        assertNull(Mp4Details.plan(file("ftyp", "mdat")))
        assertNull(Mp4Details.plan(file("ftyp", "moov", "mdat", "moov")))
        assertNull(Mp4Details.plan(file("ftyp", "moov", "moof", "mdat")))
        assertNull(Mp4Details.plan(emptyList()))
    }

    // ---- the details themselves

    @Test fun detailsAreKeptAsITunesKeepsThem() {
        val details = Mp4Details.details(SoundTags("Morning song", "Ana Café", "夜の歌"))
        val (kind, whole) = inside(details, 0).single()
        assertEquals("udta", kind)
        val (metaKind, meta) = inside(whole).single()
        assertEquals("meta", metaKind)
        // A version and flags of nothing, then who looks after the list, then the list.
        assertEquals(0L, meta.big(8))
        val parts = inside(meta, 12)
        assertEquals(listOf("hdlr", "ilst"), parts.map { it.first })
        val handler = parts[0].second
        assertEquals(33, handler.size)
        assertEquals("mdirappl", handler.text(16, 8))
        assertTrue((8 until 16).all { handler.at(it) == 0 } && (24 until 33).all { handler.at(it) == 0 })
        val items = inside(parts[1].second)
        assertEquals(listOf("\u00A9nam", "\u00A9ART", "\u00A9alb"), items.map { it.first })
        val words = items.map { (_, item) ->
            val (dataKind, data) = inside(item).single()
            assertEquals("data", dataKind)
            // The kind of value: one, text in UTF-8. Then a language: none.
            assertEquals(1L, data.big(8))
            assertEquals(0L, data.big(12))
            String(data, 16, data.size - 16, Charsets.UTF_8)
        }
        assertEquals(listOf("Morning song", "Ana Café", "夜の歌"), words)
    }

    @Test fun onlyWhatIsGivenIsWrittenAndNothingIsNoBytes() {
        val artistOnly = Mp4Details.details(SoundTags(artist = "Ana"))
        val list = inside(inside(inside(artistOnly, 0).single().second).single().second, 12)[1].second
        assertEquals(listOf("\u00A9ART"), inside(list).map { it.first })
        assertEquals(0, Mp4Details.details(SoundTags()).size)
        assertEquals(0, Mp4Details.details(SoundTags(" \n ", "", "\t")).size)
        // The words are tidied as everywhere: no line breaks, not too long.
        val long = Mp4Details.details(SoundTags(title = "x".repeat(500)))
        val tidy = Mp4Details.details(SoundTags(title = "x".repeat(SoundTagWriter.MAX_LENGTH)))
        assertArrayEquals(tidy, long)
    }

    // ---- an index with details in it

    @Test fun anIndexBehindItsSoundGetsItsDetailsAtItsEndAndIsOtherwiseAsItWas() {
        val tags = SoundTags("Title", "Artist", "Album")
        val track = track(places(100, 2_000, 30_000))
        val index = box("moov", description + track)
        val made = Mp4Details.index(index, tags, soundFollows = false)!!
        assertEquals("moov", made.text(4, 4))
        assertEquals(made.size.toLong(), made.big(0))
        val parts = inside(made)
        assertEquals(listOf("mvhd", "trak", "udta"), parts.map { it.first })
        assertArrayEquals(description, parts[0].second)
        assertArrayEquals(track, parts[1].second)
        assertArrayEquals(Mp4Details.details(tags), parts[2].second)
    }

    @Test fun anIndexAheadOfItsSoundMovesThePlacesItNamesByWhatItGrew() {
        val tags = SoundTags("Title", "Artist", "Album")
        val grew = Mp4Details.details(tags).size.toLong()
        val index = box("moov", description + track(places(100, 2_000, 30_000)) + track(farPlaces(5_000_000_000L, 7)))
        val made = Mp4Details.index(index, tags, soundFollows = true)!!
        assertEquals(index.size + grew, made.size.toLong())
        val parts = inside(made)
        assertEquals(listOf("mvhd", "trak", "trak", "udta"), parts.map { it.first })
        assertArrayEquals(track(places(100 + grew, 2_000 + grew, 30_000 + grew)), parts[1].second)
        assertArrayEquals(track(farPlaces(5_000_000_000L + grew, 7 + grew)), parts[2].second)
        // Nothing but the places changed: the same index behind its sound is the old one plus the details.
        assertArrayEquals(index.copyOfRange(8, index.size), Mp4Details.index(index, tags, soundFollows = false)!!.copyOfRange(8, index.size))
    }

    @Test fun detailsThatWereThereAreReplaced() {
        val old = box("udta", box("meta", ByteArray(4) + box("ilst", ByteArray(40))))
        val tags = SoundTags(title = "New")
        val index = box("moov", description + old + track(places(1_000)))
        val made = Mp4Details.index(index, tags, soundFollows = true)!!
        val parts = inside(made)
        assertEquals(listOf("mvhd", "trak", "udta"), parts.map { it.first })
        assertArrayEquals(Mp4Details.details(tags), parts[2].second)
        // The places move by what the index grew or shrank as a whole.
        val moved = 1_000L + made.size - index.size
        assertArrayEquals(track(places(moved)), parts[1].second)
    }

    @Test fun withNothingToSayTheIndexIsLeftAsItIs() {
        val index = box("moov", description + track(places(1_000)))
        assertSame(index, Mp4Details.index(index, SoundTags(), soundFollows = true))
    }

    // ---- where the sound begins and ends

    /** A heading with its times in four bytes (version 0) or eight (version 1): made, changed, then [fields]. */
    private fun timed(kind: String, version: Int, fields: (wide: Boolean) -> ByteArray): ByteArray {
        val wide = version == 1
        return box(kind, byteArrayOf(version.toByte(), 0, 0, 0) + ByteArray(if (wide) 16 else 8) + fields(wide))
    }

    private fun film(version: Int, timescale: Long, length: Long) =
        timed("mvhd", version) { wide -> number(timescale) + number(length, if (wide) 8 else 4) + ByteArray(80) }

    private fun trackHeading(version: Int, length: Long) =
        timed("tkhd", version) { wide -> number(1) + number(0) + number(length, if (wide) 8 else 4) + ByteArray(60) }

    private fun media(version: Int, timescale: Long, length: Long) =
        timed("mdhd", version) { wide -> number(timescale) + number(length, if (wide) 8 else 4) + ByteArray(4) }

    private fun soundTrack(version: Int, table: ByteArray, edits: ByteArray = ByteArray(0)) = box(
        "trak",
        trackHeading(version, 700) + edits + box("mdia", media(version, 44_100, 30_720) + box("minf", box("stbl", table))),
    )

    @Test fun aSoundTracksEditsSayWhereTheSoundBeginsAndHowLongItIs() {
        for (version in 0..1) {
            val other = box("meta", ByteArray(20) { 7 })
            val index = box("moov", film(version, 1_000, 700) + other + soundTrack(version, places(100, 2_000)))
            val made = Mp4Details.trimmed(index, skipFrames = 2_048, soundFrames = 22_050, sampleRate = 44_100, soundFollows = false)!!
            val parts = inside(made)
            assertEquals(listOf("mvhd", "meta", "trak"), parts.map { it.first })
            // The whole is as long as the sound: half a second in the index's thousandths.
            assertArrayEquals(film(version, 1_000, 500), parts[0].second)
            assertArrayEquals(other, parts[1].second)
            val track = inside(parts[2].second)
            assertEquals(listOf("tkhd", "edts", "mdia"), track.map { it.first })
            assertArrayEquals(trackHeading(version, 500), track[0].second)
            // The sound itself is not touched: its own length still counts everything the encoder made.
            assertArrayEquals(box("mdia", media(version, 44_100, 30_720) + box("minf", box("stbl", places(100, 2_000)))), track[2].second)
            val (kind, list) = inside(track[1].second).single()
            assertEquals("elst", kind)
            // One stretch: so long (in the index's units), from there (in the sound's), at its own speed.
            assertArrayEquals(number(0) + number(1) + number(500) + number(2_048) + number(1, 2) + number(0, 2), list.copyOfRange(8, list.size))
        }
    }

    @Test fun editsThatWereThereAreReplacedAndAnIndexAheadOfItsSoundMovesItsPlaces() {
        val old = box("edts", box("elst", ByteArray(40)))
        val index = box("moov", film(0, 1_000, 700) + soundTrack(0, places(1_000), old))
        val made = Mp4Details.trimmed(index, 2_048, 22_050, 44_100, soundFollows = true)!!
        val track = inside(inside(made)[1].second)
        assertEquals(listOf("tkhd", "edts", "mdia"), track.map { it.first })
        assertEquals(36, track[1].second.size)
        val moved = 1_000L + made.size - index.size
        assertArrayEquals(box("mdia", media(0, 44_100, 30_720) + box("minf", box("stbl", places(moved)))), track[2].second)
        // Behind its sound nothing is moved.
        val behind = Mp4Details.trimmed(index, 2_048, 22_050, 44_100, soundFollows = false)!!
        assertArrayEquals(box("mdia", media(0, 44_100, 30_720) + box("minf", box("stbl", places(1_000)))), inside(inside(behind)[1].second)[2].second)
    }

    @Test fun aLengthIsSaidToTheNearestOfTheIndexsUnitsAndAStartOnlyExactly() {
        // 22 051 frames are 500.02 thousandths: 500. At the sound's own count of frames a start is always exact.
        val index = box("moov", film(0, 1_000, 700) + soundTrack(0, places(1)))
        val list = inside(inside(inside(Mp4Details.trimmed(index, 2_048, 22_051, 44_100, false)!!)[1].second)[1].second).single().second
        assertArrayEquals(number(500) + number(2_048), list.copyOfRange(16, 24))
        // A sound counted in other units than its frames: a start that is no whole number of them is refused.
        val coarse = box("moov", film(0, 1_000, 700) + box("trak", trackHeading(0, 700) + box("mdia", media(0, 1_000, 700) + box("minf", box("stbl", places(1))))))
        assertNull(Mp4Details.trimmed(coarse, 2_048, 22_050, 44_100, false))
        // 441 frames are exactly ten of its thousandths.
        assertNotNull(Mp4Details.trimmed(coarse, 441, 22_050, 44_100, false))
    }

    @Test fun anIndexThatIsNotOneSoundsIsNotTrimmed() {
        val track = soundTrack(0, places(1))
        assertNotNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + track), 2_048, 22_050, 44_100, false))
        // No track, two tracks, no description of the whole, a track without its headings, and nonsense.
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700)), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + track + track), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", track), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + box("trak", box("mdia", media(0, 44_100, 1)))), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + box("trak", trackHeading(0, 700))), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 0, 700) + track), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(2, 1_000, 700) + track), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("free", film(0, 1_000, 700) + track), 2_048, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(ByteArray(5), 2_048, 22_050, 44_100, false))
        // Nothing to skip and nothing to say, or figures that cannot be.
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + track), -1, 22_050, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + track), 2_048, 0, 44_100, false))
        assertNull(Mp4Details.trimmed(box("moov", film(0, 1_000, 700) + track), 2_048, 22_050, 0, false))
    }

    @Test fun anIndexThatCannotBeReadIsRefused() {
        val tags = SoundTags(title = "T")
        val good = box("moov", description + track(places(1_000)))
        assertNotNull(Mp4Details.index(good, tags, soundFollows = true))
        // Not an index, cut short, or saying another length than it has.
        assertNull(Mp4Details.index(box("free", description), tags, soundFollows = false))
        assertNull(Mp4Details.index(good.copyOf(good.size - 3), tags, soundFollows = false))
        assertNull(Mp4Details.index(good + ByteArray(4), tags, soundFollows = false))
        assertNull(Mp4Details.index(ByteArray(4), tags, soundFollows = false))
        // A table that says more places than it holds.
        val short = box("moov", description + track(box("stco", number(0) + number(3) + number(100))))
        assertNull(Mp4Details.index(short, tags, soundFollows = true))
        // Behind its sound nothing is moved, so that table is not looked at.
        assertNotNull(Mp4Details.index(short, tags, soundFollows = false))
        // A place that no longer fits its four bytes once moved.
        val far = box("moov", description + track(places(0xFFFF_FFF0L)))
        assertNull(Mp4Details.index(far, tags, soundFollows = true))
    }
}
