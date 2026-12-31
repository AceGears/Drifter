package com.acegears.drifter.core.common.mp3

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * One channel's granule made ready for the stream: its 576 lines, each band amplified by its
 * scale factor (where [Mp3Hearing] is asked, it says how much; otherwise not at all),
 * quantised with a step, and how the Huffman codes of the result are laid out. Which step is the frame's business
 * ([Mp3Frame]). Reused from granule to granule; nothing is allocated while encoding.
 */
internal class Mp3Granule(private val bands: IntArray, private val shortBands: IntArray, private val kept: Int, private val hearing: Mp3Hearing?) {
    val values = IntArray(Mp3Format.GRANULE)

    /** The lines in the order they are sent: as they come for a long window, band by band and window by window for short ones. */
    private val sent = FloatArray(Mp3Format.GRANULE)

    /** Which window the lines were made with ([Mp3Blocks]). */
    var window = Mp3Blocks.LONG
        private set

    /**
     * For each of three short windows, how much finer it is said than the granule, in the
     * format's units of eight steps. A window that lies before a louder one holds what was
     * there before a sharp start; said with the start's step it would be lost in the start's
     * error, and nothing hides an error that comes before its sound. So it is said for its own
     * loudness, as near as whole units go.
     */
    val windowGain = IntArray(3)
    private val windowEnergy = DoubleArray(3)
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

    /** The granule's length in the stream in bits: its scale factors and its codes. */
    var bits = 0
        private set

    /** The scale factors of the 21 bands that have one. */
    val factors = IntArray(Mp3Hearing.FACTORS)

    /** Whether the format's own emphasis of the upper bands is on, on top of the factors. */
    var emphasis = false
        private set

    /** Which of the format's sixteen pairs of lengths the scale factors are said in, and how many bits that makes. */
    private var lengths = 0
    private var factorBits = 0

    /** The finest step this granule can be given: finer, its largest line would be past what the tables can say. */
    var finest = 0
        private set
    private var silent = true

    /** The sum of the squares of the granule's lines: how loud it is. */
    var energy = 0.0
        private set

    /** Takes the granule's lines in, made with the window [type]; [code] then quantises them. */
    fun take(lines: FloatArray, type: Int = Mp3Blocks.LONG) {
        window = type
        var largest = 0f
        var squares = 0.0
        if (type == Mp3Blocks.SHORT) {
            // Three windows' lines are sent band by band, and within a band one window after another.
            // No band is amplified: the three windows together are too short a look for the model of hearing.
            factors.fill(0)
            emphasis = false
            // A short window's line is as wide as three of a long one's: the same pitch is left out above.
            val linesKept = minOf((kept + 2) / 3, Mp3Format.GRANULE / 3)
            windowEnergy.fill(0.0)
            for (line in 0 until linesKept) for (part in 0 until 3) windowEnergy[part] += lines[3 * line + part].toDouble() * lines[3 * line + part]
            for (part in 0 until 3) {
                var later = 0.0
                for (after in part + 1 until 3) later = maxOf(later, windowEnergy[after])
                // A sound four times as high (sixteen times the energy) is eight steps up: one unit for each such, to the nearest.
                windowGain[part] = if (windowEnergy[part] <= 0.0 || later <= windowEnergy[part]) 0 else (ln(later / windowEnergy[part]) / ln(16.0)).toInt().coerceAtMost(MOST_WINDOW_GAIN)
            }
            var at = 0
            for (band in 0 until SHORT_BANDS) {
                for (part in 0 until 3) {
                    val amplify = WINDOW_AMPLIFY[windowGain[part]]
                    for (line in shortBands[band] until shortBands[band + 1]) {
                        val value = if (line < linesKept) lines[3 * line + part] else 0f
                        sent[at] = value
                        val size = abs(value)
                        squares += size.toDouble() * size
                        val root = sqrt(size)
                        powered[at] = sqrt(root) * root * amplify
                        if (powered[at] > largest) largest = powered[at]
                        at++
                    }
                }
            }
        } else {
            windowGain.fill(0)
            System.arraycopy(lines, 0, sent, 0, Mp3Format.GRANULE)
            // Lines above what is said at this bit rate count as nothing.
            powered.fill(0f, kept, Mp3Format.GRANULE)
            // Without a model of hearing every band is left as it is: the same error on every line.
            emphasis = hearing?.factors(lines, kept, factors) ?: false
            for (band in 0 until Mp3Hearing.BANDS) {
                // A band amplified by its factor before it is quantised carries that much less error.
                val by = if (band >= Mp3Hearing.FACTORS) 0 else factors[band] + if (emphasis) Mp3Hearing.EMPHASIS[band] else 0
                val amplify = AMPLIFY[by]
                for (i in bands[band] until minOf(bands[band + 1], kept)) {
                    val size = abs(lines[i])
                    squares += size.toDouble() * size
                    // The value a line is given goes with its size to the power 3/4.
                    val root = sqrt(size)
                    powered[i] = sqrt(root) * root * amplify
                    if (powered[i] > largest) largest = powered[i]
                }
            }
        }
        // The factors are said in the shortest of the format's pairs of lengths that holds them.
        var lower = 0
        var upper = 0
        for (band in 0 until Mp3Hearing.FACTORS) if (band < Mp3Hearing.FIRST_UPPER) lower = maxOf(lower, factors[band]) else upper = maxOf(upper, factors[band])
        lengths = 0
        factorBits = Int.MAX_VALUE
        for (index in LENGTHS.indices) {
            val pair = LENGTHS[index]
            if (lower >= 1 shl pair[0] || upper >= 1 shl pair[1]) continue
            val cost = Mp3Hearing.FIRST_UPPER * pair[0] + (Mp3Hearing.FACTORS - Mp3Hearing.FIRST_UPPER) * pair[1]
            if (cost < factorBits) {
                factorBits = cost
                lengths = index
            }
        }
        energy = squares
        silent = largest <= 0f
        finest = if (silent) 0 else ceil(210 + 16.0 / 3.0 * ln(largest / (Mp3Huffman.MAX_VALUE - 1.0)) / ln(2.0)).toInt().coerceIn(0, 255)
        if (silent) silence() else unquantised()
    }

