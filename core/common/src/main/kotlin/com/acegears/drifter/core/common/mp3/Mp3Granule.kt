package com.acegears.drifter.core.common.mp3

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * One channel's granule made ready for the stream: its 576 lines quantised with the finest
 * step whose Huffman codes fit a number of bits, and how those codes are laid out. Reused
 * from granule to granule; nothing is allocated while encoding.
 */
internal class Mp3Granule(private val bands: IntArray) {
    val values = IntArray(Mp3Format.GRANULE)
    private val powered = FloatArray(Mp3Format.GRANULE)

    /** The step, as the stream states it: a line is its value to the power 4/3 times 2 to the (gain - 210) / 4. */
    var globalGain = 210
        private set

    /** Where the pairs end and the fours begin, in lines. */
    var bigEnd = 0
        private set

    /** Where the fours end; every line from here on is nothing. */
    var quadEnd = 0
        private set
    val tables = IntArray(3)
    var region0Count = 0
        private set
    var region1Count = 0
        private set
    var secondQuadTable = false
        private set

    /** The length of the granule's codes in bits. */
    var bits = 0
        private set

    /** Quantises [lines] as finely as [budget] bits allow. */
    fun fit(lines: FloatArray, budget: Int) {
        var largest = 0f
        for (i in 0 until Mp3Format.GRANULE) {
            val size = abs(lines[i])
            // The value a line is given goes with its size to the power 3/4.
            val root = sqrt(size)
            powered[i] = sqrt(root) * root
            if (powered[i] > largest) largest = powered[i]
        }
        if (largest <= 0f) {
            silence()
            return
        }
        // No finer than the largest value the tables can say.
        val finest = ceil(210 + 16.0 / 3.0 * ln(largest / (Mp3Huffman.MAX_VALUE - 1.0)) / ln(2.0)).toInt()
        var low = finest.coerceIn(0, 255)
        var high = 255
        // The finest step that fits: fewer bits are needed the coarser the step, nearly always.
        while (low < high) {
            val middle = (low + high) / 2
            if (quantise(middle) <= budget) high = middle else low = middle + 1
        }
        // "Nearly always": the step found is tried, and a coarser one taken until one does fit.
        while (quantise(low) > budget && low < 255) low++
        if (bits > budget) silence()
    }

    private fun silence() {
        values.fill(0)
        globalGain = 210
        bigEnd = 0
        quadEnd = 0
        tables.fill(0)
        region0Count = 0
        region1Count = 0
        secondQuadTable = false
        bits = 0
    }

    /** Quantises with one step, lays the codes out and says how many bits they take. */
    private fun quantise(gain: Int): Int {
        globalGain = gain
        val scale = 2.0.pow(-(gain - 210) * 3.0 / 16.0).toFloat()
        var end = 0
        for (i in 0 until Mp3Format.GRANULE) {
            // Rounded a little below the half, as the standard's own quantiser does.
            val value = minOf((powered[i] * scale + 0.4054f).toInt(), Mp3Huffman.MAX_VALUE)
            values[i] = value
            if (value != 0) end = i + 1
        }
        if (end and 1 == 1) end++
        // From the top down, fours of nothing but 0 and 1 are said by the tables of fours.
        var big = end
        while (big >= 4 && values[big - 1] <= 1 && values[big - 2] <= 1 && values[big - 3] <= 1 && values[big - 4] <= 1) big -= 4
        bigEnd = big
        quadEnd = end
        // The pairs are said in three stretches that end on band edges, each with the table that suits it.
        var touched = 0
        while (touched < 22 && bands[touched] < big) touched++
        val first = (touched / 3).coerceIn(1, 16)
        val second = ((touched - first) / 2).coerceIn(1, 8)
        region0Count = first - 1
        region1Count = second - 1
        val a = minOf(bands[first], big)
        val b = minOf(bands[first + second], big)
        tables[0] = Mp3Huffman.bestTable(values, 0, a)
        tables[1] = Mp3Huffman.bestTable(values, a, b)
        tables[2] = Mp3Huffman.bestTable(values, b, big)
        var total = Mp3Huffman.pairBits(values, 0, a, tables[0]) + Mp3Huffman.pairBits(values, a, b, tables[1]) + Mp3Huffman.pairBits(values, b, big, tables[2])
        val plain = Mp3Huffman.quadBits(values, big, end, second = false)
        val fixed = Mp3Huffman.quadBits(values, big, end, second = true)
        secondQuadTable = fixed < plain
        total += minOf(plain, fixed)
        bits = total
        return total
    }

    /** Gives the values their signs; called once the step is settled. */
    fun sign(lines: FloatArray) {
        for (i in 0 until quadEnd) if (lines[i] < 0f) values[i] = -values[i]
    }

    fun writeSide(out: Mp3BitWriter) {
        out.put(bits, 12)
        out.put(bigEnd / 2, 9)
        out.put(globalGain, 8)
        // No scale factors, long blocks.
        out.put(0, 4)
        out.put(0, 1)
        out.put(tables[0], 5)
        out.put(tables[1], 5)
        out.put(tables[2], 5)
        out.put(region0Count, 4)
        out.put(region1Count, 3)
        out.put(0, 1)
        out.put(0, 1)
        out.put(if (secondQuadTable) 1 else 0, 1)
    }

    fun writeCodes(out: Mp3BitWriter) {
        val a = minOf(bands[region0Count + 1], bigEnd)
        val b = minOf(bands[region0Count + region1Count + 2], bigEnd)
        Mp3Huffman.writePairs(out, values, 0, a, tables[0])
        Mp3Huffman.writePairs(out, values, a, b, tables[1])
        Mp3Huffman.writePairs(out, values, b, bigEnd, tables[2])
        Mp3Huffman.writeQuads(out, values, bigEnd, quadEnd, secondQuadTable)
    }
}
