package com.acegears.drifter.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A mono source whose sample at frame n is n + 1, so every output sample names where it came from. */
private class CountingSource(override val frames: Long, override val channels: Int = 1) : PcmSource {
    override fun read(frame: Long, count: Int, into: ShortArray) {
        for (i in 0 until count) for (c in 0 until channels) into[i * channels + c] = (frame + i + 1 + c * 1000).toShort()
    }
}

private fun render(edit: AudioEdit, source: PcmSource = CountingSource(edit.sourceFrames, edit.channels)): List<Int> {
    val out = ShortArray((edit.frames * edit.channels).toInt())
    assertEquals(edit.frames.toInt(), AudioRenderer(edit, source).render(0, edit.frames.toInt(), out))
    return out.map { it.toInt() }
}

class AudioEditorTest {
    private val ten = AudioEditor.initial(sampleRate = 8000, channels = 1, sourceFrames = 10)

    @Test fun aNewEditPlaysTheSourceUnchanged() {
        assertEquals(10, ten.frames)
        assertEquals((1..10).toList(), render(ten))
    }

    @Test fun deletingARangeClosesTheGap() {
        val cut = AudioEditor.delete(ten, 3, 6)
        assertEquals(listOf(1, 2, 3, 7, 8, 9, 10), render(cut))
        assertEquals(2, cut.segments.size)
    }

    @Test fun keepingARangeDropsEverythingElse() {
        assertEquals(listOf(4, 5, 6), render(AudioEditor.keep(ten, 3, 6)))
    }

    @Test fun silencingKeepsTheLengthAndInsertingSilenceAddsToIt() {
        assertEquals(listOf(1, 2, 0, 0, 5, 6, 7, 8, 9, 10), render(AudioEditor.silence(ten, 2, 4)))
        assertEquals(listOf(1, 2, 0, 0, 0, 3, 4, 5, 6, 7, 8, 9, 10), render(AudioEditor.insertSilence(ten, 2, 3)))
    }

    @Test fun duplicatingRepeatsTheRangeStraightAfterIt() {
        assertEquals(listOf(1, 2, 3, 4, 3, 4, 5, 6, 7, 8, 9, 10), render(AudioEditor.duplicate(ten, 2, 4)))
    }

