package com.acegears.drifter.core.common.mp3

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Short windows for sharp starts: which blocks get them, where a sharp start is found, that
 * the four windows fit one another, and that what the encoder then writes is still the sound.
 * The way back from lines to the filter bank's samples is written here from the format's own
 * description of a decoder, not taken from the encoder.
 */
class Mp3ShortBlocksTest {
    private val long = Mp3Blocks.LONG
    private val start = Mp3Blocks.START
    private val short = Mp3Blocks.SHORT
    private val stop = Mp3Blocks.STOP

    private fun windows(wants: List<Boolean>): List<Int> {
        val out = ArrayList<Int>()
        var last = Mp3Blocks.NONE
        for (i in wants.indices) {
            last = Mp3Blocks.next(last, wants[i], wants.getOrElse(i + 1) { false })
            out += last
        }
        return out
    }

    /** A sequence of numbers that looks random and is the same every time. */
    private class Dice(private var state: Long) {
        fun next(): Double {
            state = state * 6_364_136_223_846_793_005L + 1_442_695_040_888_963_407L
            return ((state ushr 11) and 0xFFFFFFFFFFL).toDouble() / 0x10000000000L.toDouble()
        }

        /** Between -1 and 1. */
        fun around(): Double = next() * 2 - 1
    }

    // ---- which window a block gets

    @Test fun aBlockWithASharpStartIsShortAndItsNeighboursLeadInAndOut() {
        assertEquals(listOf(long, long, long), windows(listOf(false, false, false)))
        assertEquals(listOf(long, start, short, stop, long), windows(listOf(false, false, true, false, false)))
        // Nothing came before the first block: it can be short at once.
        assertEquals(listOf(short, stop, long), windows(listOf(true, false, false)))
        // Two sharp starts with one block between them: that block stays short, since a block that leads back cannot lead in.
        assertEquals(listOf(start, short, short, short, stop, long), windows(listOf(false, true, false, true, false, false)))
        assertEquals(listOf(start, short, short, stop, start, short, stop), windows(listOf(false, true, true, false, false, true, false)))
    }

    @Test fun anyRunOfWishesGivesAnOrderTheFormatAllows() {
        val dice = Dice(5)
        val allowed = mapOf(long to setOf(long, start), start to setOf(short), short to setOf(short, stop), stop to setOf(long, start))
        repeat(200) {
            val often = dice.next()
            val wants = List(60) { dice.next() < often }
            val got = windows(wants)
            for (i in wants.indices) {
                if (wants[i]) assertEquals("block $i of $wants", short, got[i])
                if (i > 0) assertTrue("${got[i - 1]} then ${got[i]} at $i of $wants", got[i] in allowed.getValue(got[i - 1]))
                // A block is short without a sharp start of its own only between two that have one.
                if (got[i] == short && !wants[i]) assertTrue("block $i of $wants", i > 0 && got[i - 1] == short && wants.getOrElse(i + 1) { false })
            }
            assertTrue(got[0] != stop)
        }
    }

    // ---- where a sharp start is found

    /** For each third of a granule (192 samples) of [sound], whether a sharp start was found in it. */
    private fun sharpStarts(sound: (Int) -> Double, samples: Int): List<Boolean> {
        val analysis = Mp3Analysis()
        val attack = Mp3Attack()
        val input = FloatArray(576)
        val bands = FloatArray(576)
        val found = ArrayList<Boolean>()
        for (granule in 0 until samples / 576) {
            for (i in 0 until 576) input[i] = sound(granule * 576 + i).toFloat()
            analysis.filter(input, bands)
            val thirds = attack.thirds(bands)
            for (third in 0 until 3) found += thirds shr third and 1 == 1
        }
        return found
    }

