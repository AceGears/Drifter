package com.acegears.drifter.app

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What Android's accessibility services are told about the first screen, read the way a
 * screen reader reads it (through `UiAutomation`), not through Compose's own test tree.
 * Written after `uiautomator dump` named the four tabs on Android 12 and 13 without giving
 * them a place: this asks Android itself, on every version, where it thinks they are.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityTreeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun collect(node: AccessibilityNodeInfo?, into: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (node == null || depth > 80) return
        into += node
        for (index in 0 until node.childCount) collect(node.getChild(index), into, depth + 1)
    }

    private fun AccessibilityNodeInfo.says(words: String) = text?.toString() == words || contentDescription?.toString() == words

    @Test
    fun theFourTabsHaveAPlaceAScreenReaderCanGoTo() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.waitForIdle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val labels = AppMode.entries.map { it.shortLabel }

        // The tree is built when it is first asked for; ask until the tabs are in it.
        var nodes: List<AccessibilityNodeInfo> = emptyList()
        val deadline = System.currentTimeMillis() + 20_000
        while (true) {
            val all = ArrayList<AccessibilityNodeInfo>()
            collect(automation.rootInActiveWindow, all)
            nodes = all
            if (labels.all { label -> all.any { it.says(label) } } || System.currentTimeMillis() > deadline) break
            Thread.sleep(500)
        }

        val window = Rect().also { nodes.firstOrNull()?.getBoundsInScreen(it) }
        val report = StringBuilder("window $window, ${nodes.size} nodes. ")
        val problems = ArrayList<String>()
        for (label in labels) {
            val tab = nodes.firstOrNull { it.says(label) }
            if (tab == null) {
                problems += "nothing is told of the tab $label"
                continue
            }
            val place = Rect().also { tab.getBoundsInScreen(it) }
            report.append("$label: $place, visible to the user: ${tab.isVisibleToUser}, can be pressed: ${tab.isClickable}. ")
            if (place.isEmpty) problems += "the tab $label has no place on the screen ($place)"
            if (!tab.isVisibleToUser) problems += "the tab $label is told as not visible"
        }
        assertTrue("$problems. $report", problems.isEmpty())
    }
}
