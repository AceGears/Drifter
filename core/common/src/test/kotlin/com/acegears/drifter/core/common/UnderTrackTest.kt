package com.acegears.drifter.core.common

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 8_000

private class Level(private val samples: ShortArray, override val channels: Int = 1) : PcmSource {
    override val frames: Long get() = (samples.size / channels).toLong()

    override fun read(frame: Long, count: Int, into: ShortArray) {
        for (i in 0 until count * channels) {
            val index = frame * channels + i
            into[i] = if (index in 0 until samples.size) samples[index.toInt()] else 0
        }
    }
}

private fun heard(stream: SoundStream, channels: Int = 1): ShortArray {
    val out = ShortArray(stream.frames.toInt() * channels)
    assertEquals(stream.frames.toInt(), stream.render(0, stream.frames.toInt(), out))
    return out
}

class UnderTrackTest {
    private val music = AudioPart("content://media/audio/9", "music.wav", RATE, 1, 2_000)

    /** Ten thousand frames of a steady thousand. */
    private val voice = ShortArray(10_000) { 1_000 }
    private val edit = AudioEditor.initial(RATE, 1, 10_000)

    private fun steady(value: Int, frames: Int = 2_000) = Level(ShortArray(frames) { value.toShort() })

    @Test fun aSoundIsPutUnderAnEditAndHeldInItsRanges() {
        assertNull(edit.under)
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = -50, level = 9f))
        assertEquals(UnderTrack(music, startFrame = 0, level = UnderTrack.MAX_LEVEL), set.under)
        // At half loudness from the start, once, with its ends faded, unless said otherwise.
        assertEquals(UnderTrack(music, 0, 0.5f, repeats = false, fades = true), UnderTrack(music))
        // It stays through other edits and is taken away again.
        assertEquals(set.under, AudioEditor.delete(set, 0, 100).under)
        assertNull(AudioEditor.setUnder(set, null).under)
        assertTrue(AudioEditor.setUnder(edit, null) === edit)
        // An empty sound is not one.
        assertTrue(AudioEditor.setUnder(edit, UnderTrack(music.copy(frames = 0))) === edit)
    }

    @Test fun itIsSavedWithTheProjectAndAnOlderProjectHasNone() {
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 4_000, level = 0.8f, repeats = true, fades = false))
        val project = Project(
            id = "p",
            name = "Voice",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("s", "content://media/audio/1", "voice.wav", 1_250, 0, 1_250)),
            audio = AudioExportSettings(format = AudioFormat.WAV),
            audioEdit = set,
        )
        assertEquals(project, (ProjectCodec.decode(ProjectCodec.encode(project)) as ProjectDecodeResult.Ok).project)
        val old = """{"format":2,"id":"p","name":"Old","kind":"AUDIO","created":1,"updated":2,
            "clips":[{"id":"s","uri":"content://media/audio/1","name":"a.wav","duration":1000,"start":0,"end":1000}],
            "audioEdit":{"rate":44100,"channels":1,"frames":44100,"segments":[[0,44100,false,1.0,1.0,false]]}}"""
        assertNull((ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project.audioEdit!!.under)
    }

    @Test fun withoutASoundUnderItAnEditIsExactlyAsItWas() {
        assertArrayEquals(voice, heard(EditOutput(edit, Level(voice))))
    }

    @Test fun theSoundUnderIsAddedAtItsLevelFromItsStartToItsEnd() {
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 3_000, level = 0.5f, fades = false))
        val out = heard(EditOutput(set, Level(voice), steady(400)))
        assertEquals(10_000, out.size)
        assertEquals(1_000, out[2_999].toInt())
        assertEquals(1_200, out[3_000].toInt())
        assertEquals(1_200, out[4_999].toInt())
        assertEquals(1_000, out[5_000].toInt())
    }

    @Test fun aSoundThatRepeatsStartsAgainUntilTheEditEnds() {
        // Its samples are their own frame numbers, so where it starts again can be seen.
        val counting = Level(ShortArray(2_000) { it.toShort() })
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 1_000, level = 1f, repeats = true, fades = false))
        val out = heard(EditOutput(set, Level(voice), counting))
        assertEquals(1_000, out[999].toInt())
        assertEquals(1_000 + 0, out[1_000].toInt())
        assertEquals(1_000 + 1_999, out[2_999].toInt())
        assertEquals(1_000 + 0, out[3_000].toInt())
        assertEquals(1_000 + 999, out[9_999].toInt())
    }

    @Test fun itsEndsAreFadedOverHalfASecondWhenAsked() {
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 0, level = 1f, repeats = true, fades = true))
        val out = heard(EditOutput(set, Level(voice), steady(4_000)))
        // Rising at the start, full in the middle, falling to the edit's end; never a step.
        assertTrue("first ${out[0]}", out[0] < 1_010)
        assertTrue("a quarter second in ${out[2_000]}", out[2_000] in 2_900..3_100)
        assertEquals(5_000, out[4_000].toInt())
        assertEquals(5_000, out[5_000].toInt())
        assertTrue("a quarter second before the end ${out[8_000]}", out[8_000] in 2_900..3_100)
        assertTrue("last ${out[9_999]}", out[9_999] < 1_010)
        for (i in 1 until out.size) assertTrue("frame $i", abs(out[i] - out[i - 1]) <= 2)
    }

    @Test fun aShortSoundIsFadedOverNoMoreThanItsHalves() {
        val short = AudioPart("content://media/audio/8", "short.wav", RATE, 1, 1_000)
        val set = AudioEditor.setUnder(edit, UnderTrack(short, startFrame = 0, level = 1f, fades = true))
        val out = heard(EditOutput(set, Level(voice), steady(4_000, 1_000)))
        // Up over its first half, down over its second; nothing after it.
        assertTrue("its middle ${out[500]}", out[500] in 4_900..5_000)
        assertTrue("its last ${out[999]}", out[999] < 1_020)
        assertEquals(1_000, out[1_000].toInt())
    }

    @Test fun togetherTheyAreHeldAtFullScaleNotWrappedRound() {
        val loud = ShortArray(10_000) { 30_000 }
        val set = AudioEditor.setUnder(edit, UnderTrack(music, level = 1f, fades = false))
        val out = heard(EditOutput(set, Level(loud), steady(30_000)))
        assertEquals(32_767, out[100].toInt())
        val low = heard(EditOutput(set, Level(ShortArray(10_000) { -30_000 }), steady(-30_000)))
        assertEquals(-32_768, low[100].toInt())
    }

    @Test fun aSoundUnderNeverMakesTheEditLonger() {
        val late = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 9_500, level = 1f, fades = false))
        val out = heard(EditOutput(late, Level(voice), steady(400)))
        assertEquals(10_000, out.size)
        assertEquals(1_400, out[9_999].toInt())
        // One that starts after the end is not heard at all.
        val after = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 20_000, level = 1f))
        assertArrayEquals(voice, heard(EditOutput(after, Level(voice), steady(400))))
    }

    @Test fun cuttingTheEditMovesWhatIsOverTheSoundUnderNotTheSoundUnder() {
        // The first second of the voice is cut away: the music still begins where it began.
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 3_000, level = 0.5f, fades = false))
        val cut = AudioEditor.delete(set, 0, 8_000)
        val out = heard(EditOutput(cut, Level(voice), steady(400)))
        assertEquals(2_000, out.size)
        assertArrayEquals(ShortArray(2_000) { 1_000 }, out)
        val shorter = AudioEditor.delete(set, 0, 2_000)
        assertEquals(1_200, heard(EditOutput(shorter, Level(voice), steady(400)))[3_000].toInt())
    }

    @Test fun renderingInPiecesGivesWhatRenderingInOneGoGives() {
        val counting = ShortArray(2_000) { (it * 3).toShort() }
        val set = AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 700, level = 0.7f, repeats = true, fades = true))
        val whole = heard(EditOutput(set, Level(voice), Level(counting)))
        val output = EditOutput(set, Level(voice), Level(counting))
        val pieces = ShortArray(whole.size)
        val block = ShortArray(333)
        var at = 0
        while (at < whole.size) {
            val got = output.render(at.toLong(), minOf(333, whole.size - at), block)
            block.copyInto(pieces, at, 0, got)
            at += got
        }
        assertArrayEquals(whole, pieces)
    }

    @Test fun theSoundUnderIsMixedBeforeTheSpeed() {
        // At twice the tempo, what began a second in is heard from half a second in.
        val fast = AudioEditor.setSpeed(AudioEditor.setUnder(edit, UnderTrack(music, startFrame = 8_000, level = 1f, fades = false)), SoundSpeed(2f, 0f))
        val out = heard(EditOutput(fast, Level(voice), steady(4_000)))
        assertEquals(5_000, out.size)
        assertTrue("before ${out[3_000]}", abs(out[3_000] - 1_000) < 100)
        assertTrue("after ${out[4_500]}", abs(out[4_500] - 5_000) < 300)
    }

    @Test fun eachChannelGetsItsOwn() {
        val stereoVoice = ShortArray(2_000) { if (it % 2 == 0) 1_000 else -1_000 }
        val stereoMusic = ShortArray(2_000) { if (it % 2 == 0) 100 else 300 }
        val stereo = AudioEditor.setUnder(AudioEditor.initial(RATE, 2, 1_000), UnderTrack(music.copy(channels = 2, frames = 1_000), level = 1f, fades = false))
        val out = heard(EditOutput(stereo, Level(stereoVoice, 2), Level(stereoMusic, 2)), channels = 2)
        assertEquals(1_100, out[200].toInt())
        assertEquals(-700, out[201].toInt())
    }

    @Test fun itIsSaidInWords() {
        assertNull(UnderTracks.inWords(null, RATE, 1))
        assertEquals("Under it: music.wav, from 0:00.0, at 50 %, its ends faded.", UnderTracks.inWords(UnderTrack(music), RATE, 1))
        assertEquals(
            "Under it: music.wav, from 0:02.5, at 120 %, repeating to the end.",
            UnderTracks.inWords(UnderTrack(music, startFrame = 20_000, level = 1.2f, repeats = true, fades = false), RATE, 1),
        )
        // In an edit of another kind it says what was done to make it fit.
        assertEquals(
            "Under it: music.wav (converted from 8 kHz mono), from 0:00.0, at 50 %, its ends faded.",
            UnderTracks.inWords(UnderTrack(music), 44_100, 2),
        )
    }
}