    @Test fun steadySoundsHaveNoSharpStart() {
        val rate = 44_100.0
        val dice = Dice(9)
        val noise = DoubleArray(rate.toInt() * 2) { dice.around() }
        val sounds = mapOf<String, (Int) -> Double>(
            "silence" to { _ -> 0.0 },
            "a tone" to { i -> 0.4 * sin(2 * PI * 440 * i / rate) },
            // A wave so long that a third of a granule sees only a part of it.
            "a very low tone" to { i -> 0.5 * sin(2 * PI * 41 * i / rate) },
            "two low tones" to { i -> 0.3 * sin(2 * PI * 55 * i / rate) + 0.3 * sin(2 * PI * 82.4 * i / rate) },
            "two tones that beat" to { i -> 0.3 * sin(2 * PI * 440 * i / rate) + 0.3 * sin(2 * PI * 446 * i / rate) },
            "two high tones that beat fast" to { i -> 0.3 * sin(2 * PI * 5_000 * i / rate) + 0.3 * sin(2 * PI * 5_040 * i / rate) },
            "a chord" to { i -> 0.2 * sin(2 * PI * 220 * i / rate) + 0.15 * sin(2 * PI * 1_870 * i / rate) + 0.1 * sin(2 * PI * 7_300 * i / rate) },
            "noise" to { i -> 0.3 * noise[i] },
            "quiet noise" to { i -> 0.001 * noise[i] },
            "noise under a tone" to { i -> 0.4 * sin(2 * PI * 330 * i / rate) + 0.02 * noise[i] },
            // A sound that comes up over half a second is no sharp start.
            "a tone that swells" to { i -> minOf(1.0, i / (rate / 2)) * 0.4 * sin(2 * PI * 880 * i / rate) },
            "noise that swells" to { i -> minOf(1.0, i / (rate / 2)) * 0.3 * noise[i] },
        )
        for ((name, sound) in sounds) {
            val found = sharpStarts(sound, rate.toInt() * 2)
            // The very first sound out of nothing is a start, and may be found as one.
            assertEquals("$name: sharp starts at ${found.indices.filter { found[it] }}", emptyList<Int>(), found.indices.filter { found[it] && it > 6 })
        }
    }

    @Test fun aSharpStartIsFoundWhereItBegins() {
        val rate = 44_100.0
        val dice = Dice(3)
        val noise = DoubleArray(40_000) { dice.around() }
        // The filter bank gives a sample its weight 256 samples later; a third of a granule is 192 samples.
        fun thirdOf(sample: Int) = (sample + 256) / 192
        for (at in listOf(10_000, 10_100, 10_250, 17_333, 23_456)) {
            val cases = mapOf<String, (Int) -> Double>(
                "noise out of silence" to { i -> if (i < at) 0.0 else 0.3 * noise[i] },
                "noise out of a quiet tone" to { i -> 0.003 * sin(2 * PI * 1_000 * i / rate) + if (i < at) 0.0 else 0.3 * noise[i] * Math.exp(-(i - at) / 300.0) },
                // A click is hidden in the loudness of a low tone but not in its pitch.
                "a click over a low tone" to { i -> 0.1 * sin(2 * PI * 330 * i / rate) + if (i == at) 0.6 else 0.0 },
                "a snare over music" to { i ->
                    0.15 * sin(2 * PI * 220 * i / rate) + 0.1 * sin(2 * PI * 1_870 * i / rate) + if (i < at) 0.0 else 0.5 * noise[i] * Math.exp(-(i - at) / 2_000.0)
                },
            )
            for ((name, sound) in cases) {
                val found = sharpStarts(sound, 40_000 / 576 * 576)
                val where = found.indices.filter { found[it] && it > 6 }
                assertTrue("$name at $at: found at $where, expected ${thirdOf(at)}", where.isNotEmpty())
                // Found where it begins, give or take a third, and nowhere else.
                assertTrue("$name at $at: found at $where, expected ${thirdOf(at)}", where.all { it in thirdOf(at) - 1..thirdOf(at) + 1 })
            }
        }
        // What is far too quiet to be heard is not worth short windows.
        val faint = sharpStarts({ i -> if (i < 10_000) 0.0 else 0.000_02 * noise[i] }, 40_000 / 576 * 576)
        assertFalse(faint.any { it })
    }

    // ---- the four windows fit one another

    /** The standard's eight figures for the butterflies between neighbouring bands. */
    private val butterfly = doubleArrayOf(-0.6, -0.535, -0.33, -0.185, -0.095, -0.041, -0.0142, -0.0037)

