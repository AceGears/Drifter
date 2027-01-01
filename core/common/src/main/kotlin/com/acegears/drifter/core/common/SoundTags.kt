package com.acegears.drifter.core.common

import java.io.ByteArrayOutputStream

/**
 * What a sound file says of itself: a title, who made it, and the album it belongs to. They
 * are written into the new files Drifter exports, never into a file of the user's.
 */
data class SoundTags(val title: String = "", val artist: String = "", val album: String = "") {
    val isEmpty: Boolean get() = title.isEmpty() && artist.isEmpty() && album.isEmpty()
}

/**
 * The bytes that carry [SoundTags] in each kind of file Drifter writes itself: a tag in front
 * of an MP3's sound (ID3), a block of comments in a
 * FLAC file's opening, and a list of facts after a WAV file's sound. An M4A file is put
 * together by the phone's own writer, which has no place for them: [Mp4Details] has what
 * goes into such a file once it is finished.
 */
object SoundTagWriter {
    /** The most letters one detail is kept to. */
    const val MAX_LENGTH = 120

    /** One detail made fit to write: no line breaks or other signs that are not letters, no space at its ends, not too long. */
    fun tidy(text: String): String {
        val plain = StringBuilder(text.length)
        for (letter in text) plain.append(if (letter < ' ' || letter == '\u007F') ' ' else letter)
        var tidy = plain.toString().trim().replace(Regex("\\s+"), " ")
        if (tidy.length > MAX_LENGTH) {
            tidy = tidy.substring(0, MAX_LENGTH)
            // A letter that takes two places is not cut in half.
            if (tidy.last().isHighSurrogate()) tidy = tidy.dropLast(1)
            tidy = tidy.trimEnd()
        }
        return tidy
    }

    fun tidy(tags: SoundTags): SoundTags = SoundTags(tidy(tags.title), tidy(tags.artist), tidy(tags.album))

