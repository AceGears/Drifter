package com.acegears.drifter.core.common.mp3

import kotlin.math.abs
import kotlin.math.pow

/**
 * The tests' own reading of an MP3 stream, written from the format's layout and not from the
 * encoder: frame headings, the side information and the Huffman-coded values of each granule.
 * It reads only what Drifter's encoder writes (MPEG-1 layer III, long and short windows but none mixed, scale factors said for every granule),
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
        /** The window: 0 long, 1 leading to short ones, 2 three short ones, 3 leading back. */
        val blockType: Int = 0,
        private val shortBands: IntArray = IntArray(0),
        /** For each short window, how much finer it is said than the granule, in units of eight steps. */
        val windowGain: IntArray = IntArray(3),
    ) {
        /** How much band [band] was amplified before it was quantised, in factors. */
        fun amplified(band: Int): Int = if (band >= 21) 0 else factors[band] + if (emphasis) PRETAB[band] else 0

        /**
         * The values as a decoder would turn them back into the spectrum, in the order its inverse
         * transform takes them: for short windows line f of window w at 3 * f + w.
         */
        fun spectrum(): FloatArray {
            val step = 2.0.pow((globalGain - 210) / 4.0)
            val out = FloatArray(576)
            if (blockType == 2) {
                // Sent band by band, and within a band one window's lines after another's.
                var at = 0
                for (band in 0 until 13) {
                    for (window in 0 until 3) {
                        for (line in shortBands[band] until shortBands[band + 1]) {
                            val value = values[at++]
                            out[3 * line + window] = (if (value < 0) -1 else 1) * (abs(value).toDouble().pow(4.0 / 3.0) * step * 2.0.pow(-2.0 * windowGain[window])).toFloat()
                        }
                    }
                }
                return out
            }
            for (band in 0 until 22) {
                val back = step * 2.0.pow(-0.5 * amplified(band))
                for (i in bands[band] until bands[band + 1]) out[i] = (if (values[i] < 0) -1 else 1) * (abs(values[i]).toDouble().pow(4.0 / 3.0) * back).toFloat()
            }
            return out
        }
    }

    class Frame(
        val offset: Int,
        val length: Int,
        val bitrateKbps: Int,
        val sampleRate: Int,
        val channels: Int,
        val padded: Boolean,
        val mainDataBegin: Int,
        val granules: List<List<Granule>>,
        /** What the heading says of the channels: 0 two sides, 1 two sides that may be said as sum and difference, 3 one channel. */
        val mode: Int = 0,
        /** Whether this frame's two channels are the sides' sum and their difference. */
        val midSide: Boolean = false,
    ) {
        /**
         * The spectrum of one side (0 left, 1 right) in one of the frame's granules, as a decoder
         * gets it: where the frame carries sum and difference, each side is half their sum or
         * difference times the root of two.
         */
        fun side(granule: Int, side: Int): FloatArray {
            if (!midSide) return granules[granule][side].spectrum()
            val sum = granules[granule][0].spectrum()
            val difference = granules[granule][1].spectrum()
            val root = 0.70710678f
            return FloatArray(576) { if (side == 0) (sum[it] + difference[it]) * root else (sum[it] - difference[it]) * root }
        }
    }

    private var position = 0

    private companion object {
        /** The two lengths of scale factors that each of the sixteen numbers stands for. */
        val SLEN = arrayOf(
            intArrayOf(0, 0), intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(0, 3), intArrayOf(3, 0), intArrayOf(1, 1), intArrayOf(1, 2), intArrayOf(1, 3),
            intArrayOf(2, 1), intArrayOf(2, 2), intArrayOf(2, 3), intArrayOf(3, 1), intArrayOf(3, 2), intArrayOf(3, 3), intArrayOf(4, 2), intArrayOf(4, 3),
        )
        val PRETAB = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 3, 2)

        /** The band edges of a short window at 44.1, 48 and 32 kHz, as the standard lists them. */
        val SHORT_BANDS = mapOf(
            44_100 to intArrayOf(0, 4, 8, 12, 16, 22, 30, 40, 52, 66, 84, 106, 136, 192),
            48_000 to intArrayOf(0, 4, 8, 12, 16, 22, 28, 38, 50, 64, 80, 100, 126, 192),
            32_000 to intArrayOf(0, 4, 8, 12, 16, 22, 30, 42, 58, 78, 104, 138, 180, 192),
        )
    }

    private fun bits(count: Int): Int {
        var value = 0
        repeat(count) {
            value = (value shl 1) or ((bytes[position shr 3].toInt() shr (7 - (position and 7))) and 1)
            position++
        }
        return value
    }

    private class Side(val partLength: Int, val bigValues: Int, val globalGain: Int, val compress: Int, val tables: IntArray, val region0: Int, val region1: Int, val emphasis: Boolean, val countTable: Int, val blockType: Int, val windowGain: IntArray)

    private class Heading(val offset: Int, val length: Int, val bitrate: Int, val sampleRate: Int, val channels: Int, val padded: Boolean, val mainDataBegin: Int, val sides: List<List<Side>>, val mode: Int, val midSide: Boolean)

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
            check(mode != 2) { "Two separate channels were not expected" }
            // Two bits that mean something only where the sides may be joined: sum and difference, and a kind not used here.
            val joined = bits(2)
            check(joined == 0 || (mode == 1 && joined == 2)) { "Channels joined in a way that was not expected: mode $mode, $joined" }
            bits(4)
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
                    var blockType = 0
                    val windowGain = IntArray(3)
                    val tables: IntArray
                    var region0 = 0
                    var region1 = 0
                    if (bits(1) == 1) {
                        // Another window than the plain long one: two stretches of pairs, their edge fixed.
                        blockType = bits(2)
                        check(blockType != 0) { "A switched window of type 0 does not exist" }
                        check(bits(1) == 0) { "Mixed blocks were not expected" }
                        tables = intArrayOf(bits(5), bits(5), 0)
                        for (window in 0 until 3) windowGain[window] = bits(3)
                        check(blockType == 2 || windowGain.all { it == 0 }) { "A gain for a short window where there are none" }
                    } else {
                        tables = intArrayOf(bits(5), bits(5), bits(5))
                        region0 = bits(4)
                        region1 = bits(3)
                    }
                    val emphasis = bits(1) == 1
                    check(bits(1) == 0) { "Scale factors in double steps were not expected" }
                    Side(partLength, bigValues, globalGain, compress, tables, region0, region1, emphasis, bits(1), blockType, windowGain)
                }
            }
            val codesFrom = offset + 4 + if (channels == 1) 17 else 32
            check(position == codesFrom * 8)
            stream.write(bytes, codesFrom, offset + length - codesFrom)
            headings += Heading(offset, length, bitrate, sampleRate, channels, padded, mainDataBegin, sides, mode, joined == 2)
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
                val shortBands = SHORT_BANDS.getValue(heading.sampleRate)
                val granules = heading.sides.map { perChannel -> perChannel.map { side -> granule(side, bands, shortBands) } }
                lastEnd = (position + 7) / 8
                check(lastEnd <= slotStart + slot) { "A frame's codes run ${lastEnd - slotStart - slot} bytes past the frame" }
                found += Frame(heading.offset, heading.length, heading.bitrate, heading.sampleRate, heading.channels, heading.padded, heading.mainDataBegin, granules, heading.mode, heading.midSide)
                slotStart += slot
            }
        } finally {
            bytes = whole
        }
        return found
    }

    private fun granule(side: Side, bands: IntArray, shortBands: IntArray): Granule {
        val end = position + side.partLength
        // The scale factors come first: eleven of one length, ten of another, both named by one number.
        val lengths = SLEN[side.compress]
        val factors: IntArray
        val factorBits: Int
        if (side.blockType == 2) {
            // Short windows have twelve bands with a factor, each said for all three windows.
            repeat(18) { check(bits(lengths[0]) == 0) { "Scale factors of short windows were not expected" } }
            repeat(18) { check(bits(lengths[1]) == 0) { "Scale factors of short windows were not expected" } }
            factors = IntArray(21)
            factorBits = 18 * lengths[0] + 18 * lengths[1]
        } else {
            factors = IntArray(21) { band -> bits(if (band < 11) lengths[0] else lengths[1]) }
            factorBits = 11 * lengths[0] + 10 * lengths[1]
        }
        check(factorBits <= side.partLength) { "The scale factors alone are longer than the part" }
        val values = IntArray(576)
        val big = side.bigValues * 2
        check(big <= 576)
        val first = if (side.blockType != 0) minOf(36, big) else minOf(bands[side.region0 + 1], big)
        val second = if (side.blockType != 0) big else minOf(bands[side.region0 + side.region1 + 2], big)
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
        return Granule(side.partLength, side.bigValues, side.globalGain, side.tables, values, factors, side.emphasis, factorBits, bands, side.blockType, shortBands, side.windowGain)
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