    private fun window(type: Int, i: Int): Double = when (type) {
        1 -> if (i < 18) sin(PI / 36 * (i + 0.5)) else if (i < 24) 1.0 else if (i < 30) sin(PI / 12 * (i - 18 + 0.5)) else 0.0
        3 -> if (i < 6) 0.0 else if (i < 12) sin(PI / 12 * (i - 6 + 0.5)) else if (i < 18) 1.0 else sin(PI / 36 * (i + 0.5))
        else -> sin(PI / 36 * (i + 0.5))
    }

    /**
     * A decoder's way back from one block's lines to 36 samples a band, to be added to its
     * neighbours' where they overlap: [carried] holds the second half of the block before and
     * is given this block's; what is returned is the granule the two halves make.
     */
    private fun inverse(lines: FloatArray, type: Int, carried: Array<DoubleArray>): FloatArray {
        val spectrum = DoubleArray(576) { lines[it].toDouble() }
        if (type != 2) {
            for (band in 0 until 31) {
                val edge = band * 18 + 18
                for (i in 0 until 8) {
                    val cs = 1 / sqrt(1 + butterfly[i] * butterfly[i])
                    val ca = butterfly[i] * cs
                    val below = spectrum[edge - 1 - i]
                    val above = spectrum[edge + i]
                    spectrum[edge - 1 - i] = below * cs - above * ca
                    spectrum[edge + i] = above * cs + below * ca
                }
            }
        }
        val granule = FloatArray(576)
        val out = DoubleArray(36)
        for (band in 0 until 32) {
            out.fill(0.0)
            if (type == 2) {
                for (w in 0 until 3) {
                    for (p in 0 until 12) {
                        var sum = 0.0
                        for (k in 0 until 6) sum += spectrum[band * 18 + 3 * k + w] * cos(PI / 24 * (2 * p + 7) * (2 * k + 1))
                        out[6 * w + 6 + p] += sum * sin(PI / 12 * (p + 0.5))
                    }
                }
            } else {
                for (p in 0 until 36) {
                    var sum = 0.0
                    for (k in 0 until 18) sum += spectrum[band * 18 + k] * cos(PI / 72 * (2 * p + 19) * (2 * k + 1))
                    out[p] = sum * window(type, p)
                }
            }
            for (slot in 0 until 18) {
                granule[band * 18 + slot] = (out[slot] + carried[band][slot]).toFloat()
                carried[band][slot] = out[18 + slot]
            }
        }
        return granule
    }

    @Test fun whateverWindowsFollowOneAnotherTheTransformCanBeUndone() {
        val dice = Dice(17)
        val analysis = Mp3Analysis()
        repeat(6) { round ->
            val wants = List(24) { dice.next() < 0.1 + 0.15 * round }
            val types = windows(wants)
            val granules = List(25) { FloatArray(576) { dice.around().toFloat() } }
            val carried = Array(32) { DoubleArray(18) }
            val lines = FloatArray(576)
            var before = FloatArray(576)
            for (block in types.indices) {
                analysis.transform(before, granules[block], types[block], lines)
                val back = inverse(lines, types[block], carried)
                // A block gives back the granule before it: its own second half waits for the next block.
                var worst = 0f
                for (i in 0 until 576) worst = maxOf(worst, kotlin.math.abs(back[i] - before[i]))
                assertTrue("round $round, block $block of $types: off by $worst", worst < 2e-4f)
                before = granules[block]
            }
        }
    }

    // ---- what the encoder writes

    private fun encode(samples: ShortArray, rate: Int, channels: Int, kbps: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val encoder = Mp3Encoder(rate, channels, kbps)
        val frames = samples.size / channels
        var done = 0
        while (done < frames) {
            val now = minOf(777, frames - done)
            encoder.encode(samples.copyOfRange(done * channels, (done + now) * channels), now) { bytes, count -> out.write(bytes, 0, count) }
            done += now
        }
        encoder.finish { bytes, count -> out.write(bytes, 0, count) }
        return out.toByteArray()
    }

