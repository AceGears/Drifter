package com.acegears.drifter.core.common.mp3

import kotlin.math.abs
import kotlin.math.pow

/**
 * The tests' own reading of an MP3 stream, written from the format's layout and not from the
 * encoder: frame headings, the side information and the Huffman-coded values of each granule.
 * It reads only what Drifter's encoder writes (MPEG-1 layer III, long blocks, scale factors said for every granule),
 * with a frame's codes beginning where the stream says, which may be in the frames before it.
 */
internal class Mp3TestReader(private var bytes: ByteArray) {
    class Granule(
        val partLength: Int,
        val bigValues: Int,
        val globalGain: Int,
        val tables: IntArray,
        val values: IntArray,
        /** The scale factors of the 21 bands that have one, as the stream says them. */
        val factors: IntArray,
        /** Whether the format's own emphasis of the upper bands is on. */
        val emphasis: Boolean,
        /** How many bits of the part are scale factors. */
        val factorBits: Int,
        private val bands: IntArray,
    ) {
        /** How much band [band] was amplified before it was quantised, in factors. */
        fun amplified(band: Int): Int = if (band >= 21) 0 else factors[band] + if (emphasis) PRETAB[band] else 0

        /** The values as a decoder would turn them back into the spectrum. */
        fun spectrum(): FloatArray {
            val step = 2.0.pow((globalGain - 210) / 4.0)
            val out = FloatArray(576)
            for (band in 0 until 22) {
                val back = step * 2.0.pow(-0.5 * amplified(band))
                for (i in bands[band] until bands[band + 1]) out[i] = (if (values[i] < 0) -1 else 1) * (abs(values[i]).toDouble().pow(4.0 / 3.0) * back).toFloat()
            }
            return out
        }
    }

    class Frame(val offset: Int, val length: Int, val bitrateKbps: Int, val sampleRate: Int, val channels: Int, val padded: Boolean, val mainDataBegin: Int, val granules: List<List<Granule>>)

    private var position = 0

