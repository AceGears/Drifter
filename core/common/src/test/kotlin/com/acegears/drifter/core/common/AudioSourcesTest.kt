package com.acegears.drifter.core.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Held(private val samples: ShortArray, override val channels: Int = 1) : PcmSource {
    override val frames: Long get() = (samples.size / channels).toLong()

    // As a file's reader does: a start outside the sound is moved inside it, not read as silence.
    override fun read(frame: Long, count: Int, into: ShortArray) {
        val first = frame.coerceIn(0, frames)
        for (i in 0 until count * channels) {
            val index = first * channels + i
            into[i] = if (index < samples.size) samples[index.toInt()] else 0
        }
    }
}

private fun tone(hertz: Double, rate: Int, frames: Int, level: Double = 8_000.0) =
    ShortArray(frames) { (sin(2 * PI * hertz * it / rate) * level).toInt().toShort() }

private fun all(source: PcmSource): ShortArray = ShortArray((source.frames * source.channels).toInt()).also { source.read(0, source.frames.toInt(), it) }

/** The pitch of a plain tone, from how often it crosses upwards through nothing; the ends are left out. */
private fun pitch(sound: ShortArray, rate: Int): Double {
    val from = sound.size / 8
    val to = sound.size - sound.size / 8
    var crossings = 0
    for (i in from + 1 until to) if (sound[i - 1] < 0 && sound[i] >= 0) crossings++
    return crossings * rate.toDouble() / (to - from)
}

private fun loudness(sound: ShortArray): Double {
    val from = sound.size / 4
    val to = sound.size * 3 / 4
    var sum = 0.0
    for (i in from until to) sum += sound[i].toDouble() * sound[i]
    return sqrt(sum / (to - from))
}

class AudioSourcesTest {
    private val first = AudioPart("content://media/audio/1", "one.wav", 8_000, 1, 1_000)
    private val second = AudioPart("content://media/audio/2", "two.wav", 8_000, 1, 600)

    private fun project(edit: AudioEdit) = Project(
        id = "p",
        name = "Joined",
        kind = ProjectKind.AUDIO,
        createdAtMs = 0,
        updatedAtMs = 0,
        clips = listOf(Clip("s", first.uri, first.name, 125, 0, 125)),
        audio = AudioExportSettings(format = AudioFormat.WAV),
        audioEdit = edit,
    )

    @Test fun aPartKnowsItsLengthAtAnotherRate() {
        assertEquals(1_000L, first.framesAt(8_000))
        assertEquals(44_100L, AudioPart("u", "n", 48_000, 2, 48_000).framesAt(44_100))
        assertEquals(2_000L, first.framesAt(16_000))
        // To the nearest frame.
        assertEquals(3L, AudioPart("u", "n", 3, 1, 4).framesAt(2))
    }

    @Test fun aSoundsFormatIsSaidInWordsAndAConversionIsSaidOnlyWhenThereIsOne() {
        assertEquals("44.1 kHz stereo", AudioSources.format(44_100, 2))
        assertEquals("8 kHz mono", AudioSources.format(8_000, 1))
        assertEquals("22.05 kHz mono", AudioSources.format(22_050, 1))
        // A sound is named with what was done to make it fit the edit, when anything was.
        assertEquals("one.wav", AudioSources.named(first, 8_000, 1))
        assertEquals("one.wav (converted from 8 kHz mono)", AudioSources.named(first, 44_100, 2))
        assertEquals("a sound", AudioSources.named(first.copy(name = ""), 8_000, 1))
        // What an edit is made of, in a line; nothing to say of one sound.
        assertNull(AudioSources.inWords(listOf(first), 8_000, 1))
        assertEquals("Made of 2 sounds: one.wav, two.wav.", AudioSources.inWords(listOf(first, second), 8_000, 1))
        assertEquals(
            "Made of 2 sounds: one.wav, three.wav (converted from 16 kHz stereo).",
            AudioSources.inWords(listOf(first, AudioPart("u", "three.wav", 16_000, 2, 3_200)), 8_000, 1),
        )
    }

    @Test fun anEditMadeOfOneSoundHasThatSoundAsItsOnlyPart() {
        // A project from before sounds could be joined says nothing of parts: its clip is the part.
        val edit = AudioEditor.initial(8_000, 1, 1_000)
        assertEquals(listOf(first), AudioSources.of(project(edit)))
        assertEquals(emptyList<AudioPart>(), AudioSources.of(project(edit).copy(audioEdit = null)))
    }

