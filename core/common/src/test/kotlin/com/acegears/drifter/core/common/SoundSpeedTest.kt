package com.acegears.drifter.core.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 44_100

/** A steady tone, mono or the same in both channels. */
private fun tone(hertz: Double, frames: Int, channels: Int = 1, level: Double = 12_000.0): ShortArray {
    val samples = ShortArray(frames * channels)
    for (frame in 0 until frames) {
        val value = (sin(2 * PI * hertz * frame / RATE) * level).toInt().toShort()
        for (channel in 0 until channels) samples[frame * channels + channel] = value
    }
    return samples
}

private class ArraySource(private val samples: ShortArray, override val channels: Int) : PcmSource {
    override val frames: Long get() = (samples.size / channels).toLong()

    override fun read(frame: Long, count: Int, into: ShortArray) {
        for (i in 0 until count * channels) {
            val index = frame * channels + i
            into[i] = if (index in 0 until samples.size) samples[index.toInt()] else 0
        }
    }
}

/** The pitch of the first channel between two frames, from how often it crosses zero going up. */
private fun hertz(samples: ShortArray, channels: Int, from: Int, to: Int): Double {
    var crossings = 0
    for (frame in from + 1 until to) {
        if (samples[(frame - 1) * channels] < 0 && samples[frame * channels] >= 0) crossings++
    }
    return crossings.toDouble() * RATE / (to - from)
}

private fun loudness(samples: ShortArray, channels: Int, from: Int, to: Int): Double {
    var sum = 0.0
    for (frame in from until to) sum += samples[frame * channels].toDouble() * samples[frame * channels]
    return sqrt(sum / (to - from))
}

private fun whole(renderer: SpeedRenderer): ShortArray {
    val out = ShortArray((renderer.frames * renderer.channels).toInt())
    val got = renderer.render(0, renderer.frames.toInt(), out)
    assertEquals(renderer.frames.toInt(), got)
    return out
}

class SoundSpeedRulesTest {
    @Test fun tempoAndPitchAreHeldInTheirRanges() {
        assertEquals(SoundSpeed(2f, 12f), SoundSpeed.sanitize(SoundSpeed(9f, 40f)))
        assertEquals(SoundSpeed(0.5f, -12f), SoundSpeed.sanitize(SoundSpeed(0f, -40f)))
        assertEquals(SoundSpeed.PLAIN, SoundSpeed.sanitize(SoundSpeed(Float.NaN, Float.NaN)))
        assertTrue(SoundSpeed.PLAIN.isPlain)
        assertTrue(!SoundSpeed(1f, 1f).isPlain)
    }

    @Test fun anOctaveIsTwiceThePitch() {
        assertEquals(2.0, SoundSpeed(1f, 12f).pitchRatio, 1e-9)
        assertEquals(0.5, SoundSpeed(1f, -12f).pitchRatio, 1e-9)
        assertEquals(1.0, SoundSpeed.PLAIN.pitchRatio, 1e-9)
    }

    @Test fun aFasterSoundIsShorter() {
        assertEquals(22_050L, SoundSpeed(2f, 0f).outputFrames(44_100))
        assertEquals(88_200L, SoundSpeed(0.5f, 0f).outputFrames(44_100))
        // Pitch alone does not change the length.
        assertEquals(44_100L, SoundSpeed(1f, 7f).outputFrames(44_100))
        // A place in the result is a place in the sound, and back.
        assertEquals(20_000L, SoundSpeed(2f, 0f).toSource(10_000))
        assertEquals(10_000L, SoundSpeed(2f, 0f).toOutput(20_000))
    }
}

class SpeedRendererTest {
    private val twoSeconds = RATE * 2

    @Test fun aPlainSpeedGivesTheSoundBackUntouched() {
        val samples = tone(440.0, RATE)
        val renderer = SpeedRenderer(ArraySource(samples, 1), SoundSpeed.PLAIN, RATE)
        assertEquals(RATE.toLong(), renderer.frames)
        assertArrayEquals(samples, whole(renderer))
    }

