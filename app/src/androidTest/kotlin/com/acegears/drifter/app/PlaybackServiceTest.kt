package com.acegears.drifter.app

import android.content.ComponentName
import android.content.Context
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.media.playback.PlaybackService
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The playback service starts, accepts this app as a controller, and does nothing unasked. */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theServiceAcceptsTheAppAndStartsSilent() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = MediaController.Builder(context, token).buildAsync().get(30, TimeUnit.SECONDS)
        try {
            var connected = false
            var playing = true
            var supportsPlayback = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                connected = controller.isConnected
                playing = controller.isPlaying
                supportsPlayback = controller.isCommandAvailable(androidx.media3.common.Player.COMMAND_PLAY_PAUSE)
            }
            assertTrue("the service refused its own app", connected)
            assertFalse("something plays without having been asked to", playing)
            assertTrue(supportsPlayback)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.release() }
        }
    }
}
