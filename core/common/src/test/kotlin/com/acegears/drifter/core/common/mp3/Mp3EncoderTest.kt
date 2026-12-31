package com.acegears.drifter.core.common.mp3

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3EncoderTest {
    private fun tone(frames: Int, rate: Int, channels: Int, hertz: Double, height: Double = 12_000.0): ShortArray {
        val samples = ShortArray(frames * channels)
        for (frame in 0 until frames) {
            val value = sin(2 * PI * hertz * frame / rate) * height
            for (channel in 0 until channels) samples[frame * channels + channel] = (value / (channel + 1)).toInt().toShort()
        }
        return samples
    }

    private fun encode(samples: ShortArray, rate: Int, channels: Int, kbps: Int, chunk: Int = 1000): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val encoder = Mp3Encoder(rate, channels, kbps)
        val frames = samples.size / channels
        var done = 0
        // Handed over in pieces that do not line up with the format's frames.
        while (done < frames) {
            val now = minOf(chunk, frames - done)
            encoder.encode(samples.copyOfRange(done * channels, (done + now) * channels), now) { bytes, count -> out.write(bytes, 0, count) }
            done += now
        }
        encoder.finish { bytes, count -> out.write(bytes, 0, count) }
        return out.toByteArray()
    }

    @Test fun theTablesAreWholePrefixCodes() {
        for (table in intArrayOf(1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 13, 15, 16, 24)) {
            val codes = Mp3Huffman.codes(table)
            assertEquals("table $table", Mp3Huffman.dimension(table) * Mp3Huffman.dimension(table), codes.size)
            // Kraft's sum is exactly one for a code that wastes nothing and collides nowhere.
            var sum = 0.0
            for (entry in codes) sum += 1.0 / (1L shl (entry and 31))
            assertEquals("table $table", 1.0, sum, 1e-12)
            assertEquals("table $table", codes.size, codes.toSet().size)
        }
        // The first table as the standard prints it: 1, 001, 01, 000.
        assertEquals(listOf(33, 35, 34, 3), Mp3Tables.CODES_1.toList())
        // The second table of fours is four plain bits, upside down.
        for (value in 0 until 16) assertEquals(((15 - value) shl 5) or 4, Mp3Tables.CODES_33[value])
        assertEquals(1.0, Mp3Tables.CODES_32.sumOf { 1.0 / (1L shl (it and 31)) }, 1e-12)
        // Tables that share their codes and differ in how many extra bits a large value gets.
        assertEquals(listOf(1, 2, 3, 4, 6, 8, 10, 13), (16..23).map { Mp3Huffman.linbits(it) })
        assertEquals(listOf(4, 5, 6, 7, 8, 9, 11, 13), (24..31).map { Mp3Huffman.linbits(it) })
        assertEquals(0, Mp3Huffman.linbits(15))
    }

    @Test fun theWindowIsTheStandards() {
        assertEquals(512, Mp3Tables.WINDOW.size)
        assertEquals(1.144989014f, Mp3Tables.WINDOW[256], 1e-6f)
        assertEquals(0f, Mp3Tables.WINDOW[0], 0f)
        for (i in 1 until 256) assertEquals("point $i", abs(Mp3Tables.WINDOW[i]), abs(Mp3Tables.WINDOW[512 - i]), 1e-9f)
    }

    @Test fun whatCannotBeMadeIsRefusedInWords() {
        assertNull(Mp3Encoder.refusal(44_100, 2, 192))
        assertNull(Mp3Encoder.refusal(48_000, 1, 320))
        assertNull(Mp3Encoder.refusal(32_000, 2, 128))
        assertEquals("MP3 files can be made from sound at 32, 44.1 or 48 kHz. This sound is at 22.05 kHz.", Mp3Encoder.refusal(22_050, 2, 192))
        assertEquals("MP3 files hold one or two channels. This sound has 6.", Mp3Encoder.refusal(44_100, 6, 192))
        assertNotNull(Mp3Encoder.refusal(44_100, 2, 200))
        assertEquals(listOf(128, 160, 192, 224, 256, 320), Mp3Encoder.OFFERED_KBPS.toList())
    }

    @Test fun aFileIsWholeFramesOfTheStatedRate() {
        val rate = 44_100
        val bytes = encode(tone(rate * 2, rate, 2, 440.0), rate, 2, 128)
        val frames = Mp3TestReader(bytes).frames()
        // Two seconds and what a decoder is late by, in frames of 1152 samples.
        assertEquals((rate * 2 + Mp3Encoder.DELAY + 1151) / 1152, frames.size)
        for (frame in frames) {
            assertEquals(128, frame.bitrateKbps)
            assertEquals(rate, frame.sampleRate)
            assertEquals(2, frame.channels)
            assertEquals(0, frame.mainDataBegin)
            assertEquals(if (frame.padded) 418 else 417, frame.length)
        }
        // At 44.1 kHz a frame is 417.96 bytes: padding makes the whole file come out at the rate.
        val exact = frames.size * 144_000.0 * 128 / rate
        assertTrue("${bytes.size} bytes for $exact", abs(bytes.size - exact) < 1.0)
        // At 48 kHz every frame is the same length and none is padded.
        val even = Mp3TestReader(encode(tone(48_000, 48_000, 1, 440.0), 48_000, 1, 192)).frames()
        assertTrue(even.all { it.length == 576 && !it.padded && it.channels == 1 })
    }

    @Test fun whatIsWrittenIsWhatTheSoundHoldsWithinTheStepChosen() {
        val rate = 44_100
        for ((kbps, wanted) in listOf(128 to 25.0, 320 to 45.0)) {
            val pcm = ShortArray(rate * 2) { i ->
                // Three tones and a little noise, the same on both sides.
                val t = (i / 2).toDouble() / rate
                (6_000 * sin(2 * PI * 440 * t) + 3_000 * sin(2 * PI * 1_870 * t) + 1_500 * sin(2 * PI * 7_300 * t) + ((i / 2 * 7_919) % 201 - 100)).toInt().toShort()
            }
            val frames = Mp3TestReader(encode(pcm, rate, 2, kbps)).frames()
            // The same sound through the encoder's own analysis, granule by granule.
            val analysis = Mp3Analysis()
            val input = FloatArray(576)
            val spectrum = FloatArray(576)
            var signal = 0.0
            var noise = 0.0
            var granule = 0
            for (frame in frames.take(30)) {
                for (side in frame.granules) {
                    for (i in 0 until 576) {
                        val at = (granule * 576 + i) * 2
                        input[i] = if (at < pcm.size) pcm[at] / 32_768f else 0f
                    }
                    analysis.granule(input, spectrum)
                    val read = side[0].spectrum()
                    assertTrue(side[0].partLength <= 4095)
                    for (i in 0 until 576) {
                        signal += spectrum[i].toDouble() * spectrum[i]
                        noise += (spectrum[i] - read[i]).toDouble() * (spectrum[i] - read[i])
                    }
                    granule++
                }
            }
            val ratio = 10 * log10(signal / noise)
            assertTrue("At $kbps kbit/s what was written is $ratio dB above its error", ratio > wanted)
        }
    }

    @Test fun aToneLandsWhereItsPitchIs() {
        val rate = 48_000
        val analysis = Mp3Analysis()
        val input = FloatArray(576)
        val spectrum = FloatArray(576)
        var loudest = 0
        // 576 lines over 24 kHz: 3 kHz is line 72. The third granule is past the filters' run-in.
        for (granule in 0 until 3) {
            for (i in 0 until 576) input[i] = (0.5 * sin(2 * PI * 3_000.0 * (granule * 576 + i) / rate)).toFloat()
            analysis.granule(input, spectrum)
            loudest = spectrum.indices.maxByOrNull { abs(spectrum[it]) }!!
        }
        assertTrue("The loudest line is $loudest", abs(loudest - 72) <= 1)
        // And nearly all of it is there and next to it.
        val all = spectrum.sumOf { it.toDouble() * it }
        val near = (68..76).sumOf { spectrum[it].toDouble() * spectrum[it] }
        assertTrue(near / all > 0.99)
    }

    @Test fun silenceIsFramesOfNothingAndTheBitsAreMsbFirst() {
        val frames = Mp3TestReader(encode(ShortArray(48_000), 48_000, 1, 128)).frames()
        assertTrue(frames.all { frame -> frame.granules.all { it[0].partLength == 0 && it[0].bigValues == 0 } })
        val writer = Mp3BitWriter(4)
        writer.put(0b101, 3)
        writer.put(0x7FF, 11)
        writer.put(1, 2)
        assertEquals(16, writer.bitCount)
        assertEquals(listOf(0xBF.toByte(), 0xFD.toByte()), writer.bytes.take(2))
    }

    @Test fun theBitsOfAFrameGoWhereTheSoundIs() {
        // A busy, loud left side and a faint tone on the right: one step for the whole frame says
        // both equally exactly, which gives the left most of the bits.
        val rate = 44_100
        val pcm = ShortArray(rate * 2)
        for (frame in 0 until rate) {
            val t = frame.toDouble() / rate
            pcm[frame * 2] = (7_000 * sin(2 * PI * 330 * t) + 5_000 * sin(2 * PI * 2_210 * t) + 3_000 * sin(2 * PI * 9_100 * t) + (frame * 7_919 % 4_001 - 2_000)).toInt().toShort()
            pcm[frame * 2 + 1] = (300 * sin(2 * PI * 500 * t)).toInt().toShort()
        }
        val frames = Mp3TestReader(encode(pcm, rate, 2, 128)).frames()
        for (frame in frames.drop(2).take(30)) {
            val all = frame.granules.flatten()
            val gains = all.map { it.globalGain }
            assertTrue("steps $gains", gains.maxOrNull()!! - gains.minOrNull()!! <= 1)
            val room = (frame.length - 4 - 32) * 8
            val used = all.sumOf { it.partLength }
            assertTrue("$used of $room bits", used <= room)
            // Nearly all of the frame is used: no more is left over than the next finer step would cost.
            assertTrue("$used of $room bits", used > room * 8 / 10)
            val left = frame.granules.sumOf { it[0].partLength }
            val right = frame.granules.sumOf { it[1].partLength }
            assertTrue("left $left, right $right", left > right * 3)
        }
    }

    @Test fun theLoudestSoundThereIsStillFits() {
        // A square wave at full scale on both sides, at the smallest rate offered: the quantiser must
        // find a step that fits, and every value must be one the tables can say.
        val rate = 32_000
        val pcm = ShortArray(rate * 2) { i -> if ((i / 2 / 40) % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val frames = Mp3TestReader(encode(pcm, rate, 2, 128)).frames()
        for (frame in frames) {
            assertTrue(frame.granules.flatten().sumOf { it.partLength } <= (frame.length - 4 - 32) * 8)
            for (granule in frame.granules) for (side in granule) {
                assertTrue(side.partLength <= 4095)
                assertTrue(side.values.all { abs(it) <= 8191 + 15 })
            }
        }
    }
}
