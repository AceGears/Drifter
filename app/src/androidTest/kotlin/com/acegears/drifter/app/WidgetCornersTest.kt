package com.acegears.drifter.app

import android.graphics.Color
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.testing.TestMedia
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A widget's corners are round also where Android does not round them (before Android 12):
 * there Drifter draws its background as a rounded shape, and what is drawn can be looked at.
 */
@RunWith(AndroidJUnit4::class)
class WidgetCornersTest {
    @Test
    fun theWidgetsBackgroundIsRoundAtItsCornersAndWholeAlongItsEdges() {
        val placed = HostedWidget.place(widthDp = 300, heightDp = 140)
        assumeTrue("this device will not let the test place a widget", placed != null)
        val widget = checkNotNull(placed)
        try {
            val words = widget.waitFor { it.isNotEmpty() }
            assertTrue("the widget drew nothing", words.isNotEmpty())
            // A new widget has rounded corners (16 dp) and a background that is not see-through.
            val picture = widget.picture()
            val w = picture.width
            val h = picture.height
            val pixels = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
            fun alpha(x: Int, y: Int) = Color.alpha(pixels[y * w + x])

            // Where the widget is drawn: a host may leave a margin round it, as launchers before Android 12 do.
            var left = w
            var top = h
            var right = -1
            var bottom = -1
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (alpha(x, y) != 0) {
                        if (x < left) left = x
                        if (x > right) right = x
                        if (y < top) top = y
                        if (y > bottom) bottom = y
                    }
                }
            }
            assertTrue("nothing of the widget was drawn", right >= left && bottom >= top)
            val midX = (left + right) / 2
            val midY = (top + bottom) / 2
            val edges = listOf(alpha(midX, top + 2), alpha(midX, bottom - 2), alpha(left + 2, midY), alpha(right - 2, midY))
            val corners = listOf(alpha(left, top), alpha(right, top), alpha(left, bottom), alpha(right, bottom))
            TestMedia.writeReport(
                appContext,
                "widget-corners.txt",
                "Android ${Build.VERSION.RELEASE}: a $w × $h place, the widget drawn from $left,$top to $right,$bottom; " +
                    "how solid the middles of its edges are (0 to 255): $edges; its four corners: $corners.",
            )
            assertTrue("the widget's background fills $left,$top to $right,$bottom of a $w × $h place", right - left >= w / 2 && bottom - top >= h / 2)
            assertTrue("the background does not reach the middle of every edge: $edges", edges.all { it == 255 })
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                // Drifter's own rounding: nothing is drawn in the very corners.
                assertTrue("the corners are not cut round: $corners", corners.all { it == 0 })
            }
        } finally {
            widget.remove()
        }
    }
}
