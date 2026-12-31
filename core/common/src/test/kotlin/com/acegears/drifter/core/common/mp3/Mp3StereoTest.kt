package com.acegears.drifter.core.common.mp3

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two channels that are much alike are said as their sum and their difference, frame by frame,
 * where that takes fewer bits; what a decoder makes of either kind of frame is set against the
 * encoder's own analysis of each side.
 */
class Mp3StereoTest {
    /** A sequence of numbers that looks random and is the same every time, between -1 and 1. */
    private class Dice(private var state: Long) {
        fun around(): Double {
            state = state * 6_364_136_223_846_793_005L + 1_442_695_040_888_963_407L
            return ((state ushr 11) and 0xFFFFFFFFFFL).toDouble() / 0x10000000000L.toDouble() * 2 - 1
        }
    }

    private val rate = 44_100

    /**
     * Tones with a little noise: something with enough in it to need all the bits of a frame.
     * Another [seed] is other noise, another [pitch] other tones.
     */
    private fun busy(seed: Long, samples: Int, pitch: Double = 1.0): DoubleArray {
        val dice = Dice(seed)
        return DoubleArray(samples) { i ->
            val t = i.toDouble() / rate * pitch
            5_000 * sin(2 * PI * 330 * t) + 3_000 * sin(2 * PI * 1_870 * t) + 2_000 * sin(2 * PI * 5_210 * t) + 1_200 * sin(2 * PI * 9_100 * t) + 1_500 * dice.around()
        }
    }

    private fun interleave(left: DoubleArray, right: DoubleArray) = ShortArray(left.size * 2) { (if (it % 2 == 0) left[it / 2] else right[it / 2]).toInt().toShort() }

    private fun frames(pcm: ShortArray, kbps: Int): List<Mp3TestReader.Frame> {
        val out = java.io.ByteArrayOutputStream()
        val encoder = Mp3Encoder(rate, 2, kbps)
        encoder.encode(pcm, pcm.size / 2) { bytes, count -> out.write(bytes, 0, count) }
        encoder.finish { bytes, count -> out.write(bytes, 0, count) }
        return Mp3TestReader(out.toByteArray()).frames()
    }

    /**
     * How far above its error what was written is, in dB, for each side, over the granules with
     * long windows and below 15 kHz (above 16 kHz nothing is said at 128 kbit/s, and that is not
     * what is measured here).
     */
    private fun exactness(pcm: ShortArray, frames: List<Mp3TestReader.Frame>): DoubleArray {
        val result = DoubleArray(2)
        for (side in 0 until 2) {
            val analysis = Mp3Analysis()
            val input = FloatArray(576)
            val spectrum = FloatArray(576)
            var signal = 0.0
            var noise = 0.0
            var granule = 0
            for (frame in frames) {
                for (index in frame.granules.indices) {
                    for (i in 0 until 576) input[i] = pcm.getOrElse((granule * 576 + i) * 2 + side) { 0 } / 32_768f
                    analysis.granule(input, spectrum)
                    granule++
                    if (frame.granules[index].any { it.blockType != 0 }) continue
                    val read = frame.side(index, side)
                    for (i in 0 until 390) {
                        signal += spectrum[i].toDouble() * spectrum[i]
                        noise += (spectrum[i] - read[i]).toDouble() * (spectrum[i] - read[i])
                    }
                }
            }
            result[side] = 10 * log10(signal / maxOf(noise, 1e-30))
        }
        return result
    }

    @Test fun aSoundAlikeOnBothSidesIsSaidAsSumAndDifference() {
        val sound = busy(1, rate * 2)
        val pcm = interleave(sound, sound)
        val frames = frames(pcm, 128)
        val exact = exactness(pcm, frames)
        // Said side by side, each side had half the bits and was 21 dB above its error.
        assertTrue("left ${exact[0]} dB above its error, right ${exact[1]}", exact[0] > 27 && exact[1] > 27)
        val settled = frames.drop(2)
        assertTrue("${settled.count { it.midSide }} of ${settled.size} frames as sum and difference", settled.all { it.midSide })
        // The difference of two sides that are the same is nothing, and nothing costs no bits.
        assertEquals(0, settled.sumOf { frame -> frame.granules.sumOf { it[1].partLength } })
    }

