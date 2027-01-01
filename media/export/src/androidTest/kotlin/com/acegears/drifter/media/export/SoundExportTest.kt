package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioExportSettings
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.AudioPart
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Flac
import com.acegears.drifter.core.common.FlacInfo
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.SoundSpeed
import com.acegears.drifter.core.common.UnderTrack
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.mp3.Mp3Encoder
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.dsp.EffectSettings
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Music Editor's path through Android itself: a sound file is decoded by the platform's
 * extractor and codec, edited, and written out again as WAV and as M4A by the platform's AAC
 * encoder; each result is opened again and measured.
 */
@RunWith(AndroidJUnit4::class)
class SoundExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rate = 44_100
    private val channels = 2
    private val frames = rate // one second
    private val samples = TestMedia.toneSamples(frames, rate, channels)
    private val pcm = PcmStore(context)
    private lateinit var source: File

    @Before
    fun makeTheSource() = runBlocking {
        pcm.clear()
        source = TestMedia.scratch(context, "tone.wav")
        TestMedia.writeWav(source, samples, rate, channels)
    }

    private fun decoded(): DecodedAudio = runBlocking {
        when (val result = pcm.open(Uri.fromFile(source).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
    }

    /** The second half of the tone, as a Music Editor project. */
    private fun secondHalf(format: AudioFormat) = Project(
        id = "sound-test",
        name = "Second half",
        kind = ProjectKind.AUDIO,
        createdAtMs = 0,
        updatedAtMs = 0,
        clips = listOf(Clip("source", Uri.fromFile(source).toString(), "tone.wav", 1_000, 0, 1_000)),
        audio = AudioExportSettings(bitrateKbps = 128, format = format),
        audioEdit = AudioEditor.delete(AudioEditor.initial(rate, channels, frames.toLong()), 0, frames / 2L),
    )

    @Test
    fun aWavFileIsDecodedToExactlyItsSamples() {
        val audio = decoded()
        assertEquals(rate, audio.sampleRate)
        assertEquals(channels, audio.channels)
        assertEquals(frames.toLong(), audio.frames)
        val read = ShortArray(samples.size)
        audio.openSource().use { it.read(0, frames, read) }
        assertArrayEquals(samples, read)
        // The waveform outline covers the whole sound and reaches the tone's level.
        val whole = frames / audio.peaks.framesPerBucket
        assertTrue("buckets ${audio.peaks.buckets}", audio.peaks.buckets in whole..whole + 1)
        assertTrue(audio.peaks.max.max().toInt() in 15_000..16_000)
        assertTrue(audio.peaks.min.min().toInt() in -16_000..-15_000)
    }

    @Test
    fun decodingTwiceUsesTheWorkingCopy() {
        val first = decoded()
        val stamp = first.file.lastModified()
        val second = decoded()
        assertEquals(first.file, second.file)
        assertEquals(stamp, second.file.lastModified())
    }

    @Test
    fun anEditExportedAsWavIsSampleExact() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "half.wav")
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.WAV), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val bytes = output.readBytes()
        val info = Wav.parse(bytes.copyOfRange(0, Wav.HEADER_BYTES))
        assertNotNull(info)
        assertEquals(rate, info!!.sampleRate)
        assertEquals(channels, info.channels)
        assertEquals(frames / 2 * channels * 2L, info.dataBytes)
        val written = ShortArray(frames / 2 * channels)
        ByteBuffer.wrap(bytes, Wav.HEADER_BYTES, written.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(written)
        assertArrayEquals(samples.copyOfRange(frames / 2 * channels, samples.size), written)

        // And a player sees the same thing.
        val sound = TestMedia.describe(output).format("audio/")
        assertNotNull(sound)
        assertEquals(rate, sound!!.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertEquals(channels, sound.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        assertTrue(sound.getLong(MediaFormat.KEY_DURATION) in 499_000L..501_000L)
        assertNull(ExportCheck.problem(output, expectPicture = false))
    }

    @Test
    fun anEditExportedAsFlacIsSampleExactAndKnowsItsLength() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "half.flac")
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.FLAC), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        // The file opens as FLAC and says what it holds, its length included.
        val header = output.inputStream().use { stream -> ByteArray(Flac.HEADER_BYTES).also { stream.read(it) } }
        assertEquals(FlacInfo(rate, channels, 16, frames / 2L), Flac.describe(header))
        // It is smaller than the same sound as WAV.
        assertTrue("size ${output.length()}", output.length() < frames / 2 * channels * 2L)

        // Android's own decoder gives back exactly the samples that went in.
        val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
        assertEquals(rate, back.sampleRate)
        assertEquals(channels, back.channels)
        assertEquals(frames / 2L, back.frames)
        val read = ShortArray(frames / 2 * channels)
        back.openSource().use { it.read(0, frames / 2, read) }
        assertArrayEquals(samples.copyOfRange(frames / 2 * channels, samples.size), read)

        // And a player sees a sound of half a second.
        val sound = TestMedia.describe(output).format("audio/")
        assertNotNull(sound)
        assertTrue(sound!!.getLong(MediaFormat.KEY_DURATION) in 490_000L..510_000L)
        assertNull(ExportCheck.problem(output, expectPicture = false))
    }

    @Test
    fun anEditExportedAsMp3IsReadByAndroidsDecoderWithTheSoundInIt() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "half.mp3")
        val project = secondHalf(AudioFormat.MP3).copy(audio = AudioExportSettings(bitrateKbps = 192, format = AudioFormat.MP3))
        val outcome = AudioEditExporter(pcm).run(project, output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        // Whole frames of 1152 samples at the stated rate: the half second and what a decoder is late by.
        val mp3Frames = (frames / 2 + Mp3Encoder.DELAY + 1151) / 1152
        val exact = mp3Frames * 144_000.0 * 192 / rate
        assertTrue("size ${output.length()} for $exact", kotlin.math.abs(output.length() - exact) < 1.0)
        val start = output.inputStream().use { stream -> ByteArray(4).also { stream.read(it) } }
        assertEquals(0xFF.toByte(), start[0])
        assertEquals(0xFB.toByte(), start[1])
        // The two sides are the same tone, one half as loud as the other: most frames carry the
        // sides' sum and difference, which the decoder below has to take apart again.
        val bytes = output.readBytes()
        var at = 0
        var all = 0
        var joined = 0
        while (at + 4 <= bytes.size) {
            all++
            if ((bytes[at + 3].toInt() shr 4) and 3 == 2) joined++
            at += 144_000 * 192 / rate + ((bytes[at + 2].toInt() shr 1) and 1)
        }
        assertEquals(mp3Frames, all)
        assertTrue("$joined of $all frames carry sum and difference", joined > all / 2)

        // Android's own decoder, which had no part in making it, reads the tone back: the same
        // pitch, as loud on each side as it went in. A decoder may or may not leave out its own run-in.
        val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
        assertEquals(rate, back.sampleRate)
        assertEquals(channels, back.channels)
        assertTrue("decoded ${back.frames} frames", back.frames in frames / 2L..mp3Frames * 1152L)
        val read = ShortArray((back.frames * channels).toInt())
        back.openSource().use { it.read(0, back.frames.toInt(), read) }
        val left = ShortArray(back.frames.toInt()) { read[it * channels] }
        val right = ShortArray(back.frames.toInt()) { read[it * channels + 1] }
        assertEquals(440.0, hertz(left), 3.0)
        assertTrue("loudest on the left ${loudest(left)}", loudest(left) in 15_200..16_800)
        assertTrue("loudest on the right ${loudest(right)}", loudest(right) in 7_500..8_500)

        // And a player sees a sound of half a second, to the frame.
        val sound = TestMedia.describe(output).format("audio/")
        assertNotNull(sound)
        assertEquals(rate, sound!!.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertTrue("length ${sound.getLong(MediaFormat.KEY_DURATION)}", sound.getLong(MediaFormat.KEY_DURATION) in 480_000L..620_000L)
        assertNull(ExportCheck.problem(output, expectPicture = false))
    }

    @Test
    fun aSoundAnMp3CannotHoldIsRefusedWithTheReasonAndNoFile() = runBlocking {
        val output = TestMedia.scratch(context, "refused.mp3")
        val slow = secondHalf(AudioFormat.MP3).copy(audioEdit = AudioEditor.initial(22_050, 2, 22_050L))
        val outcome = AudioEditExporter(pcm).run(slow, output) {}
        assertEquals(
            ExportOutcome.Failed("MP3 files can be made from sound at 32, 44.1 or 48 kHz. This sound is at 22.05 kHz. Choose M4A, FLAC or WAV."),
            outcome,
        )
        assertTrue(!output.exists())
    }

    /** The whole tone at another tempo and pitch, as a Music Editor project. */
    private fun atSpeed(speed: SoundSpeed) = secondHalf(AudioFormat.WAV).copy(
        audioEdit = AudioEditor.setSpeed(AudioEditor.initial(rate, channels, frames.toLong()), speed),
    )

    /** The first channel of an exported WAV. */
    private fun firstChannel(file: File): ShortArray {
        val bytes = file.readBytes()
        val info = Wav.parse(bytes.copyOfRange(0, Wav.HEADER_BYTES))!!
        assertEquals(rate, info.sampleRate)
        assertEquals(channels, info.channels)
        val all = ShortArray((info.dataBytes / 2).toInt())
        ByteBuffer.wrap(bytes, Wav.HEADER_BYTES, all.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all)
        return ShortArray(all.size / channels) { all[it * channels] }
    }

    @Test
    fun theDetailsGivenAtExportAreInTheFileAndTheSoundIsWhatItWas() = runBlocking {
        decoded()
        val tags = SoundTags("Morning song", "Ana Café", "夜の歌")
        // Every kind is looked at before anything is said, so that one run says all of it.
        val misread = mutableListOf<String>()
        for (format in listOf(AudioFormat.MP3, AudioFormat.M4A, AudioFormat.FLAC, AudioFormat.WAV)) {
            val output = TestMedia.scratch(context, "details.${format.extension}")
            val project = secondHalf(format).copy(audio = AudioExportSettings(192, format, tags))
            val outcome = AudioEditExporter(pcm).run(project, output) {}
            assertTrue("$format export: $outcome", outcome is ExportOutcome.Done)
            // Nothing to know about the file: its details are in it.
            assertEquals("$format", "", (outcome as ExportOutcome.Done).note)
            assertNull("$format", ExportCheck.problem(output, expectPicture = false))

            // The sound is what it is without details: Android's decoder reads the half second, FLAC and WAV to the sample.
            val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
                is DecodeResult.Ok -> result.audio
                is DecodeResult.Failed -> throw AssertionError("$format decode failed: ${result.message}")
            }
            assertEquals("$format", rate, back.sampleRate)
            assertEquals("$format", channels, back.channels)
            if (format == AudioFormat.MP3) {
                assertTrue("$format decoded ${back.frames} frames", back.frames >= frames / 2L)
            } else if (format == AudioFormat.M4A) {
                // AAC works in blocks of 1024 frames, begins 2048 frames late and is given silence after its
                // end so that the end comes out (M4aEndsTest measures where the sound lies).
                assertTrue("$format decoded ${back.frames} frames", back.frames in rate * 50L / 100..rate * 70L / 100)
            } else {
                assertEquals("$format", frames / 2L, back.frames)
                val read = ShortArray(frames / 2 * channels)
                back.openSource().use { it.read(0, frames / 2, read) }
                assertArrayEquals("$format", samples.copyOfRange(frames / 2 * channels, samples.size), read)
            }

            if (format == AudioFormat.WAV) {
                // Android does not read a WAV file's details; they are there as the format has them,
                // after the sound, and the file's own length counts them in.
                val bytes = output.readBytes()
                val details = SoundTagWriter.wavInfo(tags)
                assertArrayEquals(details, bytes.copyOfRange(bytes.size - details.size, bytes.size))
                val said = (0 until 4).fold(0L) { sum, i -> sum or ((bytes[4 + i].toLong() and 0xFF) shl (8 * i)) }
                assertEquals(bytes.size - 8L, said)
            } else {
                // Android's own reader of a file's details, which its media library and other players go by.
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(output.path)
                    val read = listOf(
                        "title" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                        "artist" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                        "album" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    )
                    val given = listOf(tags.title, tags.artist, tags.album)
                    read.forEachIndexed { i, (what, got) ->
                        if (got != given[i]) misread += "$format $what: wanted <${given[i]}>, read <$got> ${codes(got)}"
                    }
                } finally {
                    reader.release()
                }
            }
        }
        assertTrue(misread.joinToString("; "), misread.isEmpty())
    }

    /** A text's letters as numbers, which a log cannot garble. */
    private fun codes(text: String?): String =
        text?.map { "%04X".format(it.code) }?.joinToString(",", "[", "]") ?: "nothing"

    /** The pitch of a plain tone, counted from where it crosses upwards through nothing; the ends are left out. */
    private fun hertz(sound: ShortArray): Double {
        val from = sound.size / 8
        val to = sound.size - sound.size / 8
        var crossings = 0
        for (i in from + 1 until to) if (sound[i - 1] < 0 && sound[i] >= 0) crossings++
        return crossings * rate.toDouble() / (to - from)
    }

    private fun loudest(sound: ShortArray): Int = sound.maxOf { kotlin.math.abs(it.toInt()) }

    @Test
    fun anEditAtTwiceTheTempoIsHalfAsLongAtTheSamePitch() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "fast.wav")
        val outcome = AudioEditExporter(pcm).run(atSpeed(SoundSpeed(2f, 0f)), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        assertEquals(500L, (outcome as ExportOutcome.Done).durationMs)

        val sound = firstChannel(output)
        assertEquals(frames / 2, sound.size)
        // Still the tone that went in (440 Hz), and about as loud (16 000 of 32 767).
        assertEquals(440.0, hertz(sound), 6.0)
        assertTrue("loudest ${loudest(sound)}", loudest(sound) in 12_000..20_000)
        assertNull(ExportCheck.problem(output, expectPicture = false))
    }

    @Test
    fun anEditAnOctaveUpIsAsLongAndTwiceAsHigh() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "high.wav")
        val outcome = AudioEditExporter(pcm).run(atSpeed(SoundSpeed(1f, 12f)), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val sound = firstChannel(output)
        assertEquals(frames, sound.size)
        assertEquals(880.0, hertz(sound), 12.0)
        assertTrue("loudest ${loudest(sound)}", loudest(sound) in 12_000..20_000)
    }

    /** How loud the middle of a sound is (root mean square). */
    private fun loudness(sound: ShortArray): Double {
        val from = sound.size / 4
        val to = sound.size * 3 / 4
        var sum = 0.0
        for (i in from until to) sum += sound[i].toDouble() * sound[i]
        return kotlin.math.sqrt(sum / (to - from))
    }

    private fun largestStep(sound: ShortArray): Int = (1 until sound.size).maxOf { kotlin.math.abs(sound[it] - sound[it - 1]) }

    private suspend fun exported(project: Project, name: String): ShortArray {
        val output = TestMedia.scratch(context, name)
        val outcome = AudioEditExporter(pcm).run(project, output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        return firstChannel(output)
    }

    @Test
    fun anEditsEqualizerIsInTheExportedSound() = runBlocking {
        // A tone at the middle of the 1 kHz band, with that band turned down by 12 dB: a quarter as loud.
        val file = TestMedia.scratch(context, "tone-1k.wav")
        val tone = TestMedia.toneSamples(frames, rate, channels, hertz = 1_000.0)
        TestMedia.writeWav(file, tone, rate, channels)
        val opened = pcm.open(Uri.fromFile(file).toString())
        assertTrue("decode: $opened", opened is DecodeResult.Ok)
        val bands = List(10) { if (it == 5) -12f else 0f }
        val project = secondHalf(AudioFormat.WAV).copy(
            clips = listOf(Clip("source", Uri.fromFile(file).toString(), "tone-1k.wav", 1_000, 0, 1_000)),
            audioEdit = AudioEditor.setTone(AudioEditor.initial(rate, channels, frames.toLong()), EffectSettings(bandGainsDb = bands)),
        )
        val sound = exported(project, "quiet-band.wav")
        assertEquals(frames, sound.size)
        val before = ShortArray(frames) { tone[it * channels] }
        assertEquals(0.25, loudness(sound) / loudness(before), 0.03)
        assertEquals(1_000.0, hertz(sound), 10.0)
    }

    @Test
    fun aSmoothedCutHasNoStepInTheExportedSound() = runBlocking {
        decoded()
        // Cut from a crest of the tone to a trough: a step of nearly the whole height.
        val cut = AudioEditor.delete(AudioEditor.initial(rate, channels, frames.toLong()), 1_028, 2_080)
        val plain = exported(secondHalf(AudioFormat.WAV).copy(audioEdit = cut), "cut-plain.wav")
        val smooth = exported(secondHalf(AudioFormat.WAV).copy(audioEdit = AudioEditor.setSmoothCuts(cut, true)), "cut-smooth.wav")
        assertEquals(frames - 1_052, plain.size)
        assertEquals(plain.size, smooth.size)
        assertTrue("plain step ${largestStep(plain)}", largestStep(plain) > 30_000)
        // The tone's own steepest step is about a thousand; the crossing adds little to it.
        assertTrue("smoothed step ${largestStep(smooth)}", largestStep(smooth) < 1_500)
        // Only the five thousandths of a second before the cut are touched.
        val reach = rate * 5 / 1_000
        assertArrayEquals(plain.copyOfRange(0, 1_028 - reach), smooth.copyOfRange(0, 1_028 - reach))
        assertArrayEquals(plain.copyOfRange(1_028, plain.size), smooth.copyOfRange(1_028, smooth.size))
    }

    /** A second sound to join: half a second of a higher tone, in one channel at half the rate. */
    private fun secondSound(): Pair<File, AudioPart> {
        val file = TestMedia.scratch(context, "tone-high.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(rate / 4, rate / 2, 1, hertz = 880.0), rate / 2, 1)
        return file to AudioPart(Uri.fromFile(file).toString(), "tone-high.wav", rate / 2, 1, rate / 4L)
    }

    private fun firstPart() = AudioPart(Uri.fromFile(source).toString(), "tone.wav", rate, channels, frames.toLong())

    @Test
    fun twoSoundsOfDifferentKindsAreJoinedIntoOne() = runBlocking {
        val (_, high) = secondSound()
        val joined = AudioEditor.appendSource(AudioEditor.initial(rate, channels, frames.toLong()), listOf(firstPart()), high)
        val output = TestMedia.scratch(context, "joined.wav")
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.WAV).copy(audioEdit = joined), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        // One second of the first, then half a second of the second at the first's rate and in both channels.
        val bytes = output.readBytes()
        val info = Wav.parse(bytes.copyOfRange(0, Wav.HEADER_BYTES))!!
        assertEquals(rate, info.sampleRate)
        assertEquals(channels, info.channels)
        assertEquals((frames + frames / 2) * channels * 2L, info.dataBytes)
        val all = ShortArray((info.dataBytes / 2).toInt())
        ByteBuffer.wrap(bytes, Wav.HEADER_BYTES, all.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all)
        // The first sound is there exactly as it was.
        assertArrayEquals(samples, all.copyOfRange(0, samples.size))
        val left = ShortArray(frames / 2) { all[(frames + it) * channels] }
        val right = ShortArray(frames / 2) { all[(frames + it) * channels + 1] }
        assertEquals(880.0, hertz(left), 10.0)
        assertArrayEquals(left, right)
        // As loud as it was made (16 000 of 32 767 at its crests).
        assertTrue("loudest ${loudest(left)}", loudest(left) in 15_000..17_000)
    }

    @Test
    fun aJoinedSoundThatHasChangedIsRefusedByName() = runBlocking {
        val (_, high) = secondSound()
        // The project remembers the second sound one frame shorter than the file now is.
        val remembered = high.copy(frames = high.frames - 2)
        val joined = AudioEditor.appendSource(AudioEditor.initial(rate, channels, frames.toLong()), listOf(firstPart()), remembered)
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.WAV).copy(audioEdit = joined), TestMedia.scratch(context, "refused.wav")) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Failed && outcome.message.contains("tone-high.wav") && outcome.message.contains("has changed"))
    }

    @Test
    fun aSecondSoundIsMixedUnderTheFirstFromWhereItIsPut() = runBlocking {
        val (_, high) = secondSound()
        // Half a second in, at half its loudness, without fades: the higher tone under the second half.
        val under = AudioEditor.setUnder(AudioEditor.initial(rate, channels, frames.toLong()), UnderTrack(high, startFrame = frames / 2L, level = 0.5f, fades = false))
        val output = TestMedia.scratch(context, "under.wav")
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.WAV).copy(audioEdit = under), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val bytes = output.readBytes()
        val info = Wav.parse(bytes.copyOfRange(0, Wav.HEADER_BYTES))!!
        // The sound is as long as it was.
        assertEquals(frames * channels * 2L, info.dataBytes)
        val all = ShortArray((info.dataBytes / 2).toInt())
        ByteBuffer.wrap(bytes, Wav.HEADER_BYTES, all.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all)
        // Before the second sound begins, nothing is changed.
        assertArrayEquals(samples.copyOfRange(0, samples.size / 2), all.copyOfRange(0, samples.size / 2))
        // From there on, what was added to each channel is the second sound: its pitch, half its 16 000, the same in both.
        val addedLeft = ShortArray(frames / 2) { (all[(frames / 2 + it) * channels] - samples[(frames / 2 + it) * channels]).toShort() }
        val addedRight = ShortArray(frames / 2) { (all[(frames / 2 + it) * channels + 1] - samples[(frames / 2 + it) * channels + 1]).toShort() }
        assertEquals(880.0, hertz(addedLeft), 10.0)
        assertTrue("loudest added ${loudest(addedLeft)}", loudest(addedLeft) in 7_400..8_600)
        assertArrayEquals(addedLeft, addedRight)

        // A sound under the edit that has changed since is refused by name, like any other file of it.
        val changed = AudioEditor.setUnder(AudioEditor.initial(rate, channels, frames.toLong()), UnderTrack(high.copy(frames = high.frames - 2)))
        val refused = AudioEditExporter(pcm).run(secondHalf(AudioFormat.WAV).copy(audioEdit = changed), TestMedia.scratch(context, "under-refused.wav")) {}
        assertTrue("export: $refused", refused is ExportOutcome.Failed && refused.message.contains("tone-high.wav") && refused.message.contains("has changed"))
    }

    @Test
    fun anEditExportedAsM4aOpensWithTheRightShape() = runBlocking {
        decoded()
        val output = TestMedia.scratch(context, "half.m4a")
        val outcome = AudioEditExporter(pcm).run(secondHalf(AudioFormat.M4A), output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)

        val sound = TestMedia.describe(output).format("audio/")
        assertNotNull(sound)
        assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, sound!!.getString(MediaFormat.KEY_MIME))
        assertEquals(rate, sound.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertEquals(channels, sound.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        // AAC works in blocks of 1024 frames; the file is the half second, the 2048 frames the encoder is
        // late by where it hands them over, and the silence fed after the sound so that its end comes out.
        val length = sound.getLong(MediaFormat.KEY_DURATION)
        assertTrue("length $length", length in 560_000L..680_000L)
        assertNull(ExportCheck.problem(output, expectPicture = false))
        assertNotNull(ExportCheck.problem(output, expectPicture = true))
    }

    @Test
    fun aSourceThatChangedSinceTheProjectWasMadeIsRefused() = runBlocking {
        decoded()
        val project = secondHalf(AudioFormat.WAV)
        // The same address now holds a longer sound.
        TestMedia.writeWav(source, TestMedia.toneSamples(frames * 2, rate, channels), rate, channels)
        val output = TestMedia.scratch(context, "changed.wav")
        when (val outcome = AudioEditExporter(pcm).run(project, output) {}) {
            is ExportOutcome.Failed -> assertTrue(outcome.message, outcome.message.contains("changed"))
            is ExportOutcome.Done -> fail("an edit was applied to a file it was not made from")
        }
    }

    @Test
    fun aFileThatIsNotSoundIsReportedNotCrashedOn() = runBlocking {
        val junk = TestMedia.scratch(context, "junk.mp3").apply { writeBytes(ByteArray(4_096) { (it * 31).toByte() }) }
        val result = pcm.open(Uri.fromFile(junk).toString())
        assertTrue("$result", result is DecodeResult.Failed)
        val missing = pcm.open(Uri.fromFile(File(junk.parentFile, "nothing-here.wav")).toString())
        assertTrue("$missing", missing is DecodeResult.Failed)
    }

    @Test
    fun theExportCheckRejectsEmptyAndBrokenFiles() {
        val empty = TestMedia.scratch(context, "empty.mp4").apply { writeBytes(ByteArray(0)) }
        val junk = TestMedia.scratch(context, "junk.mp4").apply { writeBytes(ByteArray(10_000) { (it * 7).toByte() }) }
        assertNotNull(ExportCheck.problem(empty, expectPicture = true))
        assertNotNull(ExportCheck.problem(junk, expectPicture = true))
        assertNotNull(ExportCheck.problem(File(empty.parentFile, "never-written.mp4"), expectPicture = false))
        // A sound file is not a video.
        assertNotNull(ExportCheck.problem(source, expectPicture = true))
        assertNull(ExportCheck.problem(source, expectPicture = false))
    }
}