    /** The step last asked for with [code], before anything was added for short windows. */
    var asked = 210
        private set

    /**
     * Quantises with the step [gain], or the finest this granule can have if that is coarser,
     * and says how many bits the codes take. Short windows are given a step three coarser: a
     * line of theirs is spread over a third of the time, so its error is heard a third as loud,
     * and with three steps more the error is as loud as in the long windows beside them.
     */
    fun code(gain: Int): Int {
        asked = gain
        if (silent) return 0
        val step = (gain - lead + if (window == Mp3Blocks.SHORT) SHORT_STEP else 0).coerceIn(0, 255)
        return quantise(maxOf(step, finest))
    }

    /**
     * How many steps finer than its frame this granule is said: set for a frame's first granule
     * when the frame holds a sharp start and its second granule is the louder. One step for the whole frame would
     * say the quiet before the start as coarsely as the start itself, and nothing hides an error
     * that comes before the sound it belongs to.
     */
    var lead = 0

    /** How loud the granule is, in quantiser steps (see [Mp3Frame.level]); null when there is nothing in it. */
    fun level(): Float? = if (energy <= 0.0) null else (2.0 * ln(energy / Mp3Format.GRANULE) / ln(2.0)).toFloat()

    /** Leaves the granule out: nothing in it, and no scale factors said. */
    fun silence() {
        windowGain.fill(0)
        factors.fill(0)
        emphasis = false
        lengths = 0
        factorBits = 0
        unquantised()
    }

    /** Nothing is quantised yet (or any more). */
    private fun unquantised() {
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
        val a: Int
        val b: Int
        if (window == Mp3Blocks.LONG) {
            // The pairs are said in three stretches that end on band edges, each with the table that suits it.
            var touched = 0
            while (touched < 22 && bands[touched] < big) touched++
            val first = (touched / 3).coerceIn(1, 16)
            val second = ((touched - first) / 2).coerceIn(1, 8)
            region0Count = first - 1
            region1Count = second - 1
            a = minOf(bands[first], big)
            b = minOf(bands[first + second], big)
        } else {
            // With any other window the format allows two stretches and fixes where the first ends.
            region0Count = 0
            region1Count = 0
            a = minOf(Mp3Format.SWITCHED_REGION, big)
            b = big
        }
        tables[0] = Mp3Huffman.bestTable(values, 0, a)
        tables[1] = Mp3Huffman.bestTable(values, a, b)
        tables[2] = Mp3Huffman.bestTable(values, b, big)
        var total = Mp3Huffman.pairBits(values, 0, a, tables[0]) + Mp3Huffman.pairBits(values, a, b, tables[1]) + Mp3Huffman.pairBits(values, b, big, tables[2])
        val plain = Mp3Huffman.quadBits(values, big, end, second = false)
        val fixed = Mp3Huffman.quadBits(values, big, end, second = true)
        secondQuadTable = fixed < plain
        total += minOf(plain, fixed) + factorBits
        bits = total
        return total
    }

