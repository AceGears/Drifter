package com.acegears.drifter.app

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.export.ProjectStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The level meter of the Music Editor's preview, through the screen. A tone whose height is
 * known is played: the meter is silent before, reads the tone's peak while it is heard and
 * is silent again when it has ended. Turned up past full scale, the same tone is said to
 * clip while it plays and to have clipped when it has stopped, until the edit is changed.
 * The sound is a file in the app's cache, so this runs on every Android version.
 */
@RunWith(AndroidJUnit4::class)
class SoundLevelTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val store = ProjectStore(appContext)
    private val id = store.newId()
    private val name = "Drifter test level"
    private val rate = 44_100
    private var tone: File? = null

    @After
    fun tidyUp() {
        scenario?.close()
        runBlocking { store.delete(id) }
        tone?.delete()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    /** What the meter reads, as a screen reader is told it. */
    private fun meter(): String = compose.onAllNodes(hasContentDescription("Level. ", substring = true)).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "no meter"

    private val read = mutableListOf<String>()

    /** Waits for the meter to read [wanted], keeping every reading on the way; a failure says what it read. */
    private fun meterReads(what: String, wanted: String, timeoutMs: Long = 20_000, also: () -> Boolean = { true }) {
        try {
            compose.waitFor(what, timeoutMs) {
                read += meter()
                read.last() == wanted && also()
            }
        } catch (failure: AssertionError) {
            throw AssertionError("${failure.message} The meter read, in order: ${read.distinct()}")
        }
    }

    /** Presses a button of a row that scrolls sideways, with the page first brought to the line named. */
    private fun press(label: String, under: String? = null) {
        compose.onNode(hasText("never change the original file", substring = true)).performScrollTo()
        if (under == null) compose.onNode(hasContentDescription("Playhead")).performScrollTo() else compose.onNode(hasText(under)).performScrollTo()
        compose.onAllNodes(hasText(label) and hasClickAction()).onFirst().performScrollTo().performClick()
    }

    @Test
    fun theMeterReadsWhatIsHeardAndSaysWhenItClips() {
        // Three seconds of a tone 16 000 high on the left and half that on the right: its peak
        // is 6.2 dB under full scale.
        val file = TestMedia.scratch(appContext, "level-tone.wav").also { tone = it }
        TestMedia.writeWav(file, TestMedia.toneSamples(rate * 3, rate, 2), rate, 2)
        val now = System.currentTimeMillis()
        val project = Project(
            id = id,
            name = name,
            kind = ProjectKind.AUDIO,
            createdAtMs = now,
            updatedAtMs = now,
            clips = listOf(Clip("source", Uri.fromFile(file).toString(), "level-tone.wav", 3_000, 0, 3_000)),
            audioEdit = AudioEditor.initial(rate, 2, rate * 3L),
        )
        assertTrue(runBlocking { store.save(project) })

        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_EDITOR.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }
        compose.waitFor("the project in the Music Editor's list") {
            val lists = compose.onAllNodes(hasScrollToNodeAction())
            (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(name)) }.isSuccess }
        }
        compose.onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }

        // Nothing plays: the meter is there and silent.
        compose.waitFor("a silent meter before anything plays") { says("Level. Silent") }

        // The tone as it is: its peak is read while it is heard, and never anything louder.
        press("Play")
        meterReads("the tone's peak on the meter", "Level. Peak -6.2 dB")
        meterReads("the tone to end and the meter to be silent", "Level. Silent", timeoutMs = 30_000) { shows("Play") }
        val heard = read.filter { it.startsWith("Level. Peak") }.distinct()
        assertTrue("While the tone was heard the meter read $heard", heard.all { it == "Level. Peak -6.2 dB" })
        assertTrue("Clipping was said of a tone under full scale: ${read.distinct()}", read.none { it.contains("lipping") })

        // Three times louder by three decibels: the left side is past full scale and is cut off.
        repeat(3) { press("Louder", under = "Loudness and direction of everything") }
        read.clear()
        press("Play")
        meterReads("clipping said while the tone is heard", "Level. Clipping, peak 0.0 dB")
        meterReads("clipping still said when the tone has ended", "Level. Silent now. Clipping was heard", timeoutMs = 30_000) { shows("Play") }

        // The edit is changed: what was said of the sound as it was is no longer said.
        press("Quieter", under = "Loudness and direction of everything")
        compose.waitFor("a silent meter after the edit was changed") { says("Level. Silent") }
    }
}
