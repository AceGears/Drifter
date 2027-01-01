package com.acegears.drifter.app

import android.content.Context
import android.net.Uri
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
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqBands
import com.acegears.drifter.media.playback.AudioEffectsController
import com.acegears.drifter.media.playback.DrifterRenderers
import com.acegears.drifter.media.playback.VisualizerTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the equalizer's settings do to the sound the player puts out, measured where the
 * visualizers listen: after the effects, in a player of the test's own built on the app's
 * own sound path (`DrifterRenderers`). The chain's arithmetic is unit-tested; this says that
 * the player on a phone runs it, with the settings the screen writes.
 *
 * The sound is a tone at 1 kHz, the middle of one of the ten bands: its left side at 16 000
 * of 32 768 and its right at half that. What is read is the largest sample of the two sides
 * mixed, as the visualizers hear them.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(markerClass = [UnstableApi::class])
class EqualizerSoundTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val rate = 44_100
    private val left = 16_000f / 32_768f
    private val right = 8_000f / 32_768f
    private val asRecorded = (left + right) / 2
    private val oneKilohertz = EqBands.FREQUENCIES.indexOf(1_000.0)

    private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    private fun bands(index: Int, gain: Float): List<Float> = List(EqBands.COUNT) { if (it == index) gain else 0f }

    /** Plays the tone once for each of [settings], in order; the middle level heard with each. */
    private fun heard(vararg settings: EffectSettings): List<Float> {
        val tone = TestMedia.scratch(context, "Drifter test equalizer tone.wav")
        TestMedia.writeWav(tone, TestMedia.toneSamples(rate * 5 / 2, rate, 2, hertz = 1_000.0), rate, 2)
        val effects = AudioEffectsController(UserPreferencesRepository(context))
        val tap = VisualizerTap()
        val levels = ArrayList<Float>()
        try {
            // The controller reads the saved settings on a thread of its own; what is set here comes after.
            Thread.sleep(1_000)
            tap.acquire()
            for (setting in settings) {
                effects.update { setting }
                var player: ExoPlayer? = null
                try {
                    instrumentation.runOnMainSync {
                        player = ExoPlayer.Builder(context, DrifterRenderers(context, effects, tap)).build().also {
                            it.setMediaItem(MediaItem.fromUri(Uri.fromFile(tone)))
                            it.prepare()
                            it.play()
                        }
                    }
                    val readings = ArrayList<Float>()
                    val frame = AnalysisFrame()
                    var state = Player.STATE_IDLE
                    var error: String? = null
                    val deadline = System.currentTimeMillis() + 30_000
                    while (state != Player.STATE_ENDED && error == null && System.currentTimeMillis() < deadline) {
                        var position = 0L
                        instrumentation.runOnMainSync {
                            val playing = player!!
                            position = playing.currentPosition
                            state = playing.playbackState
                            error = playing.playerError?.errorCodeName
                        }
                        // The middle of the tone: clear of its start, where the filters settle, and of its end.
                        if (position in 700..1_900 && tap.read(System.nanoTime(), frame)) readings.add(frame.peak)
                        Thread.sleep(40)
                    }
                    assertNull("the player failed with $setting: $error", error)
                    assertEquals("the tone did not play to its end with $setting", Player.STATE_ENDED, state)
                    assertTrue("too little was heard with $setting: ${readings.size} readings", readings.size >= 8)
                    levels += median(readings)
                } finally {
                    instrumentation.runOnMainSync { player?.release() }
                }
            }
            return levels
        } finally {
            tap.release()
            // What this controller was told is saved like any change: leave the saved settings as nobody's.
            effects.update { EffectSettings() }
            Thread.sleep(900)
            tone.delete()
        }
    }

    @Test
    fun switchedOffOrOnAndFlatTheSoundIsAsRecorded() {
        val (off, flat) = heard(EffectSettings(enabled = false), EffectSettings(enabled = true))
        assertEquals("switched off", asRecorded, off, 0.02f)
        assertEquals("switched on, everything at nought", asRecorded, flat, 0.02f)
    }

    @Test
    fun aBandTurnedDownQuietensItsOwnPitchAndLeavesAPitchFarFromItAlone() {
        val (own, far, switchedOff) = heard(
            EffectSettings(enabled = true, bandGainsDb = bands(oneKilohertz, -12f)),
            EffectSettings(enabled = true, bandGainsDb = bands(1, -12f)),
            EffectSettings(enabled = false, bandGainsDb = bands(oneKilohertz, -12f)),
        )
        // -12 dB is a quarter.
        assertEquals("the 1 kHz band at -12 dB", asRecorded * 0.2512f, own, 0.012f)
        assertEquals("the 62 Hz band at -12 dB, four octaves below the tone", asRecorded, far, 0.02f)
        assertEquals("the same band with the equalizer switched off", asRecorded, switchedOff, 0.02f)
    }

    @Test
    fun thePreampAndTheBalanceDoWhatTheySay() {
        val (halved, toTheLeft, toTheRight) = heard(
            EffectSettings(enabled = true, preampDb = -6f),
            EffectSettings(enabled = true, balance = -1f),
            EffectSettings(enabled = true, balance = 1f),
        )
        // -6 dB is half, all but a hair.
        assertEquals("the preamp at -6 dB", asRecorded * 0.5012f, halved, 0.015f)
        // Full to one side, the other side is silent: what is left is that side's half of the mix.
        assertEquals("the balance full to the left", left / 2, toTheLeft, 0.015f)
        assertEquals("the balance full to the right", right / 2, toTheRight, 0.012f)
    }
}
