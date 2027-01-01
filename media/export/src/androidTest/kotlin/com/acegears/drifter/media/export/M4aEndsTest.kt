package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaFormat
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A question, not yet a test: where the sound of an M4A export begins and ends when Android
 * decodes it again. Half a second came back 546 frames short on Android 11 to 15 and whole
 * or longer on 8.0 to 10, 16 and 17. Here a sound has a short loud burst at its very start
 * and at its very end and nothing between, so that what comes back says how late the start
 * is and whether the end is there: for a length that is no whole number of the encoder's
 * blocks, for one that is, and for one with silence after its last burst.
 */
@RunWith(AndroidJUnit4::class)
class M4aEndsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rate = 44_100
    private val channels = 2
    private val burst = 441
    private val pcm = PcmStore(context)

    @Test
    fun whereAnM4aExportBeginsAndEnds() = runBlocking {
        pcm.clear()
        val said = mutableListOf<String>()
        // A name, the file's frames, and the frame its last burst ends at.
        for ((name, frames, sounding) in listOf(Triple("odd", 22_050, 22_050), Triple("even", 20_480, 20_480), Triple("padded", 30_242, 22_050))) {
            val samples = ShortArray(frames * channels)
            for (frame in 0 until sounding) {
                if (frame >= burst && frame < sounding - burst) continue
                val value = (sin(2 * PI * 1_000 * frame / rate) * 16_000).toInt().toShort()
                for (channel in 0 until channels) samples[frame * channels + channel] = value
            }
            val source = TestMedia.scratch(context, "ends-$name.wav")
            TestMedia.writeWav(source, samples, rate, channels)
            val uri = Uri.fromFile(source).toString()
            assertTrue("$name was not decoded", pcm.open(uri) is DecodeResult.Ok)
            val length = frames * 1000L / rate
            val project = Project(
                id = "ends-test",
                name = "Ends",
                kind = ProjectKind.AUDIO,
                createdAtMs = 0,
                updatedAtMs = 0,
                clips = listOf(Clip("source", uri, source.name, length, 0, length)),
                audio = AudioExportSettings(bitrateKbps = 192, format = AudioFormat.M4A),
                audioEdit = AudioEditor.initial(rate, channels, frames.toLong()),
            )
            val output = TestMedia.scratch(context, "ends-$name.m4a")
            val outcome = AudioEditExporter(pcm).run(project, output) {}
            assertTrue("$name export: $outcome", outcome is ExportOutcome.Done)
            val stated = TestMedia.describe(output).format("audio/")?.getLong(MediaFormat.KEY_DURATION)

            val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
                is DecodeResult.Ok -> result.audio
                is DecodeResult.Failed -> throw AssertionError("$name: the export was not decoded: ${result.message}")
            }
            val all = ShortArray((back.frames * back.channels).toInt())
            back.openSource().use { it.read(0, back.frames.toInt(), all) }
            val loud = (0 until back.frames.toInt()).filter { abs(all[it * back.channels].toInt()) > 4_000 }
            val first = loud.firstOrNull() ?: -1
            // The first burst ends within two thousand frames of its start; the last one begins after that.
            val firstEnd = loud.lastOrNull { it < first + 2_000 } ?: -1
            val lastStart = loud.firstOrNull { it >= first + 2_000 } ?: -1
            val last = if (lastStart < 0) -1 else loud.last()
            said += "$name in $frames (last burst ends $sounding): out ${back.frames}, file says ${stated}us, loud $first..$firstEnd and $lastStart..$last"
        }
        TestMedia.writeReport(context, "m4a-ends.txt", said.joinToString("\n"))
        // Not a judgement: the line is the finding, and a skipped test's reason is in every job's log.
        assumeTrue("M4A ENDS " + said.joinToString(" | "), false)
    }
}
