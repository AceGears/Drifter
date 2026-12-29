package com.acegears.drifter.core.common

import com.acegears.drifter.media.dsp.EffectSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RATE = 8_000

private class Samples(private val samples: ShortArray, override val channels: Int = 1) : PcmSource {
    override val frames: Long get() = (samples.size / channels).toLong()

    override fun read(frame: Long, count: Int, into: ShortArray) {
        for (i in 0 until count * channels) {
            val index = frame * channels + i
            into[i] = if (index in 0 until samples.size) samples[index.toInt()] else 0
        }
    }
}

private fun render(stream: SoundStream, channels: Int = 1): ShortArray {
    val out = ShortArray(stream.frames.toInt() * channels)
    assertEquals(stream.frames.toInt(), stream.render(0, stream.frames.toInt(), out))
    return out
}

/** The largest step between one sample and the next, between two frames. */
private fun largestStep(sound: ShortArray, from: Int, to: Int): Int = (from + 1 until to).maxOf { abs(sound[it] - sound[it - 1]) }

class CutSmoothingTest {
    // Five thousandths of a second at this rate.
    private val reach = 40

    /** A sound whose every sample is its own frame number, times ten: a cut in it is a step. */
    private val ramp = ShortArray(2_000) { (it * 10).toShort() }

    private fun edit(vararg segments: AudioSegment, smooth: Boolean = true) =
        AudioEdit(RATE, 1, ramp.size.toLong(), segments.toList(), smoothCuts = smooth)

    @Test fun smoothingIsOffUnlessAskedForAndIsCarriedThroughOtherEdits() {
        val plain = AudioEditor.initial(RATE, 1, 2_000)
        assertFalse(plain.smoothCuts)
        val smooth = AudioEditor.setSmoothCuts(plain, true)
        assertTrue(smooth.smoothCuts)
        assertTrue(AudioEditor.delete(smooth, 100, 200).smoothCuts)
        assertTrue(AudioEditor.setSmoothCuts(plain, false) === plain)
    }

    @Test fun withoutSmoothingACutIsAStep() {
        val out = render(AudioRenderer(edit(AudioSegment(0, 500), AudioSegment(1_500, 2_000), smooth = false), Samples(ramp)))
        assertEquals(4_990, out[499].toInt())
        assertEquals(15_000, out[500].toInt())
    }

    @Test fun aCutIsCrossedOverTheLastMomentsBeforeIt() {
        val cut = edit(AudioSegment(0, 500), AudioSegment(1_500, 2_000))
        val out = render(AudioRenderer(cut, Samples(ramp)))
        val plain = render(AudioRenderer(cut.copy(smoothCuts = false), Samples(ramp)))
        // The length is the same, and nothing outside the last 40 frames before the cut is touched.
        assertEquals(plain.size, out.size)
        assertArrayEquals(plain.copyOfRange(0, 500 - reach), out.copyOfRange(0, 500 - reach))
        assertArrayEquals(plain.copyOfRange(500, 1_000), out.copyOfRange(500, 1_000))
        // A step of ten thousand has become a slope: no step larger than a twentieth of it.
        assertTrue("largest step ${largestStep(out, 400, 600)}", largestStep(out, 400, 600) <= 500)
        // It rises all the way, from the first piece's level to the second's.
        for (i in 500 - reach until 500) assertTrue("frame $i", out[i] >= out[i - 1])
    }

    @Test fun piecesThatContinueEachOtherAreLeftExactlyAsTheyAre() {
        // Two pieces that an editor would have joined: what comes before the second is the first.
        val whole = edit(AudioSegment(0, 500), AudioSegment(500, 1_000))
        assertArrayEquals(ramp.copyOfRange(0, 1_000), render(AudioRenderer(whole, Samples(ramp))))
    }

    @Test fun aChangeOfLoudnessAtAJoinBecomesASlope() {
        val level = ShortArray(1_000) { 10_000 }
        val quiet = AudioEdit(RATE, 1, 1_000, listOf(AudioSegment(0, 500), AudioSegment(500, 1_000, ampStart = 0.25f, ampEnd = 0.25f)), smoothCuts = true)
        val out = render(AudioRenderer(quiet, Samples(level)))
        assertEquals(10_000, out[500 - reach - 1].toInt())
        assertEquals(2_500, out[500].toInt())
        assertTrue("largest step ${largestStep(out, 400, 600)}", largestStep(out, 400, 600) <= 7_500 / reach + 1)
        for (i in 500 - reach until 500) assertTrue("frame $i", out[i] <= out[i - 1])
    }

