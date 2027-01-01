package com.acegears.drifter.media.export

import android.content.Context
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
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The end of a Video Editor export's sound is in the file. A video project's sound goes to the
 * phone's AAC encoder through Media3's Transformer, and before Android 16 that encoder keeps
 * what is still inside it when the sound ends: asked of every emulator with the sounds below,
 * the burst at a sound's very end did not come back on Android 8.0 to 15, from one clip and
 * from two joined. The remedy is the Music Editor's ([M4aEndsTest]): silence after the sound
 * ([TailSilenceProcessor]).
 *
 * A sound with a short loud burst at its very start and very end is exported as a project's
 * sound: one clip of a length that is no whole number of the encoder's blocks, one of a
 * length that is, two clips joined, and a clip whose loudness was changed (which has a second
 * processor before the silence).
 */
@RunWith(AndroidJUnit4::class)
class VideoSoundEndsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)
    private val pcm = PcmStore(context)
    private val burst = 441

    private class Case(val name: String, val clips: List<Clip>, val frames: Int)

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
    fun theLastOfAVideoExportsSoundIsInTheFile() = runBlocking {
        pcm.clear()
        // Lengths that are whole milliseconds, so that a clip is the whole file to the frame.
        val odd = bursts("video-ends-odd.wav", 22_050, 44_100)
        val even = bursts("video-ends-even.wav", 24_576, 48_000)
        fun clip(id: String, file: File, ms: Long) = Clip(id, Uri.fromFile(file).toString(), file.name, ms, 0, ms)
        val cases = listOf(
            Case("one", listOf(clip("a", odd, 500)), 22_050),
            Case("even", listOf(clip("a", even, 512)), 24_576),
            Case("joined", listOf(clip("a", odd, 500), clip("b", odd, 500)), 44_100),
            // Half as loud is still well over the mark a burst is known by.
            Case("quieter", listOf(clip("a", odd, 500).copy(volume = 0.5f)), 22_050),
        )
        // Every case is looked at before anything is said, so that one run says all of it.
        val found = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        for (case in cases) {
            val project = Project("video-ends-test", "Ends", ProjectKind.VIDEO, 0, 0, clips = case.clips, output = ExportOutput.AUDIO_ONLY)
            val output = TestMedia.scratch(context, "video-ends-${case.name}.m4a")
            val began = System.currentTimeMillis()
            val outcome = withTimeout(180_000) { engine.run(project, output) {} }
            ExportEvidence.note(context, "video-ends-${case.name}", outcome, began)
            assertTrue("${case.name} export: $outcome", outcome is ExportOutcome.Done)

            val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
                is DecodeResult.Ok -> result.audio
                is DecodeResult.Failed -> throw AssertionError("${case.name}: the export was not decoded: ${result.message}")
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
            found += "${case.name} in ${case.frames}: out ${back.frames}, loud from $first, last burst $lastStart..$last"

            // The start is late by what the encoder holds back at most (a file may say to leave that out).
            if (first !in 0..2_048 + 64) wrong += "${case.name}: the sound begins at $first"
            // The last burst begins and ends where the sound's length puts it, counted from the first one.
            val wantedStart = first + case.frames - burst
            val wantedEnd = first + case.frames - 1
            if (lastStart !in wantedStart - 48..wantedStart + 48) wrong += "${case.name}: the last burst begins at $lastStart, not $wantedStart"
            // A burst rings on a little in what an encoder makes of it.
            if (last !in wantedEnd - 48..wantedEnd + 256) wrong += "${case.name}: the last burst ends at $last, not $wantedEnd"
            // After the sound no more than the silence that was fed and what the encoder adds.
            val after = back.frames - (first + case.frames)
            if (after !in -64..M4A_TAIL_FRAMES + 2_048) wrong += "${case.name}: $after frames follow the sound's end"
        }
        TestMedia.writeReport(context, "video-sound-ends.txt", found.joinToString("\n"))
        assertTrue("$wrong; $found", wrong.isEmpty())
    }
}
