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

    private fun isHeader(bytes: ByteArray): Boolean {
        if (bytes.size < HEADER_BYTES) return false
        val letters = bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()
        // The first block must be the stream's description (kind 0), thirty-four bytes long.
        val description = bytes[4].toInt() and 0x7F == 0 && bytes[5].toInt() == 0 && bytes[6].toInt() == 0 && bytes[7].toInt() == 34
        return letters && description
    }
}