    @Test fun sidesWithLittleInCommonStaySides() {
        val left = busy(2, rate)
        val right = busy(3, rate, pitch = 1.37)
        val apart = frames(interleave(left, right), 128)
        assertTrue("${apart.count { it.midSide }} of ${apart.size} frames as sum and difference", apart.count { it.midSide } <= apart.size / 10)
        // A sound on one side only: sum and difference would both be all of it.
        val oneSided = frames(interleave(left, DoubleArray(rate)), 128)
        assertTrue(oneSided.none { it.midSide })
        // Two sides of nothing are left as they are.
        assertTrue(frames(ShortArray(rate), 128).none { it.midSide })
    }

    @Test fun whicheverWayAFrameIsSaidWhatIsWrittenIsTheSound() {
        // A second alike on both sides, then a second in which the right side goes its own way.
        val left = busy(4, rate * 2)
        val other = busy(5, rate * 2, pitch = 0.81)
        val right = DoubleArray(rate * 2) { if (it < rate) 0.8 * left[it] + 0.02 * other[it] else 0.9 * other[it] }
        val pcm = interleave(left, right)
        for ((kbps, wanted) in listOf(128 to 21.0, 320 to 31.0)) {
            val frames = frames(pcm, kbps)
            val first = frames.take(rate / 1152 - 1).drop(2)
            val second = frames.drop(rate / 1152 + 2).take(rate / 1152 - 4)
            assertTrue("$kbps: ${first.count { it.midSide }} of ${first.size} alike frames as sum and difference", first.count { it.midSide } >= first.size * 9 / 10)
            assertTrue("$kbps: ${second.count { it.midSide }} of ${second.size} unlike frames as sum and difference", second.count { it.midSide } <= second.size / 10)
            assertTrue(frames.all { frame -> frame.granules.all { side -> side.all { it.partLength <= 4095 } } })
            val exact = exactness(pcm, frames)
            assertTrue("At $kbps kbit/s the left is ${exact[0]} dB above its error and the right ${exact[1]}", exact[0] > wanted && exact[1] > wanted)
        }
    }

    @Test fun aFrameWhoseSidesHaveDifferentWindowsStaysSides() {
        // The same on both sides, but a burst on the left only: there the left gets short windows
        // and the right does not, and lines of different windows cannot be added.
        val sound = busy(6, rate * 2).also { for (i in it.indices) it[i] *= 0.3 }
        val dice = Dice(7)
        val left = sound.copyOf()
        for (i in 30_000 until 30_000 + 2_000) left[i] += 14_000 * dice.around() * Math.exp(-(i - 30_000) / 110.0)
        val frames = frames(interleave(left, sound), 192)
        val unlike = frames.filter { frame -> frame.granules.any { it[0].blockType != it[1].blockType } }
        assertTrue("frames whose sides have different windows: ${unlike.size}", unlike.isNotEmpty())
        assertTrue(unlike.none { it.midSide })
        // Around it the sound is as alike as before, and said so.
        assertTrue(frames.drop(2).count { it.midSide } >= frames.size * 8 / 10)
        // A burst on both sides alike is said as a sum with short windows.
        for (i in 30_000 until 30_000 + 2_000) sound[i] = left[i]
        val both = frames(interleave(sound, sound), 192)
        assertTrue(both.any { frame -> frame.midSide && frame.granules.any { it[0].blockType == 2 && it[1].blockType == 2 } })
    }

    @Test fun everyFrameOfATwoChannelFileSaysItsSidesMayBeJoined() {
        // One heading for the whole file, whichever way its frames are said: players look at a file's first frames to say what it is.
        val sound = busy(8, rate)
        val unlike = busy(9, rate, pitch = 1.21)
        val changing = DoubleArray(rate) { if (it < rate / 2) sound[it] else unlike[it] }
        assertTrue(frames(interleave(sound, changing), 128).all { it.mode == 1 && it.channels == 2 })
        val out = java.io.ByteArrayOutputStream()
        val one = Mp3Encoder(rate, 1, 128)
        one.encode(ShortArray(rate) { sound[it].toInt().toShort() }, rate) { bytes, count -> out.write(bytes, 0, count) }
        one.finish { bytes, count -> out.write(bytes, 0, count) }
        assertTrue(Mp3TestReader(out.toByteArray()).frames().all { it.mode == 3 && it.channels == 1 && !it.midSide })
    }
}