    @Test fun copiedAudioCanBePastedElsewhere() {
        val clip = AudioEditor.copy(ten, 0, 2)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 1, 2, 9, 10), render(AudioEditor.paste(ten, clip, 8)))
    }

    @Test fun reversingARangePlaysItBackwardsAndTwiceRestoresIt() {
        val reversed = AudioEditor.reverse(ten, 2, 6)
        assertEquals(listOf(1, 2, 6, 5, 4, 3, 7, 8, 9, 10), render(reversed))
        assertEquals((1..10).toList(), render(AudioEditor.reverse(reversed, 2, 6)))
        // A reversed range that is then partly cut still plays the right samples.
        assertEquals(listOf(1, 2, 6, 3, 7, 8, 9, 10), render(AudioEditor.delete(reversed, 3, 5)))
    }

    @Test fun amplifyingScalesARangeAndClipsInsteadOfWrapping() {
        val source = object : PcmSource {
            override val frames = 4L
            override val channels = 1
            override fun read(frame: Long, count: Int, into: ShortArray) {
                for (i in 0 until count) into[i] = listOf(1000, -1000, 20000, -20000)[(frame + i).toInt()].toShort()
            }
        }
        val edit = AudioEditor.amplify(AudioEditor.initial(8000, 1, 4), 0, 4, 2f)
        assertEquals(listOf(2000, -2000, 32767, -32768), render(edit, source))
        assertEquals(6.0206f, AudioEditor.decibels(2f), 0.001f)
        assertEquals(0.5f, AudioEditor.factor(-6.0206f), 0.001f)
    }

    @Test fun fadesRampAcrossSegmentBoundaries() {
        val flat = object : PcmSource {
            override val frames = 10L
            override val channels = 1
            override fun read(frame: Long, count: Int, into: ShortArray) = into.fill(1000, 0, count)
        }
        val split = AudioEditor.delete(AudioEditor.initial(8000, 1, 10), 4, 6) // 8 frames in two segments
        val fadedIn = render(AudioEditor.fadeIn(split, 0, 8), flat)
        assertEquals(listOf(0, 125, 250, 375, 500, 625, 750, 875), fadedIn)
        val fadedOut = render(AudioEditor.fadeOut(split, 4, 8), flat)
        assertEquals(listOf(1000, 1000, 1000, 1000, 1000, 750, 500, 250), fadedOut)
    }

    @Test fun rangesAreClampedAndEmptyRangesChangeNothing() {
        assertEquals(listOf(1, 2, 3), render(AudioEditor.delete(ten, 3, 99)))
        assertTrue(ten === AudioEditor.delete(ten, 5, 5))
        assertTrue(ten === AudioEditor.reverse(ten, 7, 3))
    }

    @Test fun neighbouringPiecesAreJoinedBackTogether() {
        // Splitting for an edit that is then undone by its inverse leaves one segment, not three.
        val back = AudioEditor.amplify(AudioEditor.amplify(ten, 3, 6, 2f), 3, 6, 0.5f)
        assertEquals(1, back.segments.size)
        assertEquals(1, AudioEditor.silence(AudioEditor.silence(AudioEditor.keep(ten, 0, 0 + 10), 0, 5), 5, 10).segments.size)
    }

    @Test fun stereoKeepsItsChannelsTogether() {
        val stereo = AudioEditor.initial(8000, 2, 4)
        assertEquals(listOf(1, 1001, 2, 1002, 4, 1004), render(AudioEditor.delete(stereo, 2, 3)))
        assertEquals(listOf(2, 1002, 1, 1001, 3, 1003, 4, 1004), render(AudioEditor.reverse(stereo, 0, 2)))
    }

    @Test fun renderingCanStartAnywhereAndStopsAtTheEnd() {
        val out = ShortArray(6)
        val renderer = AudioRenderer(AudioEditor.delete(ten, 3, 6), CountingSource(10))
        assertEquals(4, renderer.render(3, 6, out))
        assertEquals(listOf(7, 8, 9, 10), out.take(4).map { it.toInt() })
        assertEquals(0, renderer.render(7, 6, out))
    }

    @Test fun thePeakOfARangeIsItsLoudestSample() {
        val edit = AudioEditor.amplify(ten, 0, 10, 10f)
        assertEquals(100f / 32768f, AudioAnalysis.peak(AudioRenderer(edit, CountingSource(10)), 0, 10), 0.00001f)
        assertEquals(30f / 32768f, AudioAnalysis.peak(AudioRenderer(edit, CountingSource(10)), 0, 3), 0.00001f)
        // Loudness changes are capped, so a slip of the finger cannot ask for a thousand-fold boost.
        assertEquals(AudioEditor.MAX_AMPLITUDE, AudioEditor.amplify(ten, 0, 10, 1000f).segments[0].ampStart, 0f)
    }
}

class WaveformTest {
    @Test fun peaksRecordTheLowestAndHighestSampleOfEachBucket() {
        val builder = PeakBuilder(channels = 2, framesPerBucket = 2)
        builder.add(shortArrayOf(1, -5, 3, 2, 7, 0), 3)
        builder.add(shortArrayOf(-9, 4), 1)
        val peaks = builder.build()
        assertEquals(2, peaks.buckets)
        assertArrayEquals(shortArrayOf(-5, -9), peaks.min)
        assertArrayEquals(shortArrayOf(3, 7), peaks.max)
    }