    @Test fun twiceTheTempoIsHalfTheLengthAtTheSamePitch() {
        val out = whole(SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), SoundSpeed(2f, 0f), RATE))
        assertEquals(RATE, out.size)
        assertEquals(440.0, hertz(out, 1, 4_000, RATE - 4_000), 6.0)
    }

    @Test fun halfTheTempoIsTwiceTheLengthAtTheSamePitch() {
        val out = whole(SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), SoundSpeed(0.5f, 0f), RATE))
        assertEquals(twoSeconds * 2, out.size)
        assertEquals(440.0, hertz(out, 1, 4_000, twoSeconds * 2 - 4_000), 6.0)
    }

    @Test fun anOctaveUpIsTwiceThePitchAtTheSameLength() {
        val out = whole(SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), SoundSpeed(1f, 12f), RATE))
        assertEquals(twoSeconds, out.size)
        assertEquals(880.0, hertz(out, 1, 4_000, twoSeconds - 4_000), 12.0)
    }

    @Test fun aFifthDownAndFasterAtOnce() {
        // Seven semitones down is a ratio of about 0.667; one and a half times the tempo.
        val out = whole(SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), SoundSpeed(1.5f, -7f), RATE))
        assertEquals(twoSeconds * 2 / 3, out.size)
        assertEquals(293.7, hertz(out, 1, 4_000, out.size - 4_000), 6.0)
    }

    @Test fun theLoudnessStaysEvenAllTheWayThrough() {
        // Overlapped pieces that do not line up cancel each other; that would show as dips.
        for (speed in listOf(SoundSpeed(2f, 0f), SoundSpeed(0.5f, 0f), SoundSpeed(1.3f, 0f), SoundSpeed(1f, 5f), SoundSpeed(0.8f, -3f))) {
            val out = whole(SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), speed, RATE))
            val expected = 12_000 / sqrt(2.0)
            var at = 4_000
            while (at + 882 < out.size - 4_000) {
                val level = loudness(out, 1, at, at + 882)
                assertTrue("$speed at frame $at: $level against $expected", abs(level - expected) < expected * 0.2)
                at += 882
            }
        }
    }

    @Test fun whatIsTooHighToBeHeardAfterRaisingThePitchIsRemovedNotFoldedBack() {
        // 15 kHz an octave up would be 30 kHz, which this sample rate cannot hold.
        val out = whole(SpeedRenderer(ArraySource(tone(15_000.0, RATE), 1), SoundSpeed(1f, 12f), RATE))
        assertTrue("left over: ${loudness(out, 1, 4_000, RATE - 4_000)}", loudness(out, 1, 4_000, RATE - 4_000) < 1_200)
    }

    @Test fun bothChannelsAreKeptApart() {
        // Left a tone, right silence: the right stays silent.
        val stereo = ShortArray(twoSeconds * 2)
        val left = tone(440.0, twoSeconds)
        for (frame in 0 until twoSeconds) stereo[frame * 2] = left[frame]
        val renderer = SpeedRenderer(ArraySource(stereo, 2), SoundSpeed(1.25f, 3f), RATE)
        val out = whole(renderer)
        assertEquals(2, renderer.channels)
        var rightPeak = 0
        for (frame in 0 until out.size / 2) rightPeak = maxOf(rightPeak, abs(out[frame * 2 + 1].toInt()))
        assertEquals(0, rightPeak)
        assertTrue(loudness(out, 2, 4_000, out.size / 2 - 4_000) > 6_000)
    }

    @Test fun renderingInPiecesGivesTheSameAsInOneGo() {
        val source = ArraySource(tone(440.0, twoSeconds), 1)
        val speed = SoundSpeed(1.4f, 2f)
        val inOne = whole(SpeedRenderer(source, speed, RATE))
        val pieces = SpeedRenderer(source, speed, RATE)
        val joined = ShortArray(inOne.size)
        val block = ShortArray(3_000)
        var at = 0
        while (at < joined.size) {
            val got = pieces.render(at.toLong(), minOf(3_000, joined.size - at), block)
            block.copyInto(joined, at, 0, got)
            at += got
        }
        assertArrayEquals(inOne, joined)
    }

    @Test fun startingInTheMiddleSoundsLikeTheMiddle() {
        // After a jump the pieces are lined up afresh, so the samples may differ, but not the sound.
        val renderer = SpeedRenderer(ArraySource(tone(440.0, twoSeconds), 1), SoundSpeed(2f, 0f), RATE)
        val part = ShortArray(20_000)
        assertEquals(20_000, renderer.render(15_000, 20_000, part))
        assertEquals(440.0, hertz(part, 1, 2_000, 18_000), 8.0)
        assertTrue(loudness(part, 1, 2_000, 18_000) > 6_500)
        // Past the end there is nothing.
        assertEquals(0, renderer.render(renderer.frames, 100, part))
    }
}

