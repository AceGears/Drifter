package com.acegears.drifter.app

import android.content.ComponentName
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.playback.PauseFadePlayer
import com.acegears.drifter.media.playback.PlaybackService
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The fade at pause and play. What can be observed without ears: when a pause takes effect,
 * and what the player's volume does before and after. First on a player of the test's own
 * behind [PauseFadePlayer]; then in the app, with the setting on, through the screen and the
 * app's own playback service. Nobody has heard it.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PauseFadeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var own: ExoPlayer? = null
    private var listening: MediaController? = null
    private var launched: ActivityScenario<MainActivity>? = null
    private val title = "Drifter test pause tone"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"

    @After
    fun tidyUp() {
        onMain {
            own?.release()
            listening?.release()
        }
        if (launched != null) {
            runBlocking { UserPreferencesRepository(appContext).setPauseFadeMs(0) }
            emptyTheQueue()
            launched?.close()
            TestMedia.removeFromLibrary(appContext, mime, folder, title)
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun until(what: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!onMain(condition)) {
            assertTrue("waited $timeoutMs ms for $what", SystemClock.uptimeMillis() < deadline)
            Thread.sleep(10)
        }
    }

    /** True when each figure is no larger (or, going up, no smaller) than the one before. */
    private fun oneWay(figures: List<Float>, down: Boolean) = figures.zipWithNext().all { (a, b) -> if (down) b <= a else b >= a }

    @Test
    fun aPlayersSoundGoesDownBeforeAPauseAndComesUpAfterPlay() {
        val file = TestMedia.scratch(appContext, "pause-fade-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 30, 44_100, 2), 44_100, 2)
        val length = AtomicInteger(400)
        val volumes = Collections.synchronizedList(ArrayList<Float>())
        val fading = onMain {
            val player = ExoPlayer.Builder(appContext).build()
            own = player
            player.addListener(object : Player.Listener {
                override fun onVolumeChanged(volume: Float) {
                    volumes += volume
                }
            })
            PauseFadePlayer(player, player) { length.get() }.also {
                it.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                it.prepare()
                it.play()
            }
        }
        val player = own!!
        until("the tone to play") { player.isPlaying }
        // A track that is only now loaded starts at full loudness: the volume was not touched.
        assertEquals(emptyList<Float>(), volumes.toList())

        // Pause: the player goes on for the fade's length, its volume going down, then stops with the volume back.
        val asked = SystemClock.uptimeMillis()
        assertTrue("paused at once", onMain { fading.pause(); player.playWhenReady })
        until("the pause to take effect") { !player.playWhenReady }
        val took = SystemClock.uptimeMillis() - asked
        assertTrue("the pause took $took ms", took in 350..5_000)
        val down = volumes.toList()
        volumes.clear()
        assertTrue("on the way down: $down", down.size >= 2 && oneWay(down.dropLast(1), down = true) && down.dropLast(1).last() == 0f && down.last() == 1f)
        assertEquals(1f, onMain { player.volume }, 0f)
        assertEquals(1f, onMain { fading.getVolume() }, 0f)

        // Play: at once, from silence, up to full.
        val (goes, from) = onMain { fading.play(); player.playWhenReady to player.volume }
        assertTrue(goes)
        assertEquals(0f, from, 0f)
        until("the sound to be back up") { player.volume == 1f }
        val up = volumes.toList()
        volumes.clear()
        assertTrue("on the way up: $up", up.first() == 0f && up.last() == 1f && oneWay(up, down = false))
        until("the tone to play again") { player.isPlaying }

        // Play pressed while the sound is going down: the player never stops, and is back at full.
        onMain { fading.pause() }
        val stillGoes = onMain { fading.play(); player.playWhenReady }
        assertTrue(stillGoes)
        until("the sound to be back up after a pause was taken back") { player.volume == 1f }
        Thread.sleep(600)
        assertTrue("it paused after all", onMain { player.playWhenReady })
        volumes.clear()

        // Turned down to nothing first, as the sleep timer does: the pause is at once, and the volume asked for next is the player's.
        assertFalse(onMain { fading.setVolume(0f); fading.pause(); player.playWhenReady })
        assertEquals(1f, onMain { fading.setVolume(1f); player.volume }, 0f)

        // Without a length Play and Pause are at once and the volume is left alone.
        length.set(0)
        volumes.clear()
        assertTrue(onMain { fading.play(); player.playWhenReady })
        until("the tone to play without a fade") { player.isPlaying }
        assertFalse(onMain { fading.pause(); player.playWhenReady })
        assertEquals(emptyList<Float>(), volumes.toList())
        assertEquals(1f, onMain { player.volume }, 0f)
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun withTheSettingOnTheAppsPlayerGoesDownBeforeItPausesAndTheScreenSaysPausedAtOnce() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, title)
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "pause-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 40, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$title.wav", mime, folder)
        runBlocking { UserPreferencesRepository(appContext).setPauseFadeMs(800) }
        launched = ActivityScenario.launch(MainActivity::class.java)

        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the test tone on the music home", timeoutMs = 60_000) { shows(title) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { compose.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { says("Pause") }

        // A controller that stays connected hears what the app's player does with its volume.
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val controller = MediaController.Builder(appContext, token).buildAsync().get(30, TimeUnit.SECONDS)
        listening = controller
        val volumes = Collections.synchronizedList(ArrayList<Float>())
        onMain {
            controller.addListener(object : Player.Listener {
                override fun onVolumeChanged(volume: Float) {
                    volumes += volume
                }
            })
        }
        until("the app's player to play") { controller.isPlaying }
        Thread.sleep(1_000)
        assertEquals("before the pause", emptyList<Float>(), volumes.toList())

        // Pause, pressed on the screen: the screen says paused from the press and does not go back on it,
        // while the player goes on for the fade's length with its volume going down.
        compose.onAllNodesWithContentDescription("Pause").onFirst().performClick()
        val pressed = SystemClock.uptimeMillis()
        val flickers = ArrayList<Long>()
        while (onMain { controller.playWhenReady } && SystemClock.uptimeMillis() - pressed < 10_000) {
            if (says("Pause")) flickers += SystemClock.uptimeMillis() - pressed
            Thread.sleep(20)
        }
        val took = SystemClock.uptimeMillis() - pressed
        assertFalse("still playing after $took ms", onMain { controller.playWhenReady })
        assertTrue("the pause took $took ms", took >= 500)
        assertEquals("the screen said Pause again at (ms after the press)", emptyList<Long>(), flickers)
        until("the volume to be back at full") { controller.volume == 1f }
        val heard = volumes.toList()
        assertTrue("the volume on the way: $heard", heard.any { it < 0.5f } && heard.last() == 1f)
        compose.waitFor("the screen to say Play") { !says("Pause") && says("Play") }

        // Play again on the screen: it plays, and ends at full volume.
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing again") { says("Pause") }
        until("the app's player to play again") { controller.isPlaying }
        until("full volume after Play") { controller.volume == 1f }
    }
}