    @Test fun aSoundIsAddedAtTheEnd() {
        val cut = AudioEditor.delete(AudioEditor.initial(8_000, 1, 1_000), 100, 300)
        val joined = AudioEditor.appendSource(cut, listOf(first), second)
        assertEquals(listOf(first, second), joined.parts)
        assertEquals(1_600L, joined.sourceFrames)
        assertEquals(cut.frames + 600, joined.frames)
        // What was there is as it was; the new sound follows it, whole. The piece that ran to the
        // end of the first sound runs on into the second: they play as one, so they are one.
        assertEquals(listOf(AudioSegment(0, 100), AudioSegment(300, 1_600)), joined.segments)
        // After a sound that does not end where the first file ends, it is a piece of its own.
        val trimmed = AudioEditor.appendSource(AudioEditor.delete(AudioEditor.initial(8_000, 1, 1_000), 900, 1_000), listOf(first), second)
        assertEquals(listOf(AudioSegment(0, 900), AudioSegment(1_000, 1_600)), trimmed.segments)
        assertEquals(listOf(first, second), AudioSources.of(project(joined)))
    }

    @Test fun aSoundAtAnotherRateTakesTheLengthItHasAtTheEditsRate() {
        val fast = AudioPart("content://media/audio/3", "three.wav", 16_000, 2, 3_200)
        val joined = AudioEditor.appendSource(AudioEditor.initial(8_000, 1, 1_000), listOf(first), fast)
        assertEquals(2_600L, joined.sourceFrames)
        assertEquals(8_000, joined.sampleRate)
        assertEquals(1, joined.channels)
    }

    @Test fun whatAnEditIsSetToStaysWhenASoundIsAdded() {
        val set = AudioEditor.setSmoothCuts(AudioEditor.setSpeed(AudioEditor.initial(8_000, 1, 1_000), SoundSpeed(1.5f, 2f)), true)
        val joined = AudioEditor.appendSource(set, listOf(first), second)
        assertEquals(set.speed, joined.speed)
        assertTrue(joined.smoothCuts)
        // And the parts stay through later edits.
        assertEquals(listOf(first, second), AudioEditor.reverse(joined, 0, 500).parts)
    }

    @Test fun thereIsALimitToHowManySoundsAndAnEmptyOneIsNotAdded() {
        var edit = AudioEditor.initial(8_000, 1, 1_000)
        var parts = listOf(first)
        repeat(AudioSources.MAX_PARTS - 1) {
            edit = AudioEditor.appendSource(edit, parts, second.copy(uri = "content://media/audio/${it + 10}"))
            parts = edit.parts
        }
        assertEquals(AudioSources.MAX_PARTS, edit.parts.size)
        assertTrue(AudioEditor.appendSource(edit, parts, second) === edit)
        val one = AudioEditor.initial(8_000, 1, 1_000)
        assertTrue(AudioEditor.appendSource(one, listOf(first), second.copy(frames = 0)) === one)
        // The parts given must be the ones the edit is made of.
        assertTrue(AudioEditor.appendSource(one, listOf(first.copy(frames = 999)), second) === one)
    }

    @Test fun partsAreSavedWithTheProject() {
        val joined = AudioEditor.appendSource(AudioEditor.initial(8_000, 1, 1_000), listOf(first), second)
        val saved = project(joined)
        assertEquals(saved, (ProjectCodec.decode(ProjectCodec.encode(saved)) as ProjectDecodeResult.Ok).project)
    }

    @Test fun partsThatDoNotAddUpToTheEditsSourceAreNotGuessedAt() {
        val joined = AudioEditor.appendSource(AudioEditor.initial(8_000, 1, 1_000), listOf(first), second)
        val text = ProjectCodec.encode(project(joined)).replace("\"frames\":600", "\"frames\":700")
        assertTrue(ProjectCodec.decode(text) is ProjectDecodeResult.Corrupt)
    }

    @Test fun joinedSoundsAreReadAsOne() {
        val a = ShortArray(1_000) { (it + 1).toShort() }
        val b = ShortArray(600) { (-it - 1).toShort() }
        val joined = JoinedSource(listOf(SourcePart(Held(a), 8_000), SourcePart(Held(b), 8_000)), 8_000, 1)
        assertEquals(1_600L, joined.frames)
        assertEquals(1, joined.channels)
        assertArrayEquals(a + b, all(joined))
        // Across the join, and past the end, where there is nothing.
        val across = ShortArray(20)
        joined.read(990, 20, across)
        assertArrayEquals(a.copyOfRange(990, 1_000) + b.copyOfRange(0, 10), across)
        val past = ShortArray(20)
        joined.read(1_590, 20, past)
        assertArrayEquals(b.copyOfRange(590, 600) + ShortArray(10), past)
    }

    @Test fun oneChannelFillsBothAndTwoAreMixedIntoOne() {
        val mono = shortArrayOf(100, -200, 300)
        val stereo = shortArrayOf(100, 300, -200, -400, 7, 8)
        val wide = JoinedSource(listOf(SourcePart(Held(mono), 8_000)), 8_000, 2)
        assertArrayEquals(shortArrayOf(100, 100, -200, -200, 300, 300), all(wide))
        val narrow = JoinedSource(listOf(SourcePart(Held(stereo, 2), 8_000)), 8_000, 1)
        assertArrayEquals(shortArrayOf(200, -300, 8), all(narrow))
    }

