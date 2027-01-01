package com.acegears.drifter.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundTagsTest {
    private fun ByteArray.text(from: Int, length: Int) = String(this, from, length, Charsets.ISO_8859_1)
    private fun ByteArray.at(index: Int) = this[index].toInt() and 0xFF
    private fun ByteArray.big(index: Int, bytes: Int): Int = (0 until bytes).fold(0) { sum, i -> (sum shl 8) or at(index + i) }
    private fun ByteArray.little(index: Int): Int = (0 until 4).fold(0) { sum, i -> sum or (at(index + i) shl (8 * i)) }

    // ---- the words themselves

    @Test fun wordsAreTidiedAndKeptToALength() {
        assertEquals("One song", SoundTagWriter.tidy("  One \t\n song  "))
        assertEquals("", SoundTagWriter.tidy(" \u0000\u0007 "))
        assertEquals(SoundTagWriter.MAX_LENGTH, SoundTagWriter.tidy("x".repeat(500)).length)
        assertEquals(120, SoundTagWriter.MAX_LENGTH)
        val tidy = SoundTagWriter.tidy(SoundTags(" A ", "\nB", "C\u0001"))
        assertEquals(SoundTags("A", "B", "C"), tidy)
        assertTrue(SoundTags().isEmpty)
        assertFalse(SoundTags(album = "x").isEmpty)
    }

    // ---- MP3: an ID3 tag in front of the sound

    /** The frames of a tag of [version] as name to bytes, after checking its heading. */
    private fun frames(tag: ByteArray, version: Int): Map<String, ByteArray> {
        assertEquals("ID3", tag.text(0, 3))
        assertEquals(version, tag.at(3))
        assertEquals(0, tag.at(4))
        assertEquals(0, tag.at(5))
        // The length after the heading, seven bits to a byte so that no byte looks like the start of sound.
        for (i in 6..9) assertTrue(tag.at(i) < 0x80)
        val length = (tag.at(6) shl 21) or (tag.at(7) shl 14) or (tag.at(8) shl 7) or tag.at(9)
        assertEquals(tag.size - 10, length)
        val found = LinkedHashMap<String, ByteArray>()
        var at = 10
        while (at < tag.size) {
            val name = tag.text(at, 4)
            // Version 2.3 says a frame's length plainly; 2.4 seven bits to a byte, like the tag's own.
            val size = if (version == 3) {
                tag.big(at + 4, 4)
            } else {
                for (i in 4..7) assertTrue(tag.at(at + i) < 0x80)
                (tag.at(at + 4) shl 21) or (tag.at(at + 5) shl 14) or (tag.at(at + 6) shl 7) or tag.at(at + 7)
            }
            assertEquals(0, tag.big(at + 8, 2))
            found[name] = tag.copyOfRange(at + 10, at + 10 + size)
            at += 10 + size
        }
        assertEquals(tag.size, at)
        return found
    }

    @Test fun anMp3sDetailsInPlainLettersAreATagOfTheKindEveryPlayerReads() {
        // Version 2.3, a byte a letter: the oldest form still in use, and nothing in it for a player to guess at.
        val frames = frames(SoundTagWriter.id3(SoundTags("Morning", "Ana Cafe", "First")), version = 3)
        assertEquals(listOf("TIT2", "TPE1", "TALB"), frames.keys.toList())
        // A byte that says "one byte a letter", then the letters.
        assertEquals(0, frames.getValue("TIT2")[0].toInt())
        assertEquals("Morning", frames.getValue("TIT2").text(1, 7))
        assertEquals("Ana Cafe", frames.getValue("TPE1").text(1, 8))
        assertEquals("First", frames.getValue("TALB").text(1, 5))
    }

    @Test fun anyLetterOutsideThePlainOnesMakesTheTagOneOfTheNewerKindInUtf8() {
        // Version 2.4 with UTF-8 is what Android reads rightly. Two bytes a letter in a 2.3 tag, which is as
        // valid, it narrows to one byte where it can and then guesses an alphabet for all details together:
        // "Björk" alone came back as "Bj" and a Chinese letter on every Android from 8.0 to 17.
        for (tags in listOf(
            SoundTags(title = "夜の歌 ♪", artist = "Ana Café", album = "Plain"),
            SoundTags(title = "Björk"),
            SoundTags(title = "Plain", album = "José"),
        )) {
            val frames = frames(SoundTagWriter.id3(tags), version = 4)
            val given = listOf("TIT2" to tags.title, "TPE1" to tags.artist, "TALB" to tags.album).filter { it.second.isNotEmpty() }
            assertEquals(given.map { it.first }, frames.keys.toList())
            for ((name, text) in given) {
                val frame = frames.getValue(name)
                // A byte that says "UTF-8", then the letters and nothing after them; also for a detail in plain letters.
                assertEquals(3, frame[0].toInt())
                assertEquals(text, String(frame, 1, frame.size - 1, Charsets.UTF_8))
            }
        }
    }

    @Test fun aLongDetailsLengthIsSaidSevenBitsToAByte() {
        val long = "歌".repeat(SoundTagWriter.MAX_LENGTH)
        val tag = SoundTagWriter.id3(SoundTags(title = long))
        // 361 bytes: 0, 0, 2, 105 in sevens. Said plainly (0, 0, 1, 105) a player would take it for 233.
        assertArrayEquals(byteArrayOf(0, 0, 2, 105), tag.copyOfRange(14, 18))
        val frame = frames(tag, version = 4).getValue("TIT2")
        assertEquals(1 + 3 * SoundTagWriter.MAX_LENGTH, frame.size)
        assertEquals(long, String(frame, 1, frame.size - 1, Charsets.UTF_8))
    }

    @Test fun nothingToSayIsNoTagAndWhatIsEmptyIsLeftOut() {
        assertEquals(0, SoundTagWriter.id3(SoundTags()).size)
        assertEquals(0, SoundTagWriter.id3(SoundTags("  ", "\n", "")).size)
        assertEquals(listOf("TPE1"), frames(SoundTagWriter.id3(SoundTags(artist = "Someone")), version = 3).keys.toList())
        // Nothing in a tag can be taken for the start of an MP3 frame: no byte of all ones, whatever the letters.
        for (tags in listOf(
            SoundTags("Title", "Artist", "Album"),
            SoundTags("ÿ \u00FF", "夜の歌", "\uD83C\uDFB5 Łódź"),
            SoundTags(title = "ÿ".repeat(SoundTagWriter.MAX_LENGTH)),
        )) {
            assertFalse(SoundTagWriter.id3(tags).any { it == 0xFF.toByte() })
        }
    }

    // ---- a cover picture in an MP3's tag

    /** The least a JPEG can be and still say its size: its start, the heading with the size, its end. */
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, 1, 0x90.toByte(), 2, 0x58, 3) +
        ByteArray(9) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private val cover = SoundCovers.of(jpeg)!!

    private fun assertPictureFrame(frame: ByteArray, lettersAs: Int) {
        // How its words are written, what kind of file it is, which picture (3: the front cover), no words about it, then the file.
        assertEquals(lettersAs, frame[0].toInt())
        assertEquals("image/jpeg", frame.text(1, 10))
        assertEquals(0, frame.at(11))
        assertEquals(3, frame.at(12))
        assertEquals(0, frame.at(13))
        assertArrayEquals(jpeg, frame.copyOfRange(14, frame.size))
    }

    @Test fun theCoverSaysItsOwnSize() {
        assertEquals(600 to 400, cover.width to cover.height)
    }

    @Test fun anMp3sCoverIsAPictureFrameAfterItsWords() {
        val frames = frames(SoundTagWriter.id3(SoundTags("Morning"), cover), version = 3)
        assertEquals(listOf("TIT2", "APIC"), frames.keys.toList())
        assertPictureFrame(frames.getValue("APIC"), lettersAs = 0)
    }

    @Test fun inATagOfTheNewerKindThePictureIsSaidTheSameWay() {
        val frames = frames(SoundTagWriter.id3(SoundTags("夜"), cover), version = 4)
        assertEquals(listOf("TIT2", "APIC"), frames.keys.toList())
        assertPictureFrame(frames.getValue("APIC"), lettersAs = 3)
    }

    @Test fun aCoverWithoutWordsIsATagToo() {
        val frames = frames(SoundTagWriter.id3(SoundTags(), cover), version = 3)
        assertEquals(listOf("APIC"), frames.keys.toList())
        assertPictureFrame(frames.getValue("APIC"), lettersAs = 0)
        // And without a cover nothing has changed: no words, no tag.
        assertEquals(0, SoundTagWriter.id3(SoundTags(), null).size)
    }

    // ---- FLAC: a block of comments after the stream's description

    private class Block(val kind: Int, val last: Boolean, val body: ByteArray)

    private fun blocks(opening: ByteArray): List<Block> {
        assertEquals("fLaC", opening.text(0, 4))
        val found = ArrayList<Block>()
        var at = 4
        while (at < opening.size) {
            val heading = opening.at(at)
            val length = opening.big(at + 1, 3)
            found += Block(heading and 0x7F, heading and 0x80 != 0, opening.copyOfRange(at + 4, at + 4 + length))
            at += 4 + length
        }
        assertEquals(opening.size, at)
        assertEquals(listOf(found.size - 1), found.indices.filter { found[it].last })
        return found
    }

    private fun comments(block: ByteArray): Pair<String, List<String>> {
        var at = 0
        val vendorLength = block.little(at)
        val vendor = String(block, at + 4, vendorLength, Charsets.UTF_8)
        at += 4 + vendorLength
        val count = block.little(at)
        at += 4
        val list = ArrayList<String>()
        repeat(count) {
            val length = block.little(at)
            list += String(block, at + 4, length, Charsets.UTF_8)
            at += 4 + length
        }
        assertEquals(block.size, at)
        return vendor to list
    }

    private val description = ByteArray(34) { (it + 1).toByte() }

    @Test fun aFlacsDetailsAreACommentBlockAfterItsDescription() {
        // An opening as Drifter writes it for an encoder that gives only the description: the description, then empty padding.
        val opening = Flac.wrap(description)!!
        assertEquals(opening.size, SoundTagWriter.flacOpeningLength(opening + ByteArray(100) { 0x55 }))
        val tagged = SoundTagWriter.flacOpening(opening, SoundTags("Morning", "Ana Café", "夜"))!!
        val blocks = blocks(tagged)
        assertEquals(listOf(0, 4, 1), blocks.map { it.kind })
        assertArrayEquals(description, blocks[0].body)
        val (vendor, list) = comments(blocks[1].body)
        assertEquals("Drifter", vendor)
        assertEquals(listOf("TITLE=Morning", "ARTIST=Ana Café", "ALBUM=夜"), list)
        // The first eight bytes are what Android 8.0 knows a FLAC file by: the description is not the last block.
        assertArrayEquals(opening.copyOfRange(0, 8), tagged.copyOfRange(0, 8))
    }

    private fun assertPictureBlock(block: ByteArray) {
        // Which picture (3: the front cover), the kind of file, no words about it, its size and bits a point, no palette, then the file.
        assertEquals(3, block.big(0, 4))
        assertEquals(10, block.big(4, 4))
        assertEquals("image/jpeg", block.text(8, 10))
        assertEquals(0, block.big(18, 4))
        assertEquals(600, block.big(22, 4))
        assertEquals(400, block.big(26, 4))
        assertEquals(24, block.big(30, 4))
        assertEquals(0, block.big(34, 4))
        assertEquals(jpeg.size, block.big(38, 4))
        assertArrayEquals(jpeg, block.copyOfRange(42, block.size))
    }

    private fun opening(vararg blocks: Pair<Int, ByteArray>): ByteArray {
        var bytes = "fLaC".toByteArray(Charsets.ISO_8859_1)
        blocks.forEachIndexed { index, (kind, body) ->
            val heading = kind or if (index == blocks.lastIndex) 0x80 else 0
            bytes += byteArrayOf(heading.toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body
        }
        return bytes
    }

    @Test fun aFlacsCoverIsAPictureBlockAfterItsComments() {
        val tagged = SoundTagWriter.flacOpening(Flac.wrap(description)!!, SoundTags("Morning"), cover)!!
        val blocks = blocks(tagged)
        assertEquals(listOf(0, 4, 6, 1), blocks.map { it.kind })
        assertArrayEquals(description, blocks[0].body)
        assertEquals(listOf("TITLE=Morning"), comments(blocks[1].body).second)
        assertPictureBlock(blocks[2].body)
    }

    @Test fun aCoverWithoutWordsLeavesTheCommentsAloneAndTakesThePlaceOfAPictureThatWasThere() {
        val own = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0)
        val before = opening(0 to description, 4 to own, 6 to ByteArray(50) { 7 }, 1 to ByteArray(12))
        val blocks = blocks(SoundTagWriter.flacOpening(before, SoundTags(), cover)!!)
        assertEquals(listOf(0, 6, 4, 1), blocks.map { it.kind })
        assertPictureBlock(blocks[1].body)
        assertArrayEquals(own, blocks[2].body)
        // Without a cover and without words the opening is the very one handed in.
        assertTrue(SoundTagWriter.flacOpening(before, SoundTags(), null) === before)
    }

    @Test fun anOpeningOfTheDescriptionAloneAndOneWithCommentsOfItsOwn() {
        // The description marked as the last block: the comments become the last.
        val alone = "fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + description
        assertEquals(alone.size, SoundTagWriter.flacOpeningLength(alone + ByteArray(9)))
        val tagged = blocks(SoundTagWriter.flacOpening(alone, SoundTags(title = "T"))!!)
        assertEquals(listOf(0, 4), tagged.map { it.kind })
        assertEquals(listOf("TITLE=T"), comments(tagged[1].body).second)
        // An encoder's own comments (its name, as a rule) give way to these; its other blocks stay, in their order.
        val own = byteArrayOf(4, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0)
        val seek = byteArrayOf(3, 0, 0, 2, 9, 9)
        val padding = byteArrayOf(0x81.toByte(), 0, 0, 0)
        val busy = "fLaC".toByteArray() + byteArrayOf(0, 0, 0, 34) + description + own + seek + padding
        val replaced = blocks(SoundTagWriter.flacOpening(busy, SoundTags(artist = "A"))!!)
        assertEquals(listOf(0, 4, 3, 1), replaced.map { it.kind })
        assertEquals(listOf("ARTIST=A"), comments(replaced[1].body).second)
        assertArrayEquals(byteArrayOf(9, 9), replaced[2].body)
        // Nothing to say changes nothing; what is not a FLAC opening, or one cut short, is refused.
        assertArrayEquals(busy, SoundTagWriter.flacOpening(busy, SoundTags()))
        assertNull(SoundTagWriter.flacOpening("RIFF".toByteArray() + ByteArray(50), SoundTags("T")))
        assertNull(SoundTagWriter.flacOpeningLength(busy.copyOf(busy.size - 2)))
        assertNull(SoundTagWriter.flacOpeningLength("fLa".toByteArray()))
        assertNull(SoundTagWriter.flacOpening(busy.copyOf(busy.size - 2), SoundTags("T")))
    }

    // ---- WAV: a list of facts after the sound

    @Test fun aWavsDetailsAreAListAfterTheSound() {
        val chunk = SoundTagWriter.wavInfo(SoundTags("Morning", "Ana", "First one"))
        assertEquals("LIST", chunk.text(0, 4))
        assertEquals(chunk.size - 8, chunk.little(4))
        assertEquals("INFO", chunk.text(8, 4))
        val found = LinkedHashMap<String, String>()
        var at = 12
        while (at < chunk.size) {
            val name = chunk.text(at, 4)
            val length = chunk.little(at + 4)
            // The words end with a nothing byte, and every entry begins on an even byte.
            assertEquals(0, chunk.at(at + 8 + length - 1))
            found[name] = String(chunk, at + 8, length - 1, Charsets.UTF_8)
            at += 8 + length + (length and 1)
        }
        assertEquals(chunk.size, at)
        assertEquals(0, chunk.size % 2)
        assertEquals(mapOf("INAM" to "Morning", "IART" to "Ana", "IPRD" to "First one"), found)
        assertEquals(0, SoundTagWriter.wavInfo(SoundTags()).size)
        // The file's heading counts what follows the sound too.
        val header = Wav.header(44_100, 2, 1_000, chunk.size)
        assertEquals(36 + 1_000 + chunk.size, header.little(4))
        assertEquals(1_000, header.little(40))
        assertEquals(1_000L, Wav.parse(header)!!.dataBytes)
    }

    // ---- kept with the project

    @Test fun aProjectKeepsTheDetailsForItsNextExport() {
        val project = Project("p1", "Song", ProjectKind.AUDIO, 1, 2, clips = emptyList(), audio = AudioExportSettings(192, AudioFormat.MP3, SoundTags("Morning", "Ana \"A\"", "夜")))
        val back = (ProjectCodec.decode(ProjectCodec.encode(project)) as ProjectDecodeResult.Ok).project
        assertEquals(SoundTags("Morning", "Ana \"A\"", "夜"), back.audio.tags)
        // A project saved before there were any has none, and what was saved untidy is tidied.
        val plain = ProjectCodec.encode(project.copy(audio = AudioExportSettings(192, AudioFormat.MP3)))
        assertFalse(plain.contains("title"))
        assertEquals(SoundTags(), (ProjectCodec.decode(plain) as ProjectDecodeResult.Ok).project.audio.tags)
        val untidy = ProjectCodec.encode(project).replace("Morning", "  Morning\\n ")
        assertEquals("Morning", (ProjectCodec.decode(untidy) as ProjectDecodeResult.Ok).project.audio.tags.title)
    }

    @Test fun aProjectKeepsWhetherItHasACover() {
        val project = Project("p1", "Song", ProjectKind.AUDIO, 1, 2, clips = emptyList(), audio = AudioExportSettings(192, AudioFormat.MP3, cover = true))
        val text = ProjectCodec.encode(project)
        assertTrue((ProjectCodec.decode(text) as ProjectDecodeResult.Ok).project.audio.cover)
        // A project without one does not mention it, and one saved before there were covers has none.
        val plain = ProjectCodec.encode(project.copy(audio = AudioExportSettings(192, AudioFormat.MP3)))
        assertFalse(plain.contains("cover"))
        assertFalse((ProjectCodec.decode(plain) as ProjectDecodeResult.Ok).project.audio.cover)
        // What is not a yes is a no.
        assertFalse((ProjectCodec.decode(text.replace("\"cover\":true", "\"cover\":\"yes\"")) as ProjectDecodeResult.Ok).project.audio.cover)
    }
}
