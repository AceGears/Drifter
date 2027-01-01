package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A question, not yet a test: where the sound of a Video Editor export begins and ends when
 * Android decodes it again. The Music Editor's M4A export lost its last 23 to 70 ms on Android
 * 8.0 to 15, because the phone's AAC encoder keeps what is inside it when the sound ends
 * ([M4aEndsTest]). A video project's sound goes to the same kind of encoder through Media3's
 * Transformer, which may or may not see to that itself. Here a sound with a short loud burst at
 * its very start and very end is exported as a project's sound: one clip of a length that is no
 * whole number of the encoder's blocks, one of a length that is, and two clips joined.
 */
@RunWith(AndroidJUnit4::class)
class VideoSoundEndsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private val pcm = PcmStore(context)
    private val burst = 441

    /** A sound that is silent but for a burst at its very start and very end. */
    private fun bursts(name: String, frames: Int, rate: Int): File {
        val channels = 2
        val samples = ShortArray(frames * channels)
        for (frame in 0 until frames) {
            if (frame >= burst && frame < frames - burst) continue
            val value = (sin(2 * PI * 1_000 * frame / rate) * 16_000).toInt().toShort()
            for (channel in 0 until channels) samples[frame * channels + channel] = value
        }
        return TestMedia.scratch(context, name).also { TestMedia.writeWav(it, samples, rate, channels) }
    }

    @Test
    fun whereAVideoExportsSoundBeginsAndEnds() = runBlocking {
        pcm.clear()
        // Lengths that are whole milliseconds, so that a clip is the whole file to the frame.
        val odd = bursts("video-ends-odd.wav", 22_050, 44_100)
        val even = bursts("video-ends-even.wav", 24_576, 48_000)
        fun clip(id: String, file: File, ms: Long) = Clip(id, Uri.fromFile(file).toString(), file.name, ms, 0, ms)
        val cases = listOf(
            Triple("one", listOf(clip("a", odd, 500)), 22_050),
            Triple("even", listOf(clip("a", even, 512)), 24_576),
            Triple("joined", listOf(clip("a", odd, 500), clip("b", odd, 500)), 44_100),
        )
        val said = mutableListOf<String>()
        for ((name, clips, frames) in cases) {
            val project = Project("video-ends-test", "Ends", ProjectKind.VIDEO, 0, 0, clips = clips, output = ExportOutput.AUDIO_ONLY)
            val output = TestMedia.scratch(context, "video-ends-$name.m4a")
            val began = System.currentTimeMillis()
            val outcome = withTimeout(180_000) { engine.run(project, output) {} }
            ExportEvidence.note(context, "video-ends-$name", outcome, began)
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
            val last = loud.lastOrNull() ?: -1
            // Where the burst that holds the last loud frame begins: back from it while the loud frames lie close.
            var lastStart = last
            for (at in loud.asReversed()) {
                if (lastStart - at > 200) break
                lastStart = at
            }
            said += "$name in $frames at ${back.sampleRate}: out ${back.frames}, file says ${stated}us, loud from $first, last burst $lastStart..$last (whole: ${first + frames - burst}..${first + frames - 1})"
        }
        TestMedia.writeReport(context, "video-sound-ends.txt", said.joinToString("\n"))
        // Not a judgement: the line is the finding, and a skipped test's reason is in every job's log.
        assumeTrue("VIDEO SOUND ENDS " + said.joinToString(" | "), false)
    }
}
