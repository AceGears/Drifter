package com.acegears.drifter.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The widget, placed as a launcher places it, draws either its invitation or its controls. */
@RunWith(AndroidJUnit4::class)
class WidgetRenderTest {
    private fun drawn(widthDp: Int, heightDp: Int): List<String> {
        val widget = HostedWidget.place(widthDp, heightDp)
        assumeTrue("this device would not let the test place a widget", widget != null)
        try {
            return widget!!.waitFor { seen -> seen.any { it == "Tap to choose music" || it == "Play" || it == "Pause" } }
        } finally {
            widget!!.remove()
        }
    }

    /**
     * Either nothing has been played yet, and the widget says so, or it shows its controls;
     * the larger layouts then show more of them than the smallest.
     */
    private fun assertDrawn(seen: List<String>, fullControls: Boolean) {
        val invitation = "Drifter" in seen && "Tap to choose music" in seen
        val transport = ("Play" in seen || "Pause" in seen) && "Next track" in seen && "Previous track" in seen
        val extras = seen.any { it.startsWith("Shuffle is") } && seen.any { it.startsWith("Repeat") }
        assertTrue("the widget drew: $seen", invitation || (transport && (extras || !fullControls)))
    }

    @Test
    fun theSmallestWidgetDraws() = assertDrawn(drawn(widthDp = 120, heightDp = 48), fullControls = false)

    @Test
    fun theWideWidgetDraws() = assertDrawn(drawn(widthDp = 300, heightDp = 140), fullControls = true)

    @Test
    fun theLargestWidgetDraws() = assertDrawn(drawn(widthDp = 300, heightDp = 300), fullControls = true)
}
