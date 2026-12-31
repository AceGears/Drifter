package com.acegears.drifter.app

import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A saved Music Editor project whose sound file has been moved: opened from the list, the
 * editor says which file the project was made from and offers to choose it again (Android's
 * chooser itself cannot be pressed by a test; what a chosen file leads to is SoundRelinkTest
 * in `:media:export`). The project is not changed by failing to open: with the file back
 * where it was it opens as it was saved.
 */
@RunWith(AndroidJUnit4::class)
class MissingSoundTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val store = ProjectStore(appContext)
    private val id = store.newId()
    private val name = "Drifter test missing sound"
    private val files = ArrayList<File>()

    @After
    fun tidyUp() {
        scenario?.close()
        runBlocking { store.delete(id) }
        files.forEach { it.delete() }
    }

    private fun shows(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    /** Brings a row of the home's list on screen; rows far down a lazy list do not exist until scrolled to. */
    private fun scrolledTo(text: String): Boolean {
        val lists = compose.onAllNodes(hasScrollToNodeAction())
        return (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(text)) }.isSuccess }
    }

    private fun openTheProject() {
        compose.waitFor("the project in the Music Editor's list") { scrolledTo(name) }
        compose.onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
    }

    @Test
    fun aProjectWhoseFileWasMovedSaysWhichFileAndOpensAgainOnceItIsBack() {
        val rate = 44_100
        val file = TestMedia.scratch(appContext, "missing-tone.wav").also { files += it }
        TestMedia.writeWav(file, TestMedia.toneSamples(rate * 2, rate, 2), rate, 2)
        val moved = TestMedia.scratch(appContext, "missing-tone-moved.wav").also { files += it }
        // Two seconds with the first half second cut away, saved as the app saves a project.
        val edit = AudioEditor.delete(AudioEditor.initial(rate, 2, rate * 2L), 0, rate / 2L)
        val now = System.currentTimeMillis()
        val project = Project(
            id = id,
            name = name,
            kind = ProjectKind.AUDIO,
            createdAtMs = now,
            updatedAtMs = now,
            clips = listOf(Clip("source", Uri.fromFile(file).toString(), "missing-tone.wav", 2_000, 0, 2_000)),
            audioEdit = edit,
        )
        assertTrue(runBlocking { store.save(project) })
        val saved = runBlocking { store.load(id) }.project
        assertNotNull(saved)
        assertTrue(file.renameTo(moved))

        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_EDITOR.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the Music Editor's home") { shows("Edit a song from your library") }

        // The file is not where the project says: the editor names it and offers to choose it again.
        openTheProject()
        compose.waitFor("the editor to say a sound cannot be used", timeoutMs = 60_000) { shows("A sound of this project cannot be used") }
        assertTrue(compose.screenText(), shows("\"missing-tone.wav\" (44.1 kHz stereo, 0:02 long)", substring = true))
        assertTrue(compose.screenText(), compose.onAllNodes(hasText("Choose the file again") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodes(hasContentDescription("Back")).onLast().performClick()
        compose.waitFor("the editor to have closed") { !shows("A sound of this project cannot be used") }
        compose.waitFor("the Music Editor's home again") { shows("Edit a song from your library") }

        // Failing to open changed nothing: the saved project is what it was.
        assertEquals(saved, runBlocking { store.load(id) }.project)

        // With the file back where it was the project opens, cut as it was saved.
        assertTrue(moved.renameTo(file))
        openTheProject()
        compose.waitFor("the editor's tools", timeoutMs = 60_000) { shows("Select all") }
        assertTrue(compose.screenText(), !shows("A sound of this project cannot be used"))
    }
}