    @Test fun aPieceWithNothingBeforeItInTheSourceIsLedIntoBySilence() {
        // The sound twice over: the second time starts at the source's first frame.
        val twice = edit(AudioSegment(1_000, 2_000), AudioSegment(0, 1_000))
        val out = render(AudioRenderer(twice, Samples(ramp)))
        // The first piece fades towards the join; the second is untouched.
        assertTrue("last before the join ${out[999]}", abs(out[999].toInt()) < 19_990 / reach + 1)
        assertArrayEquals(ramp.copyOfRange(0, 1_000), out.copyOfRange(1_000, 2_000))
    }

    @Test fun aPiecePlayedBackwardsIsLedIntoByWhatFollowsItInTheSource() {
        // Backwards from frame 1199: what would have been heard just before is frames 1200, 1201, ...
        val backwards = edit(AudioSegment(0, 500), AudioSegment(1_100, 1_200, reversed = true))
        val out = render(AudioRenderer(backwards, Samples(ramp)))
        assertEquals(11_990, out[500].toInt())
        assertTrue("just before the join ${out[499]}", abs(out[499] - 12_000) <= 200)
        assertTrue("largest step ${largestStep(out, 400, 600)}", largestStep(out, 400, 600) <= 500)
    }

    @Test fun silenceIsFadedIntoAndOutOf() {
        val gap = edit(AudioSegment(1_000, 1_500), AudioSegment(0, 100, silence = true), AudioSegment(1_500, 2_000))
        val out = render(AudioRenderer(gap, Samples(ramp)))
        // Into the silence: the sound falls away. Out of it: what comes before the next piece rises.
        assertTrue("before the silence ${out[499]}", abs(out[499].toInt()) < 15_000 / reach + 1)
        assertEquals(0, out[500].toInt())
        assertTrue("end of the silence ${out[599]}", out[599] > 14_000)
        assertEquals(15_000, out[600].toInt())
    }

    @Test fun aPieceShorterThanTheCrossingIsCrossedOverItsWholeLength() {
        val short = edit(AudioSegment(0, 500), AudioSegment(1_000, 1_010), AudioSegment(1_500, 2_000))
        val out = render(AudioRenderer(short, Samples(ramp)))
        // Ten frames of the short piece, then the last piece untouched.
        assertEquals(1_010, out.size)
        assertArrayEquals(ramp.copyOfRange(1_500, 2_000), out.copyOfRange(510, 1_010))
        // Two steps of five thousand have become slopes; the steeper is ten frames long, and
        // begins a little above where the first one ended.
        assertTrue("largest step ${largestStep(out, 400, 600)}", largestStep(out, 400, 600) <= 650)
    }

    @Test fun renderingInPiecesGivesWhatRenderingInOneGoGives() {
        val cut = edit(AudioSegment(0, 500), AudioSegment(1_500, 2_000), AudioSegment(700, 800, reversed = true))
        val whole = render(AudioRenderer(cut, Samples(ramp)))
        val renderer = AudioRenderer(cut, Samples(ramp))
        val pieces = ShortArray(whole.size)
        val block = ShortArray(37)
        var at = 0
        while (at < whole.size) {
            val got = renderer.render(at.toLong(), minOf(37, whole.size - at), block)
            block.copyInto(pieces, at, 0, got)
            at += got
        }
        assertArrayEquals(whole, pieces)
    }

    @Test fun eachChannelIsCrossedByItself() {
        // Left rises as before; right is always nothing.
        val stereo = ShortArray(4_000) { if (it % 2 == 0) ((it / 2) * 10).toShort() else 0 }
        val cut = AudioEdit(RATE, 2, 2_000, listOf(AudioSegment(0, 500), AudioSegment(1_500, 2_000)), smoothCuts = true)
        val out = ShortArray(2_000)
        AudioRenderer(cut, Samples(stereo, 2)).render(0, 1_000, out)
        for (frame in 0 until 1_000) assertEquals(0, out[frame * 2 + 1].toInt())
        assertTrue(out[499 * 2] > 14_000)
    }

    @Test fun smoothingIsSavedWithTheProject() {
        val project = Project(
            id = "p",
            name = "Cut",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("s", "content://media/audio/1", "a.wav", 250, 0, 250)),
            audio = AudioExportSettings(format = AudioFormat.WAV),
            audioEdit = edit(AudioSegment(0, 500), AudioSegment(1_500, 2_000)),
        )
        val read = (ProjectCodec.decode(ProjectCodec.encode(project)) as ProjectDecodeResult.Ok).project
        assertEquals(project, read)
        assertTrue(read.audioEdit!!.smoothCuts)
    }
}

