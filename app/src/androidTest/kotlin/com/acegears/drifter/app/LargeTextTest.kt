package com.acegears.drifter.app

import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The phone's font size set to its largest (200 %), then each mode's first screen: which
 * pieces of text no longer fit in their place. The tabs must fit; everything else found is
 * written to a report, because a long song title is allowed to be shortened and a label is not.
 */
@RunWith(AndroidJUnit4::class)
class LargeTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun shell(command: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    /** The words of every text on screen that is cut off or shortened with an ellipsis. */
    private fun cutOff(): List<String> {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        return compose.runOnIdle {
            texts.mapNotNull { node ->
                val layouts = ArrayList<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
                words.takeIf { layouts.firstOrNull()?.hasVisualOverflow == true && it.isNotBlank() }
            }
        }
    }

    @Test
    fun atTheLargestFontSizeTheTabsStillFit() {
        val labels = AppMode.entries.map { it.shortLabel }
        val report = StringBuilder("Text that does not fit at 200 % font size, by mode (first screen only):\n")
        val cutTabs = ArrayList<String>()
        shell("settings put system font_scale 2.0")
        Thread.sleep(1_500)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
                for (label in labels) {
                    compose.onNode(hasText(label) and isSelectable()).performClick()
                    compose.waitForIdle()
                    val cut = cutOff()
                    report.append("$label: ").append(if (cut.isEmpty()) "nothing" else cut.joinToString(" | ")).append('\n')
                    cutTabs += cut.filter { it in labels }
                }
            }
        } finally {
            shell("settings put system font_scale 1.0")
            TestMedia.writeReport(appContext, "large-text.txt", report.toString())
        }
        assertTrue("tab labels cut off at the largest font size: ${cutTabs.distinct()}", cutTabs.isEmpty())
    }
}
