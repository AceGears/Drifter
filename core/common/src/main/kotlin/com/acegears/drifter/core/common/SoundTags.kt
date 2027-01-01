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
 * of an MP3's sound (ID3, version 2.3, the one every player reads), a block of comments in a
 * FLAC file's opening, and a list of facts after a WAV file's sound. An M4A file is put
 * together by the phone's own writer, which has no place for them.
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

    /** Whether a file of this kind is written with its details in it. */
    fun carries(format: AudioFormat): Boolean = format != AudioFormat.M4A

    /** The tag that goes in front of an MP3 file's sound; nothing when there is nothing to say. */
    fun id3(tags: SoundTags): ByteArray {
        val tidy = tidy(tags)
        val frames = ByteArrayOutputStream()
        for ((name, text) in listOf("TIT2" to tidy.title, "TPE1" to tidy.artist, "TALB" to tidy.album)) {
            if (text.isEmpty()) continue
            // One byte a letter for plain English letters and signs; otherwise two, after a mark that says which
            // byte comes first. Accented letters could be said in one byte too, but players guess at which
            // alphabet such bytes are in, and two bytes leave nothing to guess.
            val plain = text.all { it.code < 0x80 }
            val letters = if (plain) text.toByteArray(Charsets.ISO_8859_1) else byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
            frames.write(name.toByteArray(Charsets.US_ASCII))
            frames.write(bigEndian(letters.size + 1, 4))
            frames.write(byteArrayOf(0, 0, if (plain) 0 else 1))
            frames.write(letters)
        }
        if (frames.size() == 0) return ByteArray(0)
        val size = frames.size()
        // The length is written seven bits to a byte, so that no byte of it can be taken for the start of sound.
        val heading = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(), (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte())
        return heading + frames.toByteArray()
    }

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
     */
    fun flacOpening(opening: ByteArray, tags: SoundTags): ByteArray? {
        val tidy = tidy(tags)
        if (tidy.isEmpty) return opening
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
        val ordered = listOf(blocks[0], FLAC_COMMENTS to comments.toByteArray()) + blocks.drop(1).filter { it.first != FLAC_COMMENTS }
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

    private fun bigEndian(value: Int, bytes: Int) = ByteArray(bytes) { (value shr (8 * (bytes - 1 - it))).toByte() }

    private fun littleEndian(value: Int) = ByteArray(4) { (value shr (8 * it)).toByte() }
}
