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
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A question, not yet a test: what Android makes of an M4A file that says where its sound
 * begins and ends. An M4A export begins with 2048 frames of the encoder's own silence and ends
 * with the silence Drifter feeds it ([M4aEndsTest]); a list of edits in the file's index
 * ([M4aDetails.trim]) tells a player to leave both out. ffmpeg goes by it. Here the file is
 * asked of Android's own readers before anything in the app writes such a list: what the
 * extractor says of the track (its length, and the frames to drop at each end), what the
 * library's reader says its length is, and what a decoder given the extractor's description
 * hands back.
 */
@RunWith(AndroidJUnit4::class)
class M4aEditsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val burst = 441
    private val pcm = PcmStore(context)

    private class Heard(val frames: Long, val first: Int, val last: Int) {
        override fun toString() = "$frames frames, loud $first..$last"
    }

    private suspend fun heard(file: File): Heard {
        pcm.clear()
        val back = when (val result = pcm.open(Uri.fromFile(file).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("${file.name} was not decoded: ${result.message}")
        }
        val all = ShortArray((back.frames * back.channels).toInt())
        back.openSource().use { it.read(0, back.frames.toInt(), all) }
        val loud = (0 until back.frames.toInt()).filter { abs(all[it * back.channels].toInt()) > 4_000 }
        return Heard(back.frames, loud.firstOrNull() ?: -1, loud.lastOrNull() ?: -1)
    }

    @Test
    fun whatAndroidMakesOfAnM4aThatSaysWhereItsSoundIs() = runBlocking {
        val said = mutableListOf<String>()
        for ((name, frames, rate, channels) in listOf(Case("odd", 22_050, 44_100, 2), Case("mono", 30_001, 48_000, 1))) {
            val samples = ShortArray(frames * channels)
            for (frame in 0 until frames) {
                if (frame >= burst && frame < frames - burst) continue
                val value = (sin(2 * PI * 1_000 * frame / rate) * 16_000).toInt().toShort()
                for (channel in 0 until channels) samples[frame * channels + channel] = value
            }
            val source = TestMedia.scratch(context, "edits-$name.wav")
            TestMedia.writeWav(source, samples, rate, channels)
            val uri = Uri.fromFile(source).toString()
            pcm.clear()
            assertTrue("$name was not decoded", pcm.open(uri) is DecodeResult.Ok)
            val length = frames * 1000L / rate
            val project = Project(
                id = "edits-test",
                name = "Edits",
                kind = ProjectKind.AUDIO,
                createdAtMs = 0,
                updatedAtMs = 0,
                clips = listOf(Clip("source", uri, source.name, length, 0, length)),
                audio = AudioExportSettings(bitrateKbps = 192, format = AudioFormat.M4A),
                audioEdit = AudioEditor.initial(rate, channels, frames.toLong()),
            )
            val output = TestMedia.scratch(context, "edits-$name.m4a")
            val outcome = AudioEditExporter(pcm).run(project, output) {}
            assertTrue("$name export: $outcome", outcome is ExportOutcome.Done)
            val before = heard(output)

            val told = M4aDetails.trim(output, 2_048, frames.toLong(), rate)
            val check = ExportCheck.problem(output, expectPicture = false) ?: "ok"
            val track = TestMedia.describe(output).format("audio/")
            val drop = listOf("encoder-delay", "encoder-padding").joinToString("/") { key ->
                if (track != null && track.containsKey(key)) track.getInteger(key).toString() else "none"
            }
            val reader = MediaMetadataRetriever()
            val library = try {
                reader.setDataSource(output.path)
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            } finally {
                reader.release()
            }
            said += "$name in $frames: before $before; told $told, check $check, track says ${track?.getLong(MediaFormat.KEY_DURATION)}us and to drop $drop, library says ${library}ms, then ${heard(output)}"
        }
        TestMedia.writeReport(context, "m4a-edits.txt", said.joinToString("\n"))
        // Not a judgement: the line is the finding, and a skipped test's reason is in every job's log.
        assumeTrue("M4A EDITS " + said.joinToString(" | "), false)
    }

    private data class Case(val name: String, val frames: Int, val rate: Int, val channels: Int)
}
