package com.acegears.drifter.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.Assert.assertEquals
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

    private val scrollsVertically = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    /** What is cut off anywhere down the list that is on top, found by scrolling through it. */
    private fun cutOffDownTheList(): List<String> {
        val found = LinkedHashSet<String>()
        found += cutOff()
        repeat(16) {
            // A screen that fits has nothing to scroll.
            runCatching { compose.onAllNodes(scrollsVertically).onLast().performTouchInput { swipeUp() } }
            compose.waitForIdle()
            found += cutOff()
        }
        return found.toList()
    }

    /**
     * The same check on two screens with much of Drifter's own text: the whole of Settings,
     * and the exports and projects list.
     */
    @Test
    fun atTheLargestFontSizeSettingsAndExportsStillFit() {
        val found = LinkedHashMap<String, List<String>>()
        try {
            shell("settings put system font_scale 2.0")
            Thread.sleep(1_500)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
                // By their names: the screen that is open may have tabs of its own.
                compose.onNode(hasText(AppMode.MUSIC_EDITOR.shortLabel) and isSelectable()).performClick()
                compose.waitFor("the Music Editor's home") {
                    compose.onAllNodes(hasContentDescription("Settings")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
                compose.waitFor("the settings screen") { compose.onAllNodes(hasText("Settings")).fetchSemanticsNodes().isNotEmpty() }
                found["Settings"] = cutOffDownTheList()
                Espresso.pressBack()

                compose.onNode(hasText(AppMode.VIDEO_EDITOR.shortLabel) and isSelectable()).performClick()
                compose.waitFor("the Video Editor's home") {
                    compose.onAllNodes(hasText("New project from your videos")).fetchSemanticsNodes().isNotEmpty()
                }
                // At this size the row is far down the list, which only builds what is near the screen.
                compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Exports and projects"))
                compose.onAllNodes(hasText("Exports and projects")).onFirst().performClick()
                compose.waitForIdle()
                found["Exports and projects"] = cutOffDownTheList()
            }
        } finally {
            shell("settings put system font_scale 1.0")
            val report = found.entries.joinToString("\n") { (screen, cut) -> "$screen: " + if (cut.isEmpty()) "nothing" else cut.joinToString(" | ") }
            TestMedia.writeReport(appContext, "large-text-more.txt", "At the largest font size (200 %), scrolled through:\n$report")
        }
        // Names the user gave (projects, exported files) may be shortened; Drifter's own words may not.
        val ownWords = found.mapValues { (_, cut) -> cut.filterNot { it.startsWith("Drifter test") || " · changed " in it } }
        val problems = ownWords.filterValues { it.isNotEmpty() }
        assertTrue("Drifter's own text cut off at the largest font size: $problems", problems.isEmpty())
    }

    /**
     * The same check on the recorders' screens and text-to-speech, which no other test opens:
     * each opened from its mode's home, scrolled through, and left again.
     */
    @Test
    fun atTheLargestFontSizeTheRecordersAndSpeechStillFit() {
        val found = LinkedHashMap<String, List<String>>()
        val back = hasContentDescription("Back")
        fun survey(mode: AppMode, row: String) {
            compose.onNode(hasText(mode.shortLabel) and isSelectable()).performClick()
            compose.waitFor("the row \"$row\" on ${mode.shortLabel}'s home") {
                // The pager may also hold the neighbouring modes' lists: the row is in one of them.
                val lists = compose.onAllNodes(hasScrollToNodeAction())
                (0 until lists.fetchSemanticsNodes().size).any { runCatching { lists[it].performScrollToNode(hasText(row)) }.isSuccess }
            }
            compose.onAllNodes(hasText(row)).onFirst().performClick()
            compose.waitFor("the screen \"$row\"") { compose.onAllNodes(back).fetchSemanticsNodes().isNotEmpty() }
            found[row] = cutOffDownTheList()
            compose.onAllNodes(back).onFirst().performClick()
            compose.waitFor("the screen \"$row\" to close") { compose.onAllNodes(back).fetchSemanticsNodes().isEmpty() }
        }
        try {
            shell("settings put system font_scale 2.0")
            Thread.sleep(1_500)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
                survey(AppMode.MUSIC_EDITOR, "Voice recorder")
                survey(AppMode.MUSIC_EDITOR, "Text-to-speech")
                survey(AppMode.VIDEO_EDITOR, "Screen recorder")
            }
        } finally {
            shell("settings put system font_scale 1.0")
            val report = found.entries.joinToString("\n") { (screen, cut) -> "$screen: " + if (cut.isEmpty()) "nothing" else cut.joinToString(" | ") }
            TestMedia.writeReport(appContext, "large-text-recorders.txt", "At the largest font size (200 %), scrolled through:\n$report")
        }
        assertEquals("not every screen was reached", 3, found.size)
        // Names the user gave (projects) may be shortened; Drifter's own words may not.
        val problems = found.mapValues { (_, cut) -> cut.filterNot { it.startsWith("Drifter test") || " · changed " in it } }.filterValues { it.isNotEmpty() }
        assertTrue("Drifter's own text cut off at the largest font size: $problems", problems.isEmpty())
    }
}
