package com.acegears.drifter.core.common.mp3

/** The fixed figures of an MPEG-1 layer III stream that are not Huffman codes: rates, bands, frame lengths. */
internal object Mp3Format {
    /** Kilobits a second, by the number a frame's heading carries (1 to 14). */
    val BITRATES = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)

    /** Samples a second, by the number a frame's heading carries. */
    val SAMPLE_RATES = intArrayOf(44_100, 48_000, 32_000)

    const val GRANULE = 576

    /** The edges of the 22 scale-factor bands of a long block, in spectral lines; the Huffman regions end on them. */
    private val LONG_BANDS = arrayOf(
        intArrayOf(0, 4, 8, 12, 16, 20, 24, 30, 36, 44, 52, 62, 74, 90, 110, 134, 162, 196, 238, 288, 342, 418, 576),
        intArrayOf(0, 4, 8, 12, 16, 20, 24, 30, 36, 42, 50, 60, 72, 88, 106, 128, 156, 190, 230, 276, 330, 384, 576),
        intArrayOf(0, 4, 8, 12, 16, 20, 24, 30, 36, 44, 54, 66, 82, 102, 126, 156, 194, 240, 296, 364, 448, 550, 576),
    )

    /** The edges of the 13 scale-factor bands of a short window, in its 192 lines. */
    private val SHORT_BANDS = arrayOf(
        intArrayOf(0, 4, 8, 12, 16, 22, 30, 40, 52, 66, 84, 106, 136, 192),
        intArrayOf(0, 4, 8, 12, 16, 22, 28, 38, 50, 64, 80, 100, 126, 192),
        intArrayOf(0, 4, 8, 12, 16, 22, 30, 42, 58, 78, 104, 138, 180, 192),
    )

    /** Where the first stretch of pairs ends when a granule's window is not the plain long one: the format fixes it. */
    const val SWITCHED_REGION = 36

    fun rateIndex(sampleRate: Int): Int = SAMPLE_RATES.indexOf(sampleRate)

    fun bitrateIndex(kbps: Int): Int = if (kbps <= 0) -1 else BITRATES.indexOf(kbps)

    fun longBands(sampleRate: Int): IntArray = LONG_BANDS[rateIndex(sampleRate)]

    fun shortBands(sampleRate: Int): IntArray = SHORT_BANDS[rateIndex(sampleRate)]

    /**
     * The highest pitch that is said at a bit rate: with few bits for each channel, what is
     * too high for most ears to miss is left out, and the bits go to what is heard.
     */
    fun highestHertz(kbps: Int, channels: Int): Int {
        val each = kbps / channels
        return when {
            each >= 112 -> 20_000
            each >= 96 -> 18_500
            each >= 80 -> 17_500
            each >= 64 -> 16_000
            each >= 56 -> 15_000
            each >= 48 -> 14_000
            each >= 40 -> 12_000
            else -> 11_000
        }
    }

    /** How many of a granule's 576 lines, which reach half the sample rate, lie below [highestHertz]. */
    fun linesKept(sampleRate: Int, kbps: Int, channels: Int): Int =
        minOf(GRANULE.toLong(), (highestHertz(kbps, channels).toLong() * GRANULE * 2 + sampleRate - 1) / sampleRate).toInt()

    /** Bytes of side information after the four of the heading. */
    fun sideBytes(channels: Int): Int = if (channels == 1) 17 else 32

    /** A frame's length in bytes without its padding byte: 1152 samples at the bit rate. */
    fun frameBytes(kbps: Int, sampleRate: Int): Int = 144_000 * kbps / sampleRate

    /** What is left of a second's bytes after whole frames, in units of 1 / sampleRate of a byte, for one frame. */
    fun frameRemainder(kbps: Int, sampleRate: Int): Int = 144_000 * kbps % sampleRate
}

/** Bits written most significant first into a fixed array, as the format reads them. */
internal class Mp3BitWriter(capacity: Int) {
    val bytes = ByteArray(capacity)
    var bitCount = 0
        private set

    fun put(value: Int, bits: Int) {
        var left = bits
        while (left > 0) {
            val room = 8 - (bitCount and 7)
            val take = minOf(room, left)
            val part = (value ushr (left - take)) and ((1 shl take) - 1)
            val at = bitCount shr 3
            bytes[at] = (bytes[at].toInt() or (part shl (room - take))).toByte()
            bitCount += take
            left -= take
        }
    }

    fun reset() {
        bytes.fill(0, 0, (bitCount + 7) shr 3)
        bitCount = 0
    }
}
