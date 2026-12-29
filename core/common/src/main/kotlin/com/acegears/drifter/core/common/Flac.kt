package com.acegears.drifter.core.common

/** What the start of a FLAC file says about its sound. [totalFrames] is 0 when the file does not say how long it is. */
data class FlacInfo(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val totalFrames: Long)

/**
 * The beginning of a FLAC file: four letters, then a block describing the stream. An encoder
 * that writes as it goes cannot know the sound's length when it writes that block, and
 * leaves it empty; a file without it plays, but shows no length. Drifter knows the length
 * and writes it in afterwards.
 */
object Flac {
    /** How many bytes from the start of the file hold the letters and the stream's description. */
    const val HEADER_BYTES = 42
    private const val DESCRIPTION_BYTES = 34
    private const val MAX_TOTAL = (1L shl 36) - 1

    /** Reads the description from the first [HEADER_BYTES] bytes of a file; null when they are not the start of a FLAC file. */
    fun describe(header: ByteArray): FlacInfo? {
        if (!isHeader(header)) return null
        fun at(index: Int): Int = header[index].toInt() and 0xFF
        // Twenty bits of sample rate, three of channels less one, five of bits less one, thirty-six of length.
        val sampleRate = (at(18) shl 12) or (at(19) shl 4) or (at(20) shr 4)
        val channels = ((at(20) shr 1) and 0x07) + 1
        val bitsPerSample = (((at(20) and 0x01) shl 4) or (at(21) shr 4)) + 1
        val total = ((at(21) and 0x0F).toLong() shl 32) or (at(22).toLong() shl 24) or (at(23).toLong() shl 16) or (at(24).toLong() shl 8) or at(25).toLong()
        return FlacInfo(sampleRate, channels, bitsPerSample, total)
    }

    /**
     * Writes the sound's length, in frames, into the first [HEADER_BYTES] bytes of a file.
     * False, with nothing changed, when they are not the start of a FLAC file or the length
     * is more than the format can say.
     */
    fun setTotalFrames(header: ByteArray, totalFrames: Long): Boolean {
        if (!isHeader(header) || totalFrames < 0 || totalFrames > MAX_TOTAL) return false
        // Thirty-six bits: the low half of one byte and the four bytes after it.
        header[21] = ((header[21].toInt() and 0xF0) or ((totalFrames shr 32).toInt() and 0x0F)).toByte()
        header[22] = (totalFrames shr 24).toByte()
        header[23] = (totalFrames shr 16).toByte()
        header[24] = (totalFrames shr 8).toByte()
        header[25] = totalFrames.toByte()
        return true
    }

    /**
     * The beginning of a file for an encoder that gives only the sound (Android 8.0's does):
     * the letters and a description saying every block is [blockSize] frames (the last may be
     * shorter). The smallest and largest frame and the check sum are left as "not known",
     * which the format allows; the length is whatever [info] says.
     */
    fun header(info: FlacInfo, blockSize: Int): ByteArray {
        val bytes = wrap(ByteArray(DESCRIPTION_BYTES))!!
        val size = blockSize.coerceIn(16, 0xFFFF)
        for (at in intArrayOf(8, 10)) {
            bytes[at] = (size shr 8).toByte()
            bytes[at + 1] = size.toByte()
        }
        // Twenty bits of sample rate, three of channels less one, five of bits less one.
        val channels = (info.channels - 1).coerceIn(0, 7)
        val bits = (info.bitsPerSample - 1).coerceIn(3, 31)
        bytes[18] = (info.sampleRate shr 12).toByte()
        bytes[19] = (info.sampleRate shr 4).toByte()
        bytes[20] = (((info.sampleRate and 0x0F) shl 4) or (channels shl 1) or (bits shr 4)).toByte()
        bytes[21] = ((bits and 0x0F) shl 4).toByte()
        setTotalFrames(bytes, info.totalFrames)
        return bytes
    }

    /**
     * A whole opening from a stream's description alone (which is how some encoders hand it
     * over): the letters, the description's heading, the description, and an empty block of
     * padding as the last one. The padding is there so that the description is not marked as
     * the last block: Android 8.0 recognises a FLAC file by its first eight bytes with that
     * mark cleared, and opens no file that has it set. Null when [description] is not one.
     */
    fun wrap(description: ByteArray): ByteArray? {
        if (description.size != DESCRIPTION_BYTES) return null
        val bytes = ByteArray(HEADER_BYTES + 4)
        "fLaC".forEachIndexed { index, letter -> bytes[index] = letter.code.toByte() }
        bytes[7] = DESCRIPTION_BYTES.toByte() // kind 0, not the last block
        description.copyInto(bytes, 8)
        bytes[HEADER_BYTES] = 0x81.toByte() // the last block, of kind 1: padding, of no length
        return bytes
    }

    /**
     * How many frames of sound the encoded frame starting at the front of [frame] holds, read
     * from its heading; null when the bytes are not the start of an encoded frame.
     */
    fun frameBlockSize(frame: ByteArray): Int? {
        fun at(index: Int): Int = frame[index].toInt() and 0xFF
        // Fourteen set bits and a clear one, then whether blocks vary in size.
        if (frame.size < 5 || at(0) != 0xFF || at(1) and 0xFE != 0xF8) return null
        return when (val code = at(2) shr 4) {
            0 -> null
            1 -> 192
            in 2..5 -> 576 shl (code - 2)
            6, 7 -> {
                // Written out after the frame's number, whose first byte says how many bytes it is.
                val first = at(4)
                val numberBytes = when {
                    first and 0x80 == 0 -> 1
                    first and 0xE0 == 0xC0 -> 2
                    first and 0xF0 == 0xE0 -> 3
                    first and 0xF8 == 0xF0 -> 4
                    first and 0xFC == 0xF8 -> 5
                    first and 0xFE == 0xFC -> 6
                    first == 0xFE -> 7
                    else -> return null
                }
                val start = 4 + numberBytes
                if (code == 6) {
                    if (frame.size <= start) null else at(start) + 1
                } else {
                    if (frame.size <= start + 1) null else ((at(start) shl 8) or at(start + 1)) + 1
                }
            }
            else -> 256 shl (code - 8)
        }
    }

    private fun isHeader(bytes: ByteArray): Boolean {
        if (bytes.size < HEADER_BYTES) return false
        val letters = bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()
        // The first block must be the stream's description (kind 0), thirty-four bytes long.
        val description = bytes[4].toInt() and 0x7F == 0 && bytes[5].toInt() == 0 && bytes[6].toInt() == 0 && bytes[7].toInt() == 34
        return letters && description
    }
}
