package com.acegears.drifter.core.common

/**
 * A picture carried in a sound file as its cover: a JPEG file's bytes as they are, with the
 * size and the bits a point that the JPEG itself states. Only [SoundCovers.of] makes one, so
 * a cover is always a JPEG that said its size.
 */
class SoundCover internal constructor(val jpeg: ByteArray, val width: Int, val height: Int, val depth: Int)

/**
 * Reads what a JPEG says of itself. A cover is written into the new files Drifter exports
 * (a picture frame in an MP3's tag, a picture block in a FLAC file's opening, an entry in
 * an M4A file's index), and a FLAC file states the picture's size beside it: that size is
 * read here from the picture's own heading, never taken on anybody's word.
 */
object SoundCovers {
    /** The most bytes a cover may have: more than any picture of a sensible size needs, and far inside what each kind of file can hold. */
    const val MAX_BYTES = 2 shl 20

    /** The cover [bytes] are, or null: not a JPEG, one that does not say its size before its picture data begins, cut short, or too large. */
    fun of(bytes: ByteArray): SoundCover? {
        if (bytes.size > MAX_BYTES || bytes.size < 4) return null
        if (at(bytes, 0) != 0xFF || at(bytes, 1) != START) return null
        var place = 2
        while (true) {
            // A marker: a byte of all ones (more of them only fill), then what it marks.
            if (place >= bytes.size || at(bytes, place) != 0xFF) return null
            while (place < bytes.size && at(bytes, place) == 0xFF) place++
            if (place >= bytes.size) return null
            val marker = at(bytes, place)
            place++
            // The file's end, or the start of the picture's data, before any size was said.
            if (marker == END || marker == SCAN) return null
            if (place + 2 > bytes.size) return null
            val length = (at(bytes, place) shl 8) or at(bytes, place + 1)
            if (length < 2 || place + length > bytes.size) return null
            if (marker in SIZE_HEADINGS) {
                // Bits a part, height, width, how many parts.
                if (length < 8) return null
                val bits = at(bytes, place + 2)
                val height = (at(bytes, place + 3) shl 8) or at(bytes, place + 4)
                val width = (at(bytes, place + 5) shl 8) or at(bytes, place + 6)
                val parts = at(bytes, place + 7)
                if (width == 0 || height == 0 || bits == 0 || parts == 0) return null
                return SoundCover(bytes, width, height, bits * parts)
            }
            place += length
        }
    }

    /** The longer side of a cover Drifter makes from a chosen picture, in points: what players show at their largest and a little more. */
    const val LONG_SIDE = 1_000

    /**
     * The size a picture of [width] by [height] is brought to before it is kept as a cover:
     * its longer side [LONG_SIDE] at most, the other in proportion and never nothing; a
     * smaller picture stays as it is. Nothing by nothing for a picture without a size.
     */
    fun fitted(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val longer = maxOf(width, height)
        if (longer <= LONG_SIDE) return width to height
        fun scaled(side: Int) = ((side.toLong() * LONG_SIDE + longer / 2) / longer).toInt().coerceAtLeast(1)
        return scaled(width) to scaled(height)
    }

    private fun at(bytes: ByteArray, index: Int) = bytes[index].toInt() and 0xFF

    private const val START = 0xD8
    private const val END = 0xD9
    private const val SCAN = 0xDA

    /** The headings that state a picture's size ("start of frame"): 0xC0 to 0xCF, but for three of that row that are tables and a spare. */
    private val SIZE_HEADINGS = (0xC0..0xCF).toSet() - setOf(0xC4, 0xC8, 0xCC)
}
