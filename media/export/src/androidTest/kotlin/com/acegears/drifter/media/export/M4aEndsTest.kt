package com.acegears.drifter.media.export

import android.content.Context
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
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole of a sound is in its M4A export, to its last frame. A sound has a short loud burst
 * at its very start and at its very end and nothing between; what Android decodes from the
 * export says where each lies.
 *
 * This began as a question to every emulator. The answer: the sound begins 2050 frames into
 * what is decoded on all of them (the encoder's own lateness), and from Android 8.0 to 15 the
 * last burst was not there at all: the encoder did not hand over what was still inside it at
 * the end, so the end of every file was missing: 36 ms of half a second on Android 8.0 to 10
 * and 59 ms on 11 to 15. With silence after the burst it came back on every version, which is the remedy
 * ([M4A_TAIL_FRAMES]).
 */
@RunWith(AndroidJUnit4::class)
class M4aEndsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val burst = 441
    private val pcm = PcmStore(context)

    private class Case(val name: String, val frames: Int, val rate: Int, val channels: Int)

    @Test
    fun theLastOfASoundIsInItsM4aExport() = runBlocking {
        pcm.clear()
        // A length that is no whole number of the encoder's blocks of 1024, one that is, and another kind of sound.
        val cases = listOf(Case("odd", 22_050, 44_100, 2), Case("even", 20_480, 44_100, 2), Case("mono", 30_001, 48_000, 1))
        // Every case is looked at before anything is said, so that one run says all of it.
        val found = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        for (case in cases) {
            val samples = ShortArray(case.frames * case.channels)
            for (frame in 0 until case.frames) {
                if (frame >= burst && frame < case.frames - burst) continue
                val value = (sin(2 * PI * 1_000 * frame / case.rate) * 16_000).toInt().toShort()
                for (channel in 0 until case.channels) samples[frame * case.channels + channel] = value
            }
            val source = TestMedia.scratch(context, "ends-${case.name}.wav")
            TestMedia.writeWav(source, samples, case.rate, case.channels)
            val uri = Uri.fromFile(source).toString()
            assertTrue("${case.name} was not decoded", pcm.open(uri) is DecodeResult.Ok)
            val length = case.frames * 1000L / case.rate
            val project = Project(
                id = "ends-test",
                name = "Ends",
                kind = ProjectKind.AUDIO,
                createdAtMs = 0,
                updatedAtMs = 0,
                clips = listOf(Clip("source", uri, source.name, length, 0, length)),
                audio = AudioExportSettings(bitrateKbps = 192, format = AudioFormat.M4A),
                audioEdit = AudioEditor.initial(case.rate, case.channels, case.frames.toLong()),
            )
            val output = TestMedia.scratch(context, "ends-${case.name}.m4a")
            val outcome = AudioEditExporter(pcm).run(project, output) {}
            assertTrue("${case.name} export: $outcome", outcome is ExportOutcome.Done)

            val back = when (val result = pcm.open(Uri.fromFile(output).toString())) {
                is DecodeResult.Ok -> result.audio
                is DecodeResult.Failed -> throw AssertionError("${case.name}: the export was not decoded: ${result.message}")
            }
            val all = ShortArray((back.frames * back.channels).toInt())
            back.openSource().use { it.read(0, back.frames.toInt(), all) }
            val loud = (0 until back.frames.toInt()).filter { abs(all[it * back.channels].toInt()) > 4_000 }
            val first = loud.firstOrNull() ?: -1
            // The first burst ends within two thousand frames of its start; the last one begins after that.
            val lastStart = loud.firstOrNull { it >= first + 2_000 } ?: -1
            val last = if (lastStart < 0) -1 else loud.last()
            found += "${case.name} in ${case.frames}: out ${back.frames}, first burst from $first, last burst $lastStart..$last"

            // The start is late by what the encoder holds back, and no more than two of its blocks.
            if (first !in 0..2_048 + 64) wrong += "${case.name}: the sound begins at $first"
            // The last burst begins and ends where the sound's length puts it, counted from the first one.
            val wantedStart = first + case.frames - burst
            val wantedEnd = first + case.frames - 1
            if (lastStart !in wantedStart - 48..wantedStart + 48) wrong += "${case.name}: the last burst begins at $lastStart, not $wantedStart"
            // A burst rings on a little in what an encoder makes of it.
            if (last !in wantedEnd - 48..wantedEnd + 256) wrong += "${case.name}: the last burst ends at $last, not $wantedEnd"
            // All of the sound is there, and after it no more than the silence that was fed and what the encoder adds.
            val after = back.frames - (first + case.frames)
            if (after !in 0..M4A_TAIL_FRAMES + 2_048) wrong += "${case.name}: $after frames follow the sound's end"
        }
        assertTrue("$wrong; $found", wrong.isEmpty())
    }
}
