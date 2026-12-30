package com.acegears.drifter.app

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.dsp.AnalysisFrame
import com.acegears.drifter.media.dsp.GainMode
import com.acegears.drifter.media.playback.AudioEffectsController
import com.acegears.drifter.media.playback.DrifterRenderers
import com.acegears.drifter.media.playback.VisualizerTap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Loudness between tracks, measured: two files with the same sound, one of them tagged as
 * 12 dB too loud, played one after the other through the music player's own sound path (in a
 * player made here, so that what comes out can be listened to), and the level of each read
 * where the visualizers read it. It covers the whole way: the tags in the file, the player
 * handing them over, the right figure for the right track, and the sound turned down.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(markerClass = [UnstableApi::class])
class LoudnessTagsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val rate = 44_100
    private val seconds = 3

    /** The tone's left channel at 16 000 of 32 768 and its right at half that, mixed as the visualizers hear it. */
    private val asRecorded = (16_000f + 8_000f) / 65_536f

    private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    /** Plays the tagged file and then the untagged one with [mode] set; the middle level heard of each. */
    private fun levels(mode: GainMode, asId3: Boolean = false): Pair<Float, Float> {
        val samples = TestMedia.toneSamples(rate * seconds, rate, 2)
        val tagged = TestMedia.scratch(context, "Drifter test loudness tagged.flac")
        val plain = TestMedia.scratch(context, "Drifter test loudness plain.flac")
        val figures = listOf("REPLAYGAIN_TRACK_GAIN" to "-12.04 dB", "REPLAYGAIN_TRACK_PEAK" to "0.488281")
        if (asId3) {
            // Lower case, as some tagging programs write them in an ID3 tag.
            TestMedia.writeFlac(tagged, samples, rate, 2, id3 = figures.map { it.first.lowercase() to it.second })
        } else {
            TestMedia.writeFlac(tagged, samples, rate, 2, figures)
        }
        TestMedia.writeFlac(plain, samples, rate, 2)

        val preferences = UserPreferencesRepository(context)
        runBlocking { preferences.setReplayGainMode(mode.key) }
        val tap = VisualizerTap()
        val effects = AudioEffectsController(preferences)
        var player: ExoPlayer? = null
        try {
            // The controller reads the saved settings on a thread of its own.
            Thread.sleep(1_000)
            effects.update { it.copy(enabled = false) }
            tap.acquire()
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(context, DrifterRenderers(context, effects, tap)).build().also {
                    it.setMediaItems(listOf(MediaItem.fromUri(Uri.fromFile(tagged)), MediaItem.fromUri(Uri.fromFile(plain))))
                    it.prepare()
                    it.play()
                }
            }
            val first = ArrayList<Float>()
            val second = ArrayList<Float>()
            val frame = AnalysisFrame()
            var state = Player.STATE_IDLE
            var error: String? = null
            val deadline = System.currentTimeMillis() + 40_000
            while (state != Player.STATE_ENDED && error == null && System.currentTimeMillis() < deadline) {
                var index = 0
                var position = 0L
                instrumentation.runOnMainSync {
                    val playing = player!!
                    index = playing.currentMediaItemIndex
                    position = playing.currentPosition
                    state = playing.playbackState
                    error = playing.playerError?.errorCodeName
                }
                // The middle of each track: clear of the join, where "now" in the sound is least certain.
                if (position in 800..2_200 && tap.read(System.nanoTime(), frame)) (if (index == 0) first else second).add(frame.peak)
                Thread.sleep(40)
            }
            assertNull("the player failed: $error", error)
            assertEquals("the two tracks did not play to the end", Player.STATE_ENDED, state)
            assertTrue("too little was heard: ${first.size} and ${second.size} readings", first.size >= 10 && second.size >= 10)
            return median(first) to median(second)
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            tap.release()
            runBlocking { preferences.setReplayGainMode(GainMode.OFF.key) }
            tagged.delete()
            plain.delete()
        }
    }

    @Test
    fun aTrackTaggedAsTooLoudIsTurnedDownByItsFigureAndTheNextPlaysAsItIs() {
        assumeTrue("the player has a FLAC decoder from Android 8.1", Build.VERSION.SDK_INT >= 27)
        val (tagged, plain) = levels(GainMode.TRACK)
        // -12.04 dB is a quarter.
        assertEquals("the tagged track", asRecorded / 4, tagged, 0.012f)
        assertEquals("the untagged track after it", asRecorded, plain, 0.03f)
    }

    @Test
    fun aFigureInAnId3TagOfTheKindMp3FilesCarryIsReadToo() {
        assumeTrue("the player has a FLAC decoder from Android 8.1", Build.VERSION.SDK_INT >= 27)
        val (tagged, plain) = levels(GainMode.TRACK, asId3 = true)
        assertEquals("the tagged track", asRecorded / 4, tagged, 0.012f)
        assertEquals("the untagged track after it", asRecorded, plain, 0.03f)
    }

    @Test
    fun withTheSettingOffATaggedTrackPlaysAsItIs() {
        assumeTrue("the player has a FLAC decoder from Android 8.1", Build.VERSION.SDK_INT >= 27)
        val (tagged, plain) = levels(GainMode.OFF)
        assertEquals("the tagged track", asRecorded, tagged, 0.03f)
        assertEquals("the untagged track after it", asRecorded, plain, 0.03f)
    }
}
