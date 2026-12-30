package com.acegears.drifter.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.common.BackdropShade
import com.acegears.drifter.core.common.DominantColor
import com.acegears.drifter.core.designsystem.BackdropPicture
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeSpec
import com.acegears.drifter.core.designsystem.backdropName
import com.acegears.drifter.core.designsystem.backdropShade
import com.acegears.drifter.core.designsystem.drawBackdrop
import com.acegears.drifter.core.designsystem.loadBackdrop
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A background picture, from a file the test makes to what is drawn: read by the app's own
 * loader, given the shade each theme needs, and drawn into a picture of the test's own, on
 * which every point is then measured against the theme's text and accent. The chooser
 * cannot be pressed by a test, so the app's own layer with a chosen picture is not reached.
 */
@RunWith(AndroidJUnit4::class)
class BackdropTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val made = ArrayList<File>()

    @After
    fun removeThePictures() {
        made.forEach { it.delete() }
    }

    /** A PNG file of [width] by [height] whose colour at each point is [colour]'s; its address. */
    private fun pictureFile(name: String, width: Int, height: Int, colour: (x: Int, y: Int) -> Int): String {
        val pixels = IntArray(width * height) { 0xFF000000.toInt() or colour(it % width, it / width) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        val file = File(context.cacheDir, "Drifter test backdrop $name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        made += file
        return Uri.fromFile(file).toString()
    }

    private fun load(uri: String, longSide: Int = 1200): BackdropPicture? = runBlocking { loadBackdrop(context, uri, longSide) }

    /** White at the left through to yellow at the right: bright everywhere. */
    private fun bright() = pictureFile("bright", 512, 256) { x, _ -> 0xFFFF00 or (255 - x / 2).coerceIn(0, 255) }

    /** Nearly black at the top to a dark blue at the foot: dark everywhere. */
    private fun dark() = pictureFile("dark", 512, 256) { _, y -> (y / 16) * 0x010101 + (y / 8) }

    /** The left half white, the right half black, with a hard edge between. */
    private fun halves() = pictureFile("halves", 512, 256) { x, _ -> if (x < 256) 0xFFFFFF else 0x000000 }

    private fun Color.rgb() = toArgb() and 0xFFFFFF

    /** What the screen shows where [picture] lies behind a mode of [theme], at [shade]: the colours of every point, each once. */
    private fun drawn(picture: BackdropPicture, theme: ThemeSpec, shade: Float, width: Int = 180, height: Int = 320): IntArray {
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            // The app's window is the theme's background colour before anything is drawn on it.
            drawRect(theme.background)
            drawBackdrop(picture.image, theme.background, shade)
        }
        val pixels = IntArray(width * height)
        image.asAndroidBitmap().getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels
    }

    @Test
    fun everyThemeShadesAPictureAsFarAsItsWordsNeedAndWhatIsDrawnKeepsTheRule() {
        val pictures = listOf("bright" to load(bright())!!, "dark" to load(dark())!!, "halves" to load(halves())!!)
        assertEquals("a small copy 256 across is what the shade is worked out from", 256 * 128, pictures[0].second.samples.size)
        val report = StringBuilder()
        val problems = ArrayList<String>()
        for (theme in ThemeCatalog.all) {
            val shades = pictures.associate { (name, picture) -> name to theme.backdropShade(picture.samples) }
            report.append("${theme.id.displayName}: $shades. ")
            // The picture that fights the theme's text needs most of the shade, the one that suits it little, and one with both as much as the worse half.
            val (against, suiting) = if (theme.isDark) "bright" to "dark" else "dark" to "bright"
            if (shades.getValue(against) < 0.5f) problems += "${theme.id.displayName}: the $against picture got only ${shades.getValue(against)}"
            if (shades.getValue(suiting) > 0.2f) problems += "${theme.id.displayName}: the $suiting picture got ${shades.getValue(suiting)}"
            if (shades.getValue("halves") < shades.getValue(against) - 0.1f) problems += "${theme.id.displayName}: the half-and-half picture got ${shades.getValue("halves")}"
            for ((name, picture) in pictures) {
                val seen = drawn(picture, theme, shades.getValue(name)).toSet()
                val worstText = seen.minOf { minOf(DominantColor.contrast(theme.textPrimary.rgb(), it and 0xFFFFFF), DominantColor.contrast(theme.textSecondary.rgb(), it and 0xFFFFFF)) }
                val worstAccent = seen.minOf { DominantColor.contrast(theme.accent.rgb(), it and 0xFFFFFF) }
                if (worstText < BackdropShade.TEXT_CONTRAST) problems += "${theme.id.displayName} over $name at ${shades.getValue(name)}: text has $worstText somewhere"
                if (worstAccent < BackdropShade.ACCENT_CONTRAST) problems += "${theme.id.displayName} over $name at ${shades.getValue(name)}: the accent has $worstAccent somewhere"
                if (seen.any { it ushr 24 != 255 }) problems += "${theme.id.displayName} over $name: a point is see-through"
            }
        }
        assertTrue("$problems. $report", problems.isEmpty())
    }

    @Test
    fun aPictureFillsTheAreaWithItsMiddleAndIsNotStretched() {
        // Three upright bands, red, green and blue; the area is narrower than the picture, so the sides go.
        val bands = load(pictureFile("bands", 600, 200) { x, _ -> if (x < 200) 0xFF0000 else if (x < 400) 0x00FF00 else 0x0000FF })!!
        val theme = ThemeCatalog.all.first()
        val width = 100
        val height = 100
        val seen = drawn(bands, theme, shade = 0f, width = width, height = height)
        fun at(x: Int, y: Int) = seen[y * width + x] and 0xFFFFFF
        // 200 of the picture's 600 across are seen: the green band and a little of its neighbours at the very edge at most.
        assertEquals("the middle", 0x00FF00, at(50, 50))
        assertEquals("a quarter in", 0x00FF00, at(25, 10))
        assertEquals("three quarters in", 0x00FF00, at(75, 90))
        assertTrue("the whole area is covered", seen.none { (it and 0xFFFFFF) == theme.background.rgb() })
        // With all of the shade nothing of the picture is left.
        assertTrue(drawn(bands, theme, shade = 1f).all { (it and 0xFFFFFF) == theme.background.rgb() })
    }

    @Test
    fun aLargePictureIsReadSmallerAndOneThatIsNoPictureIsNotReadAtAll() {
        val wide = load(pictureFile("wide", 3000, 200) { x, y -> (x / 12) * 0x010000 + y }, longSide = 600)!!
        assertTrue("3000 across was read at ${wide.image.width}", wide.image.width in 600..1500)
        assertTrue("its shape was kept: ${wide.image.width} by ${wide.image.height}", wide.image.width / wide.image.height in 14..16)

        assertNull(load(Uri.fromFile(File(context.cacheDir, "Drifter test backdrop that is not there.png")).toString()))
        val words = File(context.cacheDir, "Drifter test backdrop words.png").also { it.writeText("not a picture"); made += it }
        assertNull(load(Uri.fromFile(words).toString()))
        // Settings asks the same question before it says a picture is shown.
        assertNull(runBlocking { backdropName(context, Uri.fromFile(words).toString()) })
        assertEquals("Drifter test backdrop halves.png", runBlocking { backdropName(context, halves()) })
    }
}