class EditToneTest {
    private fun tone(hertz: Double, frames: Int, level: Double = 8_000.0) =
        ShortArray(frames) { (sin(2 * PI * hertz * it / RATE) * level).toInt().toShort() }

    /** How loud the middle of a sound is (root mean square). */
    private fun loudness(sound: ShortArray): Double {
        val from = sound.size / 4
        val to = sound.size * 3 / 4
        var sum = 0.0
        for (i in from until to) sum += sound[i].toDouble() * sound[i]
        return sqrt(sum / (to - from))
    }

    private fun bands(vararg pairs: Pair<Int, Float>): List<Float> = List(10) { index -> pairs.firstOrNull { it.first == index }?.second ?: 0f }

    @Test fun aToneIsHeldInItsRangeAndOnlyCountsWhenItChangesSomething() {
        val edit = AudioEditor.initial(RATE, 1, 1_000)
        assertFalse(edit.tone.enabled)
        // Nothing set is no tone at all, and the same edit.
        assertTrue(AudioEditor.setTone(edit, EffectSettings(enabled = true)) === edit)
        val set = AudioEditor.setTone(edit, EffectSettings(bandGainsDb = bands(2 to 40f), bassDb = -3f, balance = 1f, mono = true, stereoWidth = 0f, limiter = false))
        assertTrue(set.tone.enabled)
        assertEquals(12f, set.tone.bandGainsDb[2])
        assertEquals(-3f, set.tone.bassDb)
        // An edit's tone is its bands, bass, treble and level; the player's other settings are not part of it.
        assertEquals(0f, set.tone.balance)
        assertFalse(set.tone.mono)
        assertEquals(1f, set.tone.stereoWidth)
        assertTrue(set.tone.limiter)
        // It is carried through other edits, and taken off again by setting nothing.
        assertEquals(set.tone, AudioEditor.delete(set, 0, 100).tone)
        assertFalse(AudioEditor.setTone(set, EffectSettings()).tone.enabled)
    }

    @Test fun aToneIsSavedWithTheProjectAndAnOlderProjectHasNone() {
        val edit = AudioEditor.setTone(AudioEditor.initial(RATE, 1, 1_000), EffectSettings(bandGainsDb = bands(1 to -6f), trebleDb = 4f, preampDb = -2f))
        val project = Project(
            id = "p",
            name = "Tone",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("s", "content://media/audio/1", "a.wav", 125, 0, 125)),
            audio = AudioExportSettings(format = AudioFormat.WAV),
            audioEdit = edit,
        )
        assertEquals(project, (ProjectCodec.decode(ProjectCodec.encode(project)) as ProjectDecodeResult.Ok).project)
        val old = """{"format":2,"id":"p","name":"Old","kind":"AUDIO","created":1,"updated":2,
            "clips":[{"id":"s","uri":"content://media/audio/1","name":"a.wav","duration":1000,"start":0,"end":1000}],
            "audioEdit":{"rate":44100,"channels":1,"frames":44100,"segments":[[0,44100,false,1.0,1.0,false]]}}"""
        val read = (ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project.audioEdit!!
        assertFalse(read.tone.enabled)
        assertFalse(read.smoothCuts)
    }

    @Test fun withoutAToneTheSoundIsExactlyAsItWas() {
        val sound = tone(440.0, 4_000)
        val edit = AudioEditor.initial(RATE, 1, 4_000)
        assertArrayEquals(sound, render(EditOutput(edit, Samples(sound))))
    }

    @Test fun aBandTurnedDownQuietensItsOwnPitchAndLeavesOthersAlone() {
        // The 250 Hz band at -12 dB: a 250 Hz tone falls to about a quarter, a 2 kHz tone hardly moves.
        val cut = EffectSettings(bandGainsDb = bands(3 to -12f))
        val low = tone(250.0, 8_000)
        val high = tone(2_000.0, 8_000)
        val lowOut = render(EditOutput(AudioEditor.setTone(AudioEditor.initial(RATE, 1, 8_000), cut), Samples(low)))
        val highOut = render(EditOutput(AudioEditor.setTone(AudioEditor.initial(RATE, 1, 8_000), cut), Samples(high)))
        assertEquals(0.25, loudness(lowOut) / loudness(low), 0.03)
        assertEquals(1.0, loudness(highOut) / loudness(high), 0.05)
    }

