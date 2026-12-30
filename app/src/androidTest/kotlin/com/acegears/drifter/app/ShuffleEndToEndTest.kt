package com.acegears.drifter.app

import android.content.ContentUris
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.media3.common.MediaItem
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "Play next" with shuffle on, in the real player: the order the rule works out is tested as
 * arithmetic elsewhere; here the player is given tracks the way "Play next" gives them and
 * asked to go on, and what it goes to is read back.
 */
@RunWith(AndroidJUnit4::class)
class ShuffleEndToEndTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val prefix = "Drifter test shuffle"
    private val folder = "Music/DrifterTest"
    private val mime = "audio/x-wav"
    private val ids = ArrayList<String>()
    private var launched: ActivityScenario<MainActivity>? = null

    @Before
    fun putSevenSoundsOnThePhoneAndOpenTheApp() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
        emptyTheQueue()
        // Long enough that none ends while the test looks: forty seconds, small (one channel, 8 kHz).
        val file = TestMedia.scratch(appContext, "shuffle.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(8_000 * 40, 8_000, 1), 8_000, 1)
        for (number in 1..7) {
            ids += ContentUris.parseId(TestMedia.addToLibrary(appContext, file, "$prefix $number.wav", mime, folder)).toString()
        }
        launched = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        val scenario = launched ?: return
        onPlayer { it.shuffleModeEnabled = false }
        emptyTheQueue()
        scenario.close()
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
    }

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun underShuffleASoundAddedToPlayNextIsTheOneThePlayerGoesToNext() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        // The player is given sounds by their ids, which it looks up in the library: the library
        // has to have read the new files first.
        compose.waitFor("the player to take the first four sounds", timeoutMs = 90_000) {
            onPlayer { it.setMediaItems(ids.take(4).map(::item)) }
            Thread.sleep(1_000)
            onPlayer { it.mediaItemCount } == 4
        }
        onPlayer {
            it.shuffleModeEnabled = true
            it.prepare()
            it.play()
        }
        compose.waitFor("the player to be playing") { onPlayer { it.isPlaying } }

        // Three times, so that an order that only happened to be right is not taken for the rule
        // (left to chance, the added sound would be next about one time in five).
        for ((round, added) in ids.drop(4).withIndex()) {
            // What "Play next" does: the sound is added after the one that plays.
            onPlayer { it.addMediaItem(it.currentMediaItemIndex + 1, item(added)) }
            compose.waitFor("the queue to hold the sound added in round ${round + 1}") { onPlayer { it.mediaItemCount } == 5 + round }
            onPlayer { it.seekToNextMediaItem() }
            Thread.sleep(1_500)
            assertEquals("round ${round + 1}: the sound the player went on to", added, onPlayer { it.currentMediaItem?.mediaId })
        }
        assertEquals("shuffle was switched off on the way", true, onPlayer { it.shuffleModeEnabled })
    }
}