    /** A quiet tone, and from [at] on a burst of noise that dies away; the right side has it a little later and lower. */
    private fun burst(rate: Int, channels: Int, seconds: Double, vararg at: Int): ShortArray {
        val dice = Dice(29)
        val frames = (rate * seconds).toInt()
        val mono = DoubleArray(frames) { 60 * sin(2 * PI * 1_000 * it / rate) }
        // Noise with most of itself below a quarter of the sample rate, as struck things have it.
        val raw = DoubleArray(frames + 3) { dice.around() }
        for (place in at) {
            for (i in place until minOf(frames, place + rate / 20)) mono[i] += 14_000 * (raw[i] + raw[i + 1] + raw[i + 2] + raw[i + 3]) / 2 * Math.exp(-(i - place) / (rate / 400.0))
        }
        return ShortArray(frames * channels) { index ->
            val frame = index / channels
            if (index % channels == 0) mono[frame].toInt().toShort() else (0.6 * mono[maxOf(0, frame - 300)]).toInt().toShort()
        }
    }

    @Test fun aSharpStartIsWrittenWithShortWindowsAndASteadySoundWithout() {
        val rate = 44_100
        val at = 20_000
        val frames = Mp3TestReader(encode(burst(rate, 2, 1.0, at), rate, 2, 192)).frames()
        for (channel in 0 until 2) {
            val types = frames.flatMap { frame -> frame.granules.map { it[channel].blockType } }
            val place = at + if (channel == 1) 300 else 0
            // The block written as granule g is the sound of granules g - 1 and g, 528 samples late through the filters.
            val expected = (place + 528) / 576
            // The quiet tone out of nothing at the file's very beginning is a start too; the burst's is looked at here.
            val shorts = types.indices.filter { types[it] == short && it > 3 }
            assertTrue("channel $channel: short windows at $shorts, the start is in granule $expected", shorts.isNotEmpty() && shorts.all { it in expected - 1..expected + 2 })
            assertEquals("channel $channel: $types", start, types[shorts.first() - 1])
            assertEquals("channel $channel: $types", stop, types[shorts.last() + 1])
            assertTrue("channel $channel: $types", types.indices.all { types[it] == long || it <= 4 || it in shorts.first() - 1..shorts.last() + 1 })
        }
        // Each side is given its own windows: the right one's start is 300 samples later.
        val steady = ShortArray(rate * 2) { (8_000 * sin(2 * PI * 440 * (it / 2) / rate) + 3_000 * sin(2 * PI * 3_100 * (it / 2) / rate)).toInt().toShort() }
        // (After its own beginning, that is: a sound that is there at once has started sharply.)
        assertTrue(Mp3TestReader(encode(steady, rate, 2, 128)).frames().drop(2).all { frame -> frame.granules.all { side -> side.all { it.blockType == long } } })
    }

    @Test fun whatIsWrittenInShortWindowsIsTheSoundToo() {
        val rate = 48_000
        for ((kbps, wanted, wantedInShort) in listOf(Triple(128, 30.0, 22.0), Triple(320, 40.0, 26.0))) {
            val pcm = burst(rate, 1, 1.5, 9_000, 30_011, 30_011 + 2_900, 51_234)
            val frames = Mp3TestReader(encode(pcm, rate, 1, kbps)).frames()
            val analysis = Mp3Analysis()
            val input = FloatArray(576)
            val carried = Array(32) { DoubleArray(18) }
            var before = FloatArray(576)
            var signal = 0.0
            var noise = 0.0
            var signalInShort = 0.0
            var noiseInShort = 0.0
            var granule = 0
            var shorts = 0
            for (frame in frames) {
                for (side in frame.granules) {
                    for (i in 0 until 576) {
                        val at = granule * 576 + i
                        input[i] = if (at < pcm.size) pcm[at] / 32_768f else 0f
                    }
                    val bands = FloatArray(576)
                    analysis.filter(input, bands)
                    val back = inverse(side[0].spectrum(), side[0].blockType, carried)
                    val isShort = side[0].blockType == short
                    if (isShort) shorts++
                    // The bands below 19.5 kHz: above 20 kHz nothing is said at these rates, and that is not what is measured here.
                    for (i in 0 until 26 * 18) {
                        val s = before[i].toDouble() * before[i]
                        val n = (before[i] - back[i]).toDouble() * (before[i] - back[i])
                        signal += s
                        noise += n
                        if (isShort) {
                            signalInShort += s
                            noiseInShort += n
                        }
                    }
                    before = bands
                    granule++
                }
            }
            assertTrue("$shorts granules with short windows", shorts >= 4)
            val ratio = 10 * log10(signal / noise)
            val inShort = 10 * log10(signalInShort / noiseInShort)
            assertTrue("At $kbps kbit/s what was written is $ratio dB above its error, in the short windows $inShort", ratio > wanted && inShort > wantedInShort)
        }
    }