    @Test fun columnsFollowTheEditNotTheSource() {
        // Source: 8 frames, one bucket per frame, sample n is (n + 1) * 1000.
        val builder = PeakBuilder(channels = 1, framesPerBucket = 1)
        builder.add(ShortArray(8) { ((it + 1) * 1000).toShort() }, 8)
        val peaks = builder.build()
        val edit = AudioEditor.silence(AudioEditor.delete(AudioEditor.initial(8000, 1, 8), 0, 4), 2, 4) // 5, 6, 0, 0
        val min = FloatArray(4)
        val max = FloatArray(4)
        EditedWaveform.columns(edit, peaks, 0, 4, 4, min, max)
        assertEquals(5000f / 32768f, max[0], 0.0001f)
        assertEquals(6000f / 32768f, max[1], 0.0001f)
        assertEquals(0f, max[2], 0.0001f)
        assertEquals(0f, max[3], 0.0001f)
        // Two frames per column: the larger of each pair.
        EditedWaveform.columns(edit, peaks, 0, 4, 2, min, max)
        assertEquals(6000f / 32768f, max[0], 0.0001f)
        assertEquals(0f, max[1], 0.0001f)
    }
}

class WavTest {
    @Test fun aHeaderDescribesTheSoundThatFollows() {
        val header = Wav.header(sampleRate = 44_100, channels = 2, dataBytes = 176_400)
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        assertEquals(WavInfo(sampleRate = 44_100, channels = 2, dataBytes = 176_400), Wav.parse(header))
    }

    @Test fun anythingElseIsNotOneOfOurWavFiles() {
        assertNull(Wav.parse(ByteArray(44)))
        assertNull(Wav.parse(ByteArray(10)))
    }

    @Test fun lengthsBeyondWhatWavCanHoldAreCapped() {
        val huge = Wav.parse(Wav.header(48_000, 2, 6_000_000_000L))!!
        assertEquals(0xFFFFFFFFL - 36, huge.dataBytes)
    }
}

class AudioProjectCodecTest {
    @Test fun anAudioEditTravelsWithItsProject() {
        val edit = AudioEditor.fadeIn(AudioEditor.reverse(AudioEditor.insertSilence(AudioEditor.initial(44_100, 2, 1000), 100, 50), 200, 400), 0, 80)
        val project = Project(
            id = "a1", name = "Voice memo", kind = ProjectKind.AUDIO, createdAtMs = 1, updatedAtMs = 2,
            clips = listOf(Clip("c", "content://x/1", "memo.wav", 2200, 0, 2200)),
            audio = AudioExportSettings(bitrateKbps = 128, format = AudioFormat.WAV),
            audioEdit = edit,
        )
        assertEquals(ProjectDecodeResult.Ok(project), ProjectCodec.decode(ProjectCodec.encode(project)))
    }

    @Test fun theSizeOfAWavExportIsKnownExactly() {
        val project = Project(
            id = "a", name = "n", kind = ProjectKind.AUDIO, createdAtMs = 0, updatedAtMs = 0,
            clips = listOf(Clip("c", "content://x/1", "a.wav", 1000, 0, 1000)),
            audio = AudioExportSettings(format = AudioFormat.WAV),
            audioEdit = AudioEditor.initial(44_100, 2, 44_100),
        )
        assertEquals(176_444, ExportPlan.estimateBytes(project))
        assertEquals(1000, project.durationMs)
        // As M4A at 192 kbit/s for one second, plus 2 % for the container.
        assertEquals(24_480, ExportPlan.estimateBytes(project.copy(audio = AudioExportSettings())))
    }

    @Test fun projectsSavedByTheFirstFormatStillOpen() {
        val old = "{\"format\":1,\"id\":\"p\",\"name\":\"n\",\"kind\":\"VIDEO\",\"clips\":[" +
            "{\"id\":\"c\",\"uri\":\"content://v/1\",\"duration\":1000,\"start\":0,\"end\":1000}]}"
        val decoded = (ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project
        assertNull(decoded.audioEdit)
        assertEquals(AudioFormat.M4A, decoded.audio.format)
    }
}