    /** Gives the values their signs; called once the step is settled. */
    fun sign() {
        for (i in 0 until quadEnd) if (sent[i] < 0f) values[i] = -values[i]
    }

    fun writeSide(out: Mp3BitWriter) {
        out.put(bits, 12)
        out.put(bigEnd / 2, 9)
        out.put(globalGain, 8)
        // The lengths the scale factors are said in; long blocks.
        out.put(lengths, 4)
        if (window == Mp3Blocks.LONG) {
            out.put(0, 1)
            out.put(tables[0], 5)
            out.put(tables[1], 5)
            out.put(tables[2], 5)
            out.put(region0Count, 4)
            out.put(region1Count, 3)
        } else {
            // Another window: which one, no long windows mixed in below, two tables, and how much finer each short window is said.
            out.put(1, 1)
            out.put(window, 2)
            out.put(0, 1)
            out.put(tables[0], 5)
            out.put(tables[1], 5)
            for (part in 0 until 3) out.put(windowGain[part], 3)
        }
        out.put(if (emphasis) 1 else 0, 1)
        out.put(0, 1)
        out.put(if (secondQuadTable) 1 else 0, 1)
    }

    fun writeCodes(out: Mp3BitWriter) {
        val pair = LENGTHS[lengths]
        if (factorBits > 0) for (band in 0 until Mp3Hearing.FACTORS) out.put(factors[band], if (band < Mp3Hearing.FIRST_UPPER) pair[0] else pair[1])
        val a = if (window == Mp3Blocks.LONG) minOf(bands[region0Count + 1], bigEnd) else minOf(Mp3Format.SWITCHED_REGION, bigEnd)
        val b = if (window == Mp3Blocks.LONG) minOf(bands[region0Count + region1Count + 2], bigEnd) else bigEnd
        Mp3Huffman.writePairs(out, values, 0, a, tables[0])
        Mp3Huffman.writePairs(out, values, a, b, tables[1])
        Mp3Huffman.writePairs(out, values, b, bigEnd, tables[2])
        Mp3Huffman.writeQuads(out, values, bigEnd, quadEnd, secondQuadTable)
    }

    companion object {
        /** How much coarser the step of short windows is: the error of a line is 2 to the power of a quarter of its step. */
        const val SHORT_STEP = 3

        /** The most a short window is said finer than its granule, in units of eight steps: the stream has three bits for it. */
        private const val MOST_WINDOW_GAIN = 7

        /** What a line's value to the power 3/4 is multiplied by for each such unit: four, to that power. */
        private val WINDOW_AMPLIFY = FloatArray(MOST_WINDOW_GAIN + 1) { 2.0.pow(1.5 * it).toFloat() }

        /** A short window's lines are sent in thirteen bands. */
        private const val SHORT_BANDS = 13

        /** The pairs of lengths (lower eleven bands, upper ten) that the stream's four bits can name. */
        private val LENGTHS = arrayOf(
            intArrayOf(0, 0), intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(0, 3), intArrayOf(3, 0), intArrayOf(1, 1), intArrayOf(1, 2), intArrayOf(1, 3),
            intArrayOf(2, 1), intArrayOf(2, 2), intArrayOf(2, 3), intArrayOf(3, 1), intArrayOf(3, 2), intArrayOf(3, 3), intArrayOf(4, 2), intArrayOf(4, 3),
        )

        /** What a line's value to the power 3/4 is multiplied by for each factor: the root of two, to that power. */
        private val AMPLIFY = FloatArray(Mp3Hearing.LOWER_LIMIT + 4) { 2.0.pow(0.375 * it).toFloat() }
    }
}