    @Test fun aSoundAtTwiceTheRateIsHalvedInFramesAndKeepsItsPitch() {
        val fast = tone(880.0, 16_000, 16_000)
        val joined = JoinedSource(listOf(SourcePart(Held(fast), 16_000)), 8_000, 1)
        assertEquals(8_000L, joined.frames)
        val out = all(joined)
        assertEquals(880.0, pitch(out, 8_000), 6.0)
        assertEquals(1.0, loudness(out) / loudness(fast), 0.05)
    }

    @Test fun aSoundAtHalfTheRateIsDoubledInFramesAndKeepsItsPitch() {
        val slow = tone(300.0, 4_000, 4_000)
        val joined = JoinedSource(listOf(SourcePart(Held(slow), 4_000)), 8_000, 1)
        assertEquals(8_000L, joined.frames)
        val out = all(joined)
        assertEquals(300.0, pitch(out, 8_000), 4.0)
        assertEquals(1.0, loudness(out) / loudness(slow), 0.05)
    }

    @Test fun whatTheLowerRateCannotHoldIsLeftOutNotFoldedBack() {
        // 3 kHz at 16 kHz, brought to 4 kHz, which holds nothing above 2 kHz.
        val high = tone(3_000.0, 16_000, 16_000)
        val out = all(JoinedSource(listOf(SourcePart(Held(high), 16_000)), 4_000, 1))
        assertTrue("loudness ${loudness(out)}", loudness(out) < loudness(high) * 0.05)
    }

    @Test fun aConvertedSoundReadInPiecesIsWhatItIsReadInOneGo() {
        val joined = JoinedSource(listOf(SourcePart(Held(tone(440.0, 11_025, 3_000)), 11_025), SourcePart(Held(tone(300.0, 8_000, 1_000)), 8_000)), 8_000, 1)
        val whole = all(joined)
        val pieces = ShortArray(whole.size)
        val block = ShortArray(97)
        var at = 0
        while (at < whole.size) {
            val count = minOf(97, whole.size - at)
            joined.read(at.toLong(), count, block)
            block.copyInto(pieces, at, 0, count)
            at += count
        }
        assertArrayEquals(whole, pieces)
    }

    @Test fun anEditOfJoinedSoundsPlaysThemInTurn() {
        val a = ShortArray(1_000) { 1_000 }
        val b = ShortArray(600) { -2_000 }
        val edit = AudioEditor.appendSource(AudioEditor.delete(AudioEditor.initial(8_000, 1, 1_000), 0, 500), listOf(first), second)
        val out = ShortArray(1_100)
        assertEquals(1_100, AudioRenderer(edit, JoinedSource(listOf(SourcePart(Held(a), 8_000), SourcePart(Held(b), 8_000)), 8_000, 1)).render(0, 1_100, out))
        assertEquals(1_000, out[499].toInt())
        assertEquals(-2_000, out[500].toInt())
        assertEquals(-2_000, out[1_099].toInt())
    }

    @Test fun theOutlineOfJoinedSoundsIsTheirOutlinesInTurn() {
        // A quiet sound, then a loud one at twice the rate: its outline is squeezed to half the buckets.
        val quiet = PeakBuilder(1, 256).apply { add(ShortArray(1_024) { if (it % 2 == 0) 100 else -100 }, 1_024) }.build()
        val loud = PeakBuilder(1, 256).apply { add(ShortArray(2_048) { if (it % 2 == 0) 9_000 else -9_000 }, 2_048) }.build()
        val joined = JoinedPeaks.of(listOf(PeaksPart(quiet, 1_024, 8_000), PeaksPart(loud, 2_048, 16_000)), 8_000)
        assertEquals(256, joined.framesPerBucket)
        assertEquals(8, joined.buckets)
        for (bucket in 0 until 4) assertEquals(100, joined.max[bucket].toInt())
        for (bucket in 4 until 8) {
            assertEquals(9_000, joined.max[bucket].toInt())
            assertEquals(-9_000, joined.min[bucket].toInt())
        }
        // One sound alone is its own outline.
        assertTrue(JoinedPeaks.of(listOf(PeaksPart(quiet, 1_024, 8_000)), 8_000) === quiet)
        assertNull(JoinedPeaks.of(emptyList(), 8_000).min.firstOrNull())
    }

    @Test fun aBucketThatStraddlesTwoSoundsHoldsBoth() {
        val a = PeakBuilder(1, 256).apply { add(ShortArray(300) { 50 }, 300) }.build()
        val b = PeakBuilder(1, 256).apply { add(ShortArray(300) { -70 }, 300) }.build()
        val joined = JoinedPeaks.of(listOf(PeaksPart(a, 300, 8_000), PeaksPart(b, 300, 8_000)), 8_000)
        assertEquals(3, joined.buckets)
        // Frames 256 to 511: the end of the first and the start of the second.
        assertEquals(50, joined.max[1].toInt())
        assertEquals(-70, joined.min[1].toInt())
        assertTrue(abs(joined.min[2].toInt()) == 70)
    }
}
