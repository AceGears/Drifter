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

    private fun assertDrawn(seen: List<String>) {
        // Either nothing has been played yet, and the widget says so, or it shows its controls.
        val invitation = "Drifter" in seen && "Tap to choose music" in seen
        val controls = "Play" in seen || "Pause" in seen
        assertTrue("the widget drew: $seen", invitation || controls)
    }

    @Test
    fun theWideWidgetDraws() = assertDrawn(drawn(widthDp = 300, heightDp = 140))

    @Test
    fun theSmallestWidgetDraws() = assertDrawn(drawn(widthDp = 120, heightDp = 48))

    @Test
    fun theLargestWidgetDraws() = assertDrawn(drawn(widthDp = 300, heightDp = 300))
}