    private companion object {
        /** The two lengths of scale factors that each of the sixteen numbers stands for. */
        val SLEN = arrayOf(
            intArrayOf(0, 0), intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(0, 3), intArrayOf(3, 0), intArrayOf(1, 1), intArrayOf(1, 2), intArrayOf(1, 3),
            intArrayOf(2, 1), intArrayOf(2, 2), intArrayOf(2, 3), intArrayOf(3, 1), intArrayOf(3, 2), intArrayOf(3, 3), intArrayOf(4, 2), intArrayOf(4, 3),
        )
        val PRETAB = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 3, 2)
    }

    private fun bits(count: Int): Int {
        var value = 0
        repeat(count) {
            value = (value shl 1) or ((bytes[position shr 3].toInt() shr (7 - (position and 7))) and 1)
            position++
        }
        return value
    }

    private class Side(val partLength: Int, val bigValues: Int, val globalGain: Int, val compress: Int, val tables: IntArray, val region0: Int, val region1: Int, val emphasis: Boolean, val countTable: Int)

    private class Heading(val offset: Int, val length: Int, val bitrate: Int, val sampleRate: Int, val channels: Int, val padded: Boolean, val mainDataBegin: Int, val sides: List<List<Side>>)

    fun frames(): List<Frame> {
        // First every frame's heading and side information; what lies after them in each frame is
        // one continuous stream of codes, in which a frame's own codes may begin before the frame.
        val headings = ArrayList<Heading>()
        val stream = java.io.ByteArrayOutputStream()
        var offset = 0
        while (offset + 4 <= bytes.size) {
            position = offset * 8
            check(bits(11) == 0x7FF) { "No frame heading at byte $offset" }
            check(bits(2) == 3) { "Not MPEG-1" }
            check(bits(2) == 1) { "Not layer III" }
            check(bits(1) == 1) { "A checksum was not expected" }
            val bitrate = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, -1)[bits(4)]
            val sampleRate = intArrayOf(44_100, 48_000, 32_000, -1)[bits(2)]
            val padded = bits(1) == 1
            bits(1)
            val mode = bits(2)
            bits(6)
            val channels = if (mode == 3) 1 else 2
            val length = 144_000 * bitrate / sampleRate + if (padded) 1 else 0
            check(offset + length <= bytes.size) { "The last frame is cut short" }
            val mainDataBegin = bits(9)
            bits(if (channels == 1) 5 else 3)
            bits(4 * channels)
            val sides = List(2) {
                List(channels) {
                    val partLength = bits(12)
                    val bigValues = bits(9)
                    val globalGain = bits(8)
                    val compress = bits(4)
                    check(bits(1) == 0) { "Short blocks were not expected" }
                    val tables = intArrayOf(bits(5), bits(5), bits(5))
                    val region0 = bits(4)
                    val region1 = bits(3)
                    val emphasis = bits(1) == 1
                    check(bits(1) == 0) { "Scale factors in double steps were not expected" }
                    Side(partLength, bigValues, globalGain, compress, tables, region0, region1, emphasis, bits(1))
                }
            }
            val codesFrom = offset + 4 + if (channels == 1) 17 else 32
            check(position == codesFrom * 8)
            stream.write(bytes, codesFrom, offset + length - codesFrom)
            headings += Heading(offset, length, bitrate, sampleRate, channels, padded, mainDataBegin, sides)
            offset += length
        }
        check(offset == bytes.size) { "${bytes.size - offset} bytes after the last frame" }

        val whole = bytes
        val codes = stream.toByteArray()
        val found = ArrayList<Frame>()
        var slotStart = 0
        var lastEnd = 0
        try {
            bytes = codes
            for (heading in headings) {
                val slot = heading.length - 4 - if (heading.channels == 1) 17 else 32
                val start = slotStart - heading.mainDataBegin
                check(heading.mainDataBegin <= 511)
                check(start >= lastEnd) { "A frame's codes begin ${lastEnd - start} bytes inside the codes of the frame before" }
                position = start * 8
                val bands = Mp3Format.longBands(heading.sampleRate)
                val granules = heading.sides.map { perChannel -> perChannel.map { side -> granule(side, bands) } }
                lastEnd = (position + 7) / 8
                check(lastEnd <= slotStart + slot) { "A frame's codes run ${lastEnd - slotStart - slot} bytes past the frame" }
                found += Frame(heading.offset, heading.length, heading.bitrate, heading.sampleRate, heading.channels, heading.padded, heading.mainDataBegin, granules)
                slotStart += slot
            }
        } finally {
            bytes = whole
        }
        return found
    }

    private fun granule(side: Side, bands: IntArray): Granule {
        val end = position + side.partLength
        // The scale factors come first: eleven of one length, ten of another, both named by one number.
        val lengths = SLEN[side.compress]
        val factors = IntArray(21) { band -> bits(if (band < 11) lengths[0] else lengths[1]) }
        val factorBits = 11 * lengths[0] + 10 * lengths[1]
        check(factorBits <= side.partLength) { "The scale factors alone are longer than the part" }
        val values = IntArray(576)
        val big = side.bigValues * 2
        check(big <= 576)
        val first = minOf(bands[side.region0 + 1], big)
        val second = minOf(bands[side.region0 + side.region1 + 2], big)
        var index = 0
        while (index < big) {
            val table = side.tables[if (index < first) 0 else if (index < second) 1 else 2]
            check(table != 4 && table != 14) { "Table $table does not exist" }
            if (table != 0) {
                val pair = symbol(Mp3Huffman.codes(table))
                val dim = Mp3Huffman.dimension(table)
                var x = pair / dim
                var y = pair % dim
                val linbits = Mp3Huffman.linbits(table)
                if (linbits > 0 && x == 15) x += bits(linbits)
                if (x != 0 && bits(1) == 1) x = -x
                if (linbits > 0 && y == 15) y += bits(linbits)
                if (y != 0 && bits(1) == 1) y = -y
                values[index] = x
                values[index + 1] = y
            }
            index += 2
        }
        while (position < end) {
            check(index + 4 <= 576) { "More values than a granule holds" }
            val four = symbol(if (side.countTable == 0) Mp3Tables.CODES_32 else Mp3Tables.CODES_33)
            for (k in 0 until 4) {
                val one = (four shr (3 - k)) and 1
                values[index + k] = if (one != 0 && bits(1) == 1) -1 else one
            }
            index += 4
        }
        check(position == end) { "A granule's values ran ${position - end} bits past its stated length" }
        return Granule(side.partLength, side.bigValues, side.globalGain, side.tables, values, factors, side.emphasis, factorBits, bands)
    }

    /** Reads one code word of a table by trying each length in turn: the codes are prefix-free. */
    private fun symbol(codes: IntArray): Int {
        var code = 0
        for (length in 1..24) {
            code = (code shl 1) or bits(1)
            val wanted = (code shl 5) or length
            val at = codes.indexOf(wanted)
            if (at >= 0) return at
        }
        error("No code word matches at bit $position")
    }
}
