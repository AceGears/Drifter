package com.acegears.drifter.core.common.mp3

import kotlin.math.abs

/** Which Huffman table says a stretch of quantised values in the fewest bits, how many, and writing them. */
internal object Mp3Huffman {
    /** The largest value a line can be given: fifteen and thirteen extra bits. */
    const val MAX_VALUE = 15 + 8191

    private val LINBITS = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13)

    fun linbits(table: Int): Int = LINBITS[table]

    fun dimension(table: Int): Int = when (table) {
        1 -> 2
        2, 3 -> 3
        5, 6 -> 4
        7, 8, 9 -> 6
        10, 11, 12 -> 8
        else -> 16
    }

    fun codes(table: Int): IntArray = when (table) {
        1 -> Mp3Tables.CODES_1
        2 -> Mp3Tables.CODES_2
        3 -> Mp3Tables.CODES_3
        5 -> Mp3Tables.CODES_5
        6 -> Mp3Tables.CODES_6
        7 -> Mp3Tables.CODES_7
        8 -> Mp3Tables.CODES_8
        9 -> Mp3Tables.CODES_9
        10 -> Mp3Tables.CODES_10
        11 -> Mp3Tables.CODES_11
        12 -> Mp3Tables.CODES_12
        13 -> Mp3Tables.CODES_13
        15 -> Mp3Tables.CODES_15
        in 16..23 -> Mp3Tables.CODES_16
        in 24..31 -> Mp3Tables.CODES_24
        else -> throw IllegalArgumentException("No Huffman table $table")
    }

    /** Bits that pairs [from, to) of [values] take in [table], signs and extra bits included. */
    fun pairBits(values: IntArray, from: Int, to: Int, table: Int): Int {
        if (table == 0) return 0
        val codes = codes(table)
        val dim = dimension(table)
        val linbits = LINBITS[table]
        var bits = 0
        var i = from
        while (i < to) {
            val x = abs(values[i])
            val y = abs(values[i + 1])
            bits += codes[minOf(x, 15) * dim + minOf(y, 15)] and 31
            if (x != 0) bits++
            if (y != 0) bits++
            if (linbits > 0) {
                if (x >= 15) bits += linbits
                if (y >= 15) bits += linbits
            }
            i += 2
        }
        return bits
    }

    /** The table that says pairs [from, to) in the fewest bits. Every value must be [MAX_VALUE] at most. */
    fun bestTable(values: IntArray, from: Int, to: Int): Int {
        var largest = 0
        for (i in from until to) largest = maxOf(largest, abs(values[i]))
        val candidates: IntArray = when {
            largest == 0 -> return 0
            largest == 1 -> return 1
            largest == 2 -> intArrayOf(2, 3)
            largest == 3 -> intArrayOf(5, 6)
            largest <= 5 -> intArrayOf(7, 8, 9)
            largest <= 7 -> intArrayOf(10, 11, 12)
            largest <= 15 -> intArrayOf(13, 15)
            else -> {
                // One of each family: the first whose extra bits reach the largest value.
                val over = largest - 15
                intArrayOf((16..23).first { over < (1 shl LINBITS[it]) }, (24..31).first { over < (1 shl LINBITS[it]) })
            }
        }
        var best = candidates[0]
        var bestBits = Int.MAX_VALUE
        for (table in candidates) {
            val bits = pairBits(values, from, to, table)
            if (bits < bestBits) {
                bestBits = bits
                best = table
            }
        }
        return best
    }

    /** Bits that the fours [from, to) take, each value 0, 1 or -1, in the first or the second table of fours. */
    fun quadBits(values: IntArray, from: Int, to: Int, second: Boolean): Int {
        val codes = if (second) Mp3Tables.CODES_33 else Mp3Tables.CODES_32
        var bits = 0
        var i = from
        while (i < to) {
            val v = abs(values[i])
            val w = abs(values[i + 1])
            val x = abs(values[i + 2])
            val y = abs(values[i + 3])
            bits += (codes[v * 8 + w * 4 + x * 2 + y] and 31) + v + w + x + y
            i += 4
        }
        return bits
    }

    fun writePairs(out: Mp3BitWriter, values: IntArray, from: Int, to: Int, table: Int) {
        if (table == 0) return
        val codes = codes(table)
        val dim = dimension(table)
        val linbits = LINBITS[table]
        var i = from
        while (i < to) {
            val x = abs(values[i])
            val y = abs(values[i + 1])
            val entry = codes[minOf(x, 15) * dim + minOf(y, 15)]
            out.put(entry ushr 5, entry and 31)
            if (linbits > 0 && x >= 15) out.put(x - 15, linbits)
            if (x != 0) out.put(if (values[i] < 0) 1 else 0, 1)
            if (linbits > 0 && y >= 15) out.put(y - 15, linbits)
            if (y != 0) out.put(if (values[i + 1] < 0) 1 else 0, 1)
            i += 2
        }
    }

    fun writeQuads(out: Mp3BitWriter, values: IntArray, from: Int, to: Int, second: Boolean) {
        val codes = if (second) Mp3Tables.CODES_33 else Mp3Tables.CODES_32
        var i = from
        while (i < to) {
            val entry = codes[abs(values[i]) * 8 + abs(values[i + 1]) * 4 + abs(values[i + 2]) * 2 + abs(values[i + 3])]
            out.put(entry ushr 5, entry and 31)
            for (k in 0 until 4) if (values[i + k] != 0) out.put(if (values[i + k] < 0) 1 else 0, 1)
            i += 4
        }
    }
}
