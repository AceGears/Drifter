package com.acegears.drifter.feature.visualizer

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.media.dsp.AudioAnalyzer
import com.acegears.drifter.media.dsp.VisualizerPlacement
import com.acegears.drifter.media.dsp.VisualizerStyle
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every visualizer style drawn into a picture of the test's own, from figures the test makes
 * up. On the emulators the app's own visualizers rest (animations are off there), so this is
 * the only place their drawing runs. It says that a style draws something, that what it draws
 * follows the sound, and that it goes on moving; how it looks nobody has seen.
 */
@RunWith(AndroidJUnit4::class)
class VisualizerDrawingTest {
    private val width = 360
    private val height = 240
    private val accent = Color(0xFFE0A030)
    private val quiet = Color(0xFFB0B0B0)
    private val settings = VisualizerSettings(sensitivity = 1f, smoothing = 0.2f, bars = 32)

    /** A sixtieth of a second, [frames] times: loud music with a strong low end, or silence. */
    private fun MusicVisualizer.run(frames: Int, loud: Boolean, from: Long): Long {
        var now = from
        repeat(frames) { step ->
            if (loud) {
                for (band in frame.bands.indices) frame.bands[band] = (0.85f - 0.6f * band / AudioAnalyzer.BANDS).coerceIn(0f, 1f)
                for (point in frame.wave.indices) frame.wave[point] = 0.5f * sin(point * 0.3f + step * 0.2f)
                frame.level = 0.3f
                frame.peak = 0.8f
                frame.bass = 0.9f
                frame.mid = 0.6f
                frame.treble = 0.4f
                frame.onset = 0.3f
            }
            now += 16_666_667L
            advance(now, heard = loud, settings = settings)
        }
        return now
    }

    /** The picture [visualizer] draws now, as its pixels. */
    private fun picture(visualizer: MusicVisualizer): IntArray {
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            drawVisualizer(visualizer, accent, quiet, artworkInsetPx = 60f, path = Path())
        }
        val pixels = IntArray(width * height)
        image.asAndroidBitmap().getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels
    }

    private fun drawn(pixels: IntArray): Int = pixels.count { it ushr 24 != 0 }

    private fun differing(a: IntArray, b: IntArray): Int = a.indices.count { a[it] != b[it] }

    private val drawnStyles = VisualizerStyle.entries.filter { it.placement == VisualizerPlacement.STRIP || it.placement == VisualizerPlacement.BACKDROP }

    @Test
    fun everyStyleDrawsSomethingAndWhatItDrawsFollowsTheSound() {
        assertEquals("the styles that draw on a surface", 11, drawnStyles.size)
        val report = StringBuilder()
        val problems = ArrayList<String>()
        for (style in drawnStyles) {
            val visualizer = MusicVisualizer()
            visualizer.style = style
            visualizer.barCount = settings.bars
            // Two seconds of loud music, then five of silence.
            var now = visualizer.run(120, loud = true, from = 1_000_000_000L)
            val loud = picture(visualizer)
            now = visualizer.run(300, loud = false, from = now)
            val silent = picture(visualizer)
            val changed = differing(loud, silent)
            report.append("${style.key}: ${drawn(loud)} pixels drawn with sound, ${drawn(silent)} in silence, $changed differ\n")
            if (drawn(loud) < 300) problems += "${style.key} drew only ${drawn(loud)} pixels with loud sound"
            if (changed < 300) problems += "${style.key}: only $changed pixels differ between loud sound and silence"
        }
        assertTrue("$problems\n$report", problems.isEmpty())
    }

    @Test
    fun theMovingStylesGoOnMovingWhileTheSoundStaysTheSame() {
        for (style in listOf(VisualizerStyle.PARTICLES, VisualizerStyle.VINYL, VisualizerStyle.LIGHT_WAVES)) {
            val visualizer = MusicVisualizer()
            visualizer.style = style
            visualizer.barCount = settings.bars
            // Long enough for every figure to have settled at the sound's level: what changes after that is movement.
            var now = visualizer.run(600, loud = true, from = 1_000_000_000L)
            val first = picture(visualizer)
            now = visualizer.run(20, loud = true, from = now)
            val later = picture(visualizer)
            assertTrue("${style.key}: ${differing(first, later)} pixels differ a third of a second later", differing(first, later) >= 200)
        }
    }

    @Test
    fun atAFullScreensSizeEveryStyleUsesTheScreenAndTheRestingOnesSayWhy() {
        val wide = 540
        val high = 1100
        val problems = ArrayList<String>()
        for (style in drawnStyles) {
            val visualizer = MusicVisualizer()
            visualizer.style = style
            visualizer.barCount = settings.bars
            visualizer.run(120, loud = true, from = 1_000_000_000L)
            val image = ImageBitmap(wide, high)
            CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(image), Size(wide.toFloat(), high.toFloat())) {
                drawVisualizer(visualizer, accent, quiet, artworkInsetPx = minOf(wide, high) * FULL_SCREEN_INSET, path = Path())
            }
            val pixels = IntArray(wide * high)
            image.asAndroidBitmap().getPixels(pixels, 0, wide, 0, 0, wide, high)
            val columns = (0 until wide).count { x -> (0 until high).any { y -> pixels[y * wide + x] ushr 24 != 0 } }
            // Whatever its shape, a style reaches across more than half of the screen's width.
            if (columns <= wide / 2) problems += "${style.key} is drawn in only $columns of $wide columns"
        }
        assertTrue("$problems", problems.isEmpty())

        // In place of a picture the full screen says why there is none; with a picture it says nothing.
        assertEquals("", fullScreenWords(VisualizerStyle.SPECTRUM, ""))
        assertEquals("Visualizers rest while animations are off.", fullScreenWords(VisualizerStyle.OFF, "Visualizers rest while animations are off."))
        assertTrue(fullScreenWords(VisualizerStyle.OFF, "").isNotEmpty())
        assertTrue(fullScreenWords(VisualizerStyle.PULSING_ARTWORK, "").startsWith("Pulsing artwork"))
    }

    @Test
    fun aRecordSlowsToAStopWhenTheSoundEnds() {
        val visualizer = MusicVisualizer()
        visualizer.style = VisualizerStyle.VINYL
        visualizer.barCount = settings.bars
        var now = visualizer.run(180, loud = true, from = 1_000_000_000L)
        // It says it is still moving just after the sound has gone, and that it is still in the end.
        assertTrue("the record stopped at once", visualizer.advance(now + 16_666_667L, heard = false, settings = settings))
        now = visualizer.run(1_200, loud = false, from = now + 16_666_667L)
        val stopped = picture(visualizer)
        assertTrue("the record never came to rest", !visualizer.advance(now + 16_666_667L, heard = false, settings = settings))
        now = visualizer.run(30, loud = false, from = now + 16_666_667L)
        assertTrue("a record at rest is still turning", differing(stopped, picture(visualizer)) < 50)
    }
}