    @Test fun beforeASharpStartTheErrorStaysNearTheStart() {
        // Silence, then a burst. With one long window the error of the block lies over all of it,
        // also over the silence before the burst; with short ones it stays within a few
        // milliseconds of the start.
        val rate = 44_100
        // Starts late, in the middle and early in a granule: late is where a long window is at its worst.
        val figures = listOf(40, 64, 96).map { kbps ->
            kbps to listOf(20_384, 20_192, 20_000, 23_456).minOf { at ->
                val pcm = burst(rate, 1, 1.0, at)
                for (i in 0 until at) pcm[i] = 0
                underTheStart(pcm, rate, at, kbps, from = 60, to = 13)
            }
        }
        // With long windows only these were 41, 47 and 51 dB.
        for ((kbps, under) in figures) assertTrue("At $kbps kbit/s. What is written before the start is under the start by: $figures", under > 80)
    }

    @Test fun aQuietSoundBeforeASharpStartIsNotSaidAsCoarselyAsTheStart() {
        // A quiet tone, then a burst a thousand times as strong. The windows before the burst hold
        // only the tone; said with the burst's step it would be lost in an error as large as itself
        // or larger, for up to thirteen thousandths of a second before the burst.
        val rate = 44_100
        val figures = listOf(96, 128, 192).map { kbps ->
            kbps to (0 until 12).minOf { place ->
                val at = 20_000 + place * 96
                underTheStart(burst(rate, 1, 1.0, at), rate, at, kbps, from = 36, to = 2)
            }
        }
        // Said with the burst's step these were 62, 63 and 63 dB: the tone lost for as long as its window is.
        for ((kbps, under) in figures) assertTrue("At $kbps kbit/s. The error before the start is under the start by: $figures", under > 67)
    }

    /**
     * How far under a burst that begins at sample [at] the error of what was written is, in the
     * stretch from [from] to [to] samples of the filter bank (32 samples of sound each) before the burst.
     */
    private fun underTheStart(pcm: ShortArray, rate: Int, at: Int, kbps: Int, from: Int, to: Int): Double {
        val frames = Mp3TestReader(encode(pcm, rate, 1, kbps)).frames()
        val analysis = Mp3Analysis()
        val input = FloatArray(576)
        val carried = Array(32) { DoubleArray(18) }
        val back = ArrayList<FloatArray>()
        val truth = ArrayList<FloatArray>()
        var granule = 0
        for (frame in frames) {
            for (side in frame.granules) {
                for (i in 0 until 576) input[i] = pcm.getOrElse(granule * 576 + i) { 0 } / 32_768f
                val bands = FloatArray(576)
                analysis.filter(input, bands)
                truth += bands
                back += inverse(side[0].spectrum(), side[0].blockType, carried)
                granule++
            }
        }
        // back[g + 1] is the sound of granule g. The start reaches the filter bank's samples from
        // slot (at + 256 - 240) / 32 on, as the filters begin to answer it.
        val firstSlot = (at + 16) / 32
        var early = 0.0
        var count = 0
        for (slot in firstSlot - from until firstSlot - to) {
            for (band in 0 until 32) {
                val off = back[slot / 18 + 1][band * 18 + slot % 18].toDouble() - truth[slot / 18][band * 18 + slot % 18]
                early += off * off
                count++
            }
        }
        var burst = 0.0
        for (slot in firstSlot + 8 until firstSlot + 14) {
            val heard = truth[slot / 18]
            for (band in 0 until 32) burst += heard[band * 18 + slot % 18].toDouble() * heard[band * 18 + slot % 18]
        }
        return 10 * log10((burst / (6 * 32)) / maxOf(early / count, 1e-30))
    }
}