    @Test fun aBandTurnedUpIsHeldBelowFullScale() {
        // A loud tone raised by 12 dB would be four times full scale: it is bent, never wrapped round.
        val loud = tone(250.0, 8_000, level = 30_000.0)
        val out = render(EditOutput(AudioEditor.setTone(AudioEditor.initial(RATE, 1, 8_000), EffectSettings(bandGainsDb = bands(3 to 12f))), Samples(loud)))
        for (i in 2_000 until 6_000) {
            // Where the tone is well above nothing, the result is on the same side of it.
            if (abs(loud[i].toInt()) > 20_000) assertTrue("frame $i: ${loud[i]} became ${out[i]}", out[i].toInt() != 0 && (out[i] > 0) == (loud[i] > 0) || abs(out[i].toInt()) > 20_000)
        }
        assertTrue(loudness(out) > loudness(loud) * 0.9)
    }

    @Test fun renderingInPiecesGivesWhatRenderingInOneGoGives() {
        val sound = tone(300.0, 6_000)
        val edit = AudioEditor.setTone(AudioEditor.initial(RATE, 1, 6_000), EffectSettings(bandGainsDb = bands(0 to 9f, 3 to -6f), bassDb = 5f))
        val whole = render(EditOutput(edit, Samples(sound)))
        val output = EditOutput(edit, Samples(sound))
        val pieces = ShortArray(whole.size)
        val block = ShortArray(501)
        var at = 0
        while (at < whole.size) {
            val got = output.render(at.toLong(), minOf(501, whole.size - at), block)
            block.copyInto(pieces, at, 0, got)
            at += got
        }
        assertArrayEquals(whole, pieces)
    }

    @Test fun startingInTheMiddleSoundsAsItDoesThere() {
        // The filters remember what came before; a start in the middle is given a run-up first.
        val sound = tone(300.0, 16_000)
        val edit = AudioEditor.setTone(AudioEditor.initial(RATE, 1, 16_000), EffectSettings(bandGainsDb = bands(0 to 9f, 3 to -6f), bassDb = 5f))
        val whole = render(EditOutput(edit, Samples(sound)))
        val part = ShortArray(2_000)
        assertEquals(2_000, EditOutput(edit, Samples(sound)).render(9_000, 2_000, part))
        for (i in 0 until 2_000) assertTrue("frame $i: ${part[i]} against ${whole[9_000 + i]}", abs(part[i] - whole[9_000 + i]) <= 2)
    }

    @Test fun aToneFollowsTheSpeed() {
        // Twice the tempo, then the tone: the result is half as long and the band acts on what is heard.
        val sound = tone(250.0, 16_000)
        val edit = AudioEditor.setTone(AudioEditor.setSpeed(AudioEditor.initial(RATE, 1, 16_000), SoundSpeed(2f, 0f)), EffectSettings(bandGainsDb = bands(3 to -12f)))
        val out = render(EditOutput(edit, Samples(sound)))
        assertEquals(8_000, out.size)
        assertEquals(0.25, loudness(out) / loudness(sound), 0.04)
    }

    @Test fun stereoKeepsItsSides() {
        val stereo = ShortArray(8_000) { if (it % 2 == 0) (sin(2 * PI * 250.0 * (it / 2) / RATE) * 8_000).toInt().toShort() else 0 }
        val edit = AudioEditor.setTone(AudioEditor.initial(RATE, 2, 4_000), EffectSettings(bandGainsDb = bands(3 to -12f)))
        val out = render(EditOutput(edit, Samples(stereo, 2)), channels = 2)
        for (frame in 0 until 4_000) assertEquals(0, out[frame * 2 + 1].toInt())
        assertTrue(abs(out[2_004].toInt()) + abs(out[2_010].toInt()) > 0)
    }

    @Test fun aToneIsSaidInWords() {
        val edit = AudioEditor.initial(RATE, 1, 1_000)
        assertEquals(null, EditTone.inWords(edit.tone))
        // A tone that is one of the equalizer's own settings goes by its name.
        val named = AudioEditor.setTone(edit, EffectSettings(bandGainsDb = listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)))
        assertEquals("Equalizer: Bass boost.", EditTone.inWords(named.tone))
        // Any other is said band by band, then bass, treble and level.
        val own = AudioEditor.setTone(edit, EffectSettings(bandGainsDb = bands(3 to -6f, 5 to 1.5f, 9 to 3f), bassDb = 5f, trebleDb = -2f, preampDb = -1f))
        assertEquals("Equalizer: 250 Hz -6 dB, 1 kHz +1.5 dB, 16 kHz +3 dB, bass +5 dB, treble -2 dB, level -1 dB.", EditTone.inWords(own.tone))
    }

    @Test fun theBandsHaveNames() {
        assertEquals(listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"), EditTone.BAND_NAMES)
        assertEquals("No change", EditTone.gain(0f))
        assertEquals("+12 dB", EditTone.gain(12f))
        assertEquals("-0.5 dB", EditTone.gain(-0.5f))
    }
}
