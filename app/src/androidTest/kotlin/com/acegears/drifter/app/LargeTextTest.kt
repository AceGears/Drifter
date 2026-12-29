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
 * pieces of text no longer fit in their place. Drifter's own labels must all fit; a name the
 * user gave may be shortened. What is found at both sizes is written to a report.
 */
@RunWith(AndroidJUnit4::class)
class LargeTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun shell(command: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    /**
     * Every text on screen that does not fit its place, with how: E shortened with an
     * ellipsis, H cut off (words that needed another line and did not get one).
     */
    private fun cutOff(): List<String> {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        return compose.runOnIdle {
            texts.mapNotNull { node ->
                val layouts = ArrayList<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val layout = layouts.firstOrNull() ?: return@mapNotNull null
                val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
                val how = buildString {
                    if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) append('E')
                    if (layout.multiParagraph.didExceedMaxLines || layout.multiParagraph.height - layout.size.height > 1f) append('H')
                }
                if (how.isEmpty() || words.isBlank()) null else "$words [$how]"
            }
        }
    }

    /** What is cut off on each mode's first screen with the phone's font size at [scale]. */
    private fun survey(scale: String): Map<String, List<String>> {
        shell("settings put system font_scale $scale")
        Thread.sleep(1_500)
        val found = LinkedHashMap<String, List<String>>()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
            for (label in labels) {
                compose.onNode(hasText(label) and isSelectable()).performClick()
                compose.waitForIdle()
                found[label] = cutOff()
            }
        }
        return found
    }

    private val labels = AppMode.entries.map { it.shortLabel }

    @Test
    fun atTheLargestFontSizeTheTabsStillFit() {
        val report = StringBuilder()
        var large: Map<String, List<String>> = emptyMap()
        try {
            val normal = survey("1.0")
            large = survey("2.0")
            report.append("Text that does not fit its place, on each mode's first screen. E: shortened with an ellipsis, H: cut off.\n")
            report.append("At the normal font size:\n")
            normal.forEach { (mode, cut) -> report.append("  $mode: ").append(if (cut.isEmpty()) "nothing" else cut.joinToString(" | ")).append('\n') }
            report.append("At the largest font size (200 %):\n")
            large.forEach { (mode, cut) -> report.append("  $mode: ").append(if (cut.isEmpty()) "nothing" else cut.joinToString(" | ")).append('\n') }
        } finally {
            shell("settings put system font_scale 1.0")
            TestMedia.writeReport(appContext, "large-text.txt", report.toString())
        }
        // Names the user gave (a project called after its file) may be shortened; Drifter's own words may not.
        val ownWords = large.mapValues { (_, cut) -> cut.filterNot { it.startsWith("Drifter test") || " · changed " in it } }
        val problems = ownWords.filterValues { it.isNotEmpty() }
        assertTrue("Drifter's own text cut off at the largest font size: $problems", problems.isEmpty())
    }
}