class EditSpeedTest {
    private val second = AudioEditor.initial(RATE, 1, RATE.toLong())

    @Test fun anEditCarriesItsSpeedThroughEveryOtherEdit() {
        val fast = AudioEditor.setSpeed(second, SoundSpeed(2f, 3f))
        assertEquals(SoundSpeed(2f, 3f), fast.speed)
        assertEquals(SoundSpeed(2f, 3f), AudioEditor.delete(fast, 0, 1_000).speed)
        assertEquals(SoundSpeed(2f, 3f), AudioEditor.reverse(fast, 0, 1_000).speed)
        // Out of range is brought in; no change gives the same edit back.
        assertEquals(SoundSpeed(2f, 12f), AudioEditor.setSpeed(second, SoundSpeed(7f, 30f)).speed)
        assertTrue(AudioEditor.setSpeed(second, SoundSpeed.PLAIN) === second)
    }

    @Test fun theResultsLengthFollowsTheTempoAndTheEditsOwnLengthDoesNot() {
        val fast = AudioEditor.setSpeed(second, SoundSpeed(2f, 0f))
        // Cutting and selecting go on in the sound's own frames.
        assertEquals(RATE.toLong(), fast.frames)
        assertEquals(1_000L, fast.durationMs)
        assertEquals(RATE / 2L, fast.outputFrames)
        assertEquals(500L, fast.outputDurationMs)
    }

    @Test fun aProjectIsAsLongAsWhatItWillExport() {
        val fast = AudioEditor.setSpeed(second, SoundSpeed(2f, 0f))
        val project = Project(
            id = "p",
            name = "Tone",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("s", "content://media/audio/1", "tone.wav", 1_000, 0, 1_000)),
            audio = AudioExportSettings(format = AudioFormat.WAV),
            audioEdit = fast,
        )
        assertEquals(500L, project.durationMs)
        // A WAV of the result: half the frames.
        assertEquals(RATE / 2 * 2L + Wav.HEADER_BYTES, ExportPlan.estimateBytes(project))
        val read = (ProjectCodec.decode(ProjectCodec.encode(project)) as ProjectDecodeResult.Ok).project
        assertEquals(project, read)
    }

    @Test fun anEditSavedBeforeSpeedExistedPlaysAsItIs() {
        val old = """{"format":2,"id":"p","name":"Old","kind":"AUDIO","created":1,"updated":2,
            "clips":[{"id":"s","uri":"content://media/audio/1","name":"a.wav","duration":1000,"start":0,"end":1000}],
            "audioEdit":{"rate":44100,"channels":1,"frames":44100,"segments":[[0,44100,false,1.0,1.0,false]]}}"""
        val read = (ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project
        assertEquals(SoundSpeed.PLAIN, read.audioEdit!!.speed)
    }

    @Test fun theEditedSoundIsRenderedAndThenSpedUp() {
        // The second half of a two-second tone, at twice the tempo: half a second of it.
        val samples = tone(440.0, RATE * 2)
        var edit = AudioEditor.initial(RATE, 1, RATE * 2L)
        edit = AudioEditor.delete(edit, 0, RATE.toLong())
        edit = AudioEditor.setSpeed(edit, SoundSpeed(2f, 0f))
        val output = EditOutput(edit, ArraySource(samples, 1))
        assertEquals(RATE / 2L, output.frames)
        val out = ShortArray(RATE / 2)
        assertEquals(RATE / 2, output.render(0, RATE / 2, out))
        assertEquals(440.0, hertz(out, 1, 3_000, RATE / 2 - 3_000), 8.0)
    }

    @Test fun anEditAtPlainSpeedIsRenderedExactlyAsBefore() {
        val samples = tone(440.0, RATE)
        val edit = AudioEditor.reverse(AudioEditor.initial(RATE, 1, RATE.toLong()), 0, 10_000)
        val plain = ShortArray(RATE)
        AudioRenderer(edit, ArraySource(samples, 1)).render(0, RATE, plain)
        val through = ShortArray(RATE)
        EditOutput(edit, ArraySource(samples, 1)).render(0, RATE, through)
        assertArrayEquals(plain, through)
    }
}