    /**
     * The tag that goes in front of an MP3 file's sound; nothing when there is nothing to say.
     *
     * Details in plain English letters make a tag of version 2.3 with a byte a letter: the form
     * the oldest players read, with nothing in it to guess at. Any other letter makes the whole
     * tag one of version 2.4 in UTF-8. Version 2.3 has a valid form for such letters too (two
     * bytes each), and Android reads it wrongly: it narrows a detail whose letters each fit a
     * byte and then guesses one alphabet for title, artist and album together. Asked on every
     * emulator from Android 8.0 to 17, "Björk" alone came back as "Bj" and a Chinese letter on
     * all of them, and UTF-8 in a 2.4 tag came back right for every set of words tried.
     */
    fun id3(tags: SoundTags, cover: SoundCover? = null): ByteArray {
        val tidy = tidy(tags)
        val details = listOf("TIT2" to tidy.title, "TPE1" to tidy.artist, "TALB" to tidy.album).filter { it.second.isNotEmpty() }
        if (details.isEmpty() && cover == null) return ByteArray(0)
        val plain = details.all { (_, text) -> text.all { it.code < 0x80 } }
        val frames = ByteArrayOutputStream()
        for ((name, text) in details) {
            // A byte that says how the letters are written (0: a byte each; 3: UTF-8), then the letters.
            val letters = if (plain) text.toByteArray(Charsets.ISO_8859_1) else text.toByteArray(Charsets.UTF_8)
            frames.write(name.toByteArray(Charsets.US_ASCII))
            // Version 2.3 says a frame's length plainly; 2.4 seven bits to a byte.
            frames.write(if (plain) bigEndian(letters.size + 1, 4) else sevens(letters.size + 1))
            frames.write(byteArrayOf(0, 0, if (plain) 0 else 3))
            frames.write(letters)
        }
        if (cover != null) {
            // A picture frame: how its words are written, the kind of file (ended by a nothing byte), which
            // picture it is (3: the front cover), no words about it (a nothing byte), then the file as it is.
            val picture = byteArrayOf(if (plain) 0 else 3) + "image/jpeg".toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 3, 0) + cover.jpeg
            frames.write("APIC".toByteArray(Charsets.US_ASCII))
            frames.write(if (plain) bigEndian(picture.size, 4) else sevens(picture.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(picture)
        }
        // The tag's own length is seven bits to a byte in both versions, so that no byte of it can be
        // taken for the start of sound. Neither can a letter: UTF-8 has no byte of all ones. (A picture
        // has such bytes; a player steps over the tag by its length and does not look inside for sound.)
        val heading = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), if (plain) 3 else 4, 0, 0)
        return heading + sevens(frames.size()) + frames.toByteArray()
    }

    private fun sevens(value: Int) = ByteArray(4) { (value shr (7 * (3 - it)) and 0x7F).toByte() }

    /**
     * How many bytes at the front of a FLAC file are its opening: the four letters and the
     * blocks that describe it, up to where the sound begins. Null when [head] is not the
     * start of a FLAC file or ends before its opening does.
     */
    fun flacOpeningLength(head: ByteArray): Int? {
        if (head.size < 8 || head[0] != 'f'.code.toByte() || head[1] != 'L'.code.toByte() || head[2] != 'a'.code.toByte() || head[3] != 'C'.code.toByte()) return null
        var at = 4
        while (true) {
            if (at + 4 > head.size) return null
            val last = head[at].toInt() and 0x80 != 0
            val length = ((head[at + 1].toInt() and 0xFF) shl 16) or ((head[at + 2].toInt() and 0xFF) shl 8) or (head[at + 3].toInt() and 0xFF)
            at += 4 + length
            if (at > head.size) return null
            if (last) return at
        }
    }

    /**
     * A FLAC file's opening with the details in it: a block of comments straight after the
     * stream's description, in the place of any the encoder wrote itself; its other blocks
     * stay as they are. [opening] is exactly the bytes [flacOpeningLength] counts. Null when
     * it is not a whole opening; [opening] itself when there is nothing to say.
     *
     * A [cover] is a picture block straight after the comments, in the place of any picture
     * the opening had. A cover without words leaves the comments that were there alone.
     */
    fun flacOpening(opening: ByteArray, tags: SoundTags, cover: SoundCover? = null): ByteArray? {
        val tidy = tidy(tags)
        if (tidy.isEmpty && cover == null) return opening
        if (flacOpeningLength(opening) != opening.size) return null
        // The blocks: what kind each is, and what it holds.
        val blocks = ArrayList<Pair<Int, ByteArray>>()
        var at = 4
        while (at < opening.size) {
            val kind = opening[at].toInt() and 0x7F
            val length = ((opening[at + 1].toInt() and 0xFF) shl 16) or ((opening[at + 2].toInt() and 0xFF) shl 8) or (opening[at + 3].toInt() and 0xFF)
            blocks += kind to opening.copyOfRange(at + 4, at + 4 + length)
            at += 4 + length
        }
        if (blocks.isEmpty() || blocks[0].first != FLAC_DESCRIPTION) return null
        val comments = ByteArrayOutputStream()
        val vendor = "Drifter".toByteArray(Charsets.UTF_8)
        comments.write(littleEndian(vendor.size))
        comments.write(vendor)
        val said = listOf("TITLE" to tidy.title, "ARTIST" to tidy.artist, "ALBUM" to tidy.album).filter { it.second.isNotEmpty() }
        comments.write(littleEndian(said.size))
        for ((name, text) in said) {
            val line = "$name=$text".toByteArray(Charsets.UTF_8)
            comments.write(littleEndian(line.size))
            comments.write(line)
        }
        val ordered = ArrayList<Pair<Int, ByteArray>>()
        ordered += blocks[0]
        if (!tidy.isEmpty) ordered += FLAC_COMMENTS to comments.toByteArray()
        if (cover != null) {
            // Which picture (3: the front cover), the kind of file, no words about it, its size, the bits a
            // point, no palette, then the file as it is.
            val kind = "image/jpeg".toByteArray(Charsets.US_ASCII)
            ordered += FLAC_PICTURE to bigEndian(3, 4) + bigEndian(kind.size, 4) + kind + bigEndian(0, 4) +
                bigEndian(cover.width, 4) + bigEndian(cover.height, 4) + bigEndian(cover.depth, 4) + bigEndian(0, 4) +
                bigEndian(cover.jpeg.size, 4) + cover.jpeg
        }
        ordered += blocks.drop(1).filter { (kind, _) -> !(kind == FLAC_COMMENTS && !tidy.isEmpty) && !(kind == FLAC_PICTURE && cover != null) }
        val out = ByteArrayOutputStream()
        out.write(opening, 0, 4)
        for ((index, block) in ordered.withIndex()) {
            // Only the last block says it is the last. The description never is: Android 8.0 knows a FLAC file by that.
            out.write(block.first or if (index == ordered.lastIndex) 0x80 else 0)
            out.write(bigEndian(block.second.size, 3))
            out.write(block.second)
        }
        return out.toByteArray()
    }

    /** The list of facts that goes after a WAV file's sound; nothing when there is nothing to say. */
    fun wavInfo(tags: SoundTags): ByteArray {
        val tidy = tidy(tags)
        val list = ByteArrayOutputStream()
        for ((name, text) in listOf("INAM" to tidy.title, "IART" to tidy.artist, "IPRD" to tidy.album)) {
            if (text.isEmpty()) continue
            // The words end with a nothing byte, and an entry of odd length is followed by one more.
            val words = text.toByteArray(Charsets.UTF_8) + 0
            list.write(name.toByteArray(Charsets.US_ASCII))
            list.write(littleEndian(words.size))
            list.write(words)
            if (words.size and 1 == 1) list.write(0)
        }
        if (list.size() == 0) return ByteArray(0)
        return "LIST".toByteArray(Charsets.US_ASCII) + littleEndian(list.size() + 4) + "INFO".toByteArray(Charsets.US_ASCII) + list.toByteArray()
    }

    private const val FLAC_DESCRIPTION = 0
    private const val FLAC_COMMENTS = 4
    private const val FLAC_PICTURE = 6

    private fun bigEndian(value: Int, bytes: Int) = ByteArray(bytes) { (value shr (8 * (bytes - 1 - it))).toByte() }

    private fun littleEndian(value: Int) = ByteArray(4) { (value shr (8 * it)).toByte() }
}
