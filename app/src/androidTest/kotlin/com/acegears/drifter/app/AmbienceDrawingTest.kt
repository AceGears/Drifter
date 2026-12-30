package com.acegears.drifter.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AmbienceMotion
import com.acegears.drifter.core.designsystem.Ambience
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.drawAmbience
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every theme's ambience drawn into a picture of the test's own, in that theme's colours.
 * It says that each kind draws something, that it is another picture a little later, and
 * that nowhere is the background covered by more than the rule allows, however the marks
 * overlap. How it looks nobody has seen.
 */
@RunWith(AndroidJUnit4::class)
class AmbienceDrawingTest {
    private val width = 360
    private val height = 640

    private fun picture(kind: Ambience, clock: Float, theme: com.acegears.drifter.core.designsystem.ThemeSpec): IntArray {
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            drawAmbience(kind, clock, theme, Path())
        }
        val pixels = IntArray(width * height)
        image.asAndroidBitmap().getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels
    }

    @Test
    fun everyAmbienceDrawsMovesAndStaysFaint() {
        val themes = ThemeCatalog.all.filter { it.ambience != Ambience.NONE }
        assertEquals("the kinds of ambience the themes ask for", Ambience.entries.size - 1, themes.map { it.ambience }.toSet().size)
        // One step of 255 over the rule for rounding where the layer is laid on.
        val most = Math.round(AmbienceMotion.MAX_OPACITY * 255f) + 1
        val report = StringBuilder()
        val problems = ArrayList<String>()
        for (theme in themes) {
            val now = picture(theme.ambience, 3f, theme)
            val later = picture(theme.ambience, 4.5f, theme)
            val again = picture(theme.ambience, 3f, theme)
            val drawn = now.count { it ushr 24 != 0 }
            val strongest = maxOf(now.maxOf { it ushr 24 }, later.maxOf { it ushr 24 })
            val moved = now.indices.count { now[it] != later[it] }
            report.append("${theme.ambience}: drew $drawn points, strongest $strongest of 255, $moved differ later. ")
            if (drawn < 100) problems += "${theme.ambience} drew only $drawn points"
            if (strongest > most) problems += "${theme.ambience} covers the background by $strongest of 255; the rule is $most"
            if (moved < 20) problems += "${theme.ambience} is the same picture a second and a half later ($moved points differ)"
            if (!now.contentEquals(again)) problems += "${theme.ambience} is not the same picture at the same clock"
        }
        assertTrue("$problems. $report", problems.isEmpty())
    }

    @Test
    fun noAmbienceDrawsNothing() {
        val theme = ThemeCatalog.all.first { it.ambience == Ambience.NONE }
        assertEquals(0, picture(Ambience.NONE, 3f, theme).count { it != 0 })
    }
}
