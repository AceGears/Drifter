package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioExportSettings
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A sound project whose file is no longer where it was: the project says which file, takes
 * that same sound from another place, refuses any other sound with the reason, and the
 * export is then what it would have been. The files are only read.
 */
@RunWith(AndroidJUnit4::class)
class SoundRelinkTest {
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
        source = TestMedia.scratch(context, "relink-tone.wav")
        TestMedia.writeWav(source, samples, rate, channels)
    }

    private fun address(file: File) = Uri.fromFile(file).toString()

    @Test
    fun aMovedFileIsTakenAgainAndAnotherSoundIsNot() = runBlocking {
        // The second half of the tone, made while the file was where the project says.
        val project = Project(
            id = "relink-test",
            name = "Second half",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("source", address(source), "relink-tone.wav", 1_000, 0, 1_000)),
            audio = AudioExportSettings(bitrateKbps = 128, format = AudioFormat.WAV),
            audioEdit = AudioEditor.delete(AudioEditor.initial(rate, channels, frames.toLong()), 0, frames / 2L),
        )
        val part = AudioSources.of(project).single()
        assertTrue(pcm.openEdit(listOf(part), rate, channels) is EditSoundResult.Ok)

        // The file is moved. The project cannot be opened, and says for which file.
        val moved = TestMedia.scratch(context, "relink-tone-moved.wav")
        assertTrue(source.renameTo(moved))
        val before = moved.readBytes()
        val gone = pcm.openEdit(listOf(part), rate, channels)
        assertTrue("$gone", gone is EditSoundResult.Failed && gone.part == part)

        // A longer sound, a sound of another kind and nothing at all are refused, each with its reason.
        val longer = TestMedia.scratch(context, "relink-longer.wav")
        TestMedia.writeWav(longer, TestMedia.toneSamples(frames * 3, rate, channels), rate, channels)
        assertEquals(
            RelinkResult.Refused("This is not the same sound: it is 0:03 long, and the one this project was made from is 0:01 long."),
            pcm.relink(project, part, address(longer), "relink-longer.wav"),
        )
        val mono = TestMedia.scratch(context, "relink-mono.wav")
        TestMedia.writeWav(mono, TestMedia.toneSamples(rate / 2, rate / 2, 1), rate / 2, 1)
        assertEquals(
            RelinkResult.Refused("This is not the same sound: it is 22.05 kHz mono, and the one this project was made from is 44.1 kHz stereo."),
            pcm.relink(project, part, address(mono), "relink-mono.wav"),
        )
        val nothing = pcm.relink(project, part, address(File(moved.parentFile, "relink-nothing-here.wav")), "")
        assertTrue("$nothing", nothing is RelinkResult.Refused)

        // The moved file is the same sound: the project names it and keeps its cut.
        val found = pcm.relink(project, part, address(moved), "relink-tone-moved.wav")
        assertTrue("$found", found is RelinkResult.Ok)
        val relinked = (found as RelinkResult.Ok).project
        val now = AudioSources.of(relinked).single()
        assertEquals(part.copy(uri = address(moved), name = "relink-tone-moved.wav"), now)
        assertEquals(project.audioEdit!!.segments, relinked.audioEdit!!.segments)

        // And what is exported is the second half of the tone, to the sample.
        val output = TestMedia.scratch(context, "relinked.wav")
        val outcome = AudioEditExporter(pcm).run(relinked, output) {}
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        val bytes = output.readBytes()
        val written = ShortArray(frames / 2 * channels)
        ByteBuffer.wrap(bytes, Wav.HEADER_BYTES, written.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(written)
        assertArrayEquals(samples.copyOfRange(frames / 2 * channels, samples.size), written)

        // The file chosen was only read.
        assertArrayEquals(before, moved.readBytes())
    }
}
