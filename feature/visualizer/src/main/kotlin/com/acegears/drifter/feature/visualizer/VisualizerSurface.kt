package com.acegears.drifter.feature.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.acegears.drifter.media.dsp.VisualizerStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws [visualizer] in its current style. For the styles that go round the artwork,
 * [artworkInset] is how far the artwork sits in from the shorter side of this surface, so
 * the drawing starts at the artwork's edge. It is decoration: screen readers skip it.
 */
@Composable
fun VisualizerSurface(visualizer: MusicVisualizer, modifier: Modifier = Modifier, artworkInset: Dp = 0.dp) {
    val accent = MaterialTheme.colorScheme.primary
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val path = remember { Path() }
    Canvas(modifier = modifier.clearAndSetSemantics { }) {
        visualizer.follow()
        val inner = (min(size.width, size.height) / 2f - artworkInset.toPx()).coerceAtLeast(1f)
        when (visualizer.style) {
            VisualizerStyle.SPECTRUM -> spectrum(visualizer, accent, quiet)
            VisualizerStyle.DIGITAL -> digital(visualizer, accent)
            VisualizerStyle.WAVEFORM -> waveform(visualizer, accent, path)
            VisualizerStyle.CIRCULAR -> circular(visualizer, accent, inner)
            VisualizerStyle.RADIAL_WAVE -> radialWave(visualizer, accent, inner, path)
            VisualizerStyle.PULSE -> pulse(visualizer, accent, quiet, inner)
            VisualizerStyle.AMBIENT_LIGHT -> ambientLight(visualizer, accent)
            VisualizerStyle.OFF, VisualizerStyle.PULSING_ARTWORK -> Unit
        }
    }
}

/** The colour of bar [index] of [count]: the accent, or its place in the rainbow from red (low) to violet (high). */
private fun barColor(visualizer: MusicVisualizer, accent: Color, index: Int, count: Int): Color =
    if (visualizer.rainbow) Color.hsv(280f * index / count.coerceAtLeast(1), 0.7f, 1f) else accent

private fun DrawScope.spectrum(visualizer: MusicVisualizer, accent: Color, quiet: Color) {
    val count = visualizer.barCount
    val gap = 2.dp.toPx()
    val width = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
    val corner = CornerRadius(width / 3f)
    val cap = 2.dp.toPx()
    for (i in 0 until count) {
        val x = i * (width + gap)
        val height = (visualizer.bars[i] * size.height).coerceAtLeast(cap)
        drawRoundRect(barColor(visualizer, accent, i, count), Offset(x, size.height - height), Size(width, height), corner)
        val peak = visualizer.barPeaks[i] * size.height
        if (peak > height + cap) drawRect(quiet, Offset(x, size.height - peak), Size(width, cap))
    }
}

private fun DrawScope.digital(visualizer: MusicVisualizer, accent: Color) {
    val count = visualizer.barCount
    val gap = 2.dp.toPx()
    val width = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
    val rows = DIGITAL_ROWS
    val cell = ((size.height - gap * (rows - 1)) / rows).coerceAtLeast(1f)
    for (i in 0 until count) {
        val x = i * (width + gap)
        val lit = (visualizer.bars[i] * rows).roundToInt()
        val color = barColor(visualizer, accent, i, count)
        for (row in 0 until rows) {
            val y = size.height - (row + 1) * cell - row * gap
            val alpha = when {
                row >= lit -> 0.12f
                row == lit - 1 -> 1f
                else -> 0.7f
            }
            drawRect(color.copy(alpha = alpha), Offset(x, y), Size(width, cell))
        }
    }
}

private fun DrawScope.waveform(visualizer: MusicVisualizer, accent: Color, path: Path) {
    val wave = visualizer.wave
    val middle = size.height / 2f
    val reach = middle * WAVE_REACH
    path.rewind()
    for (i in wave.indices) {
        val x = size.width * i / (wave.size - 1)
        val y = middle - (wave[i] * reach).coerceIn(-middle, middle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.circular(visualizer: MusicVisualizer, accent: Color, inner: Float) {
    val count = visualizer.barCount
    val reach = (min(size.width, size.height) / 2f - inner).coerceAtLeast(1f)
    val stroke = (2f * PI.toFloat() * inner / (count * 2) * 0.55f).coerceAtLeast(1f)
    // The spectrum runs up one side and is mirrored on the other, so the ring has no seam.
    for (i in 0 until count * 2) {
        val bar = if (i < count) i else count * 2 - 1 - i
        val angle = (-PI / 2 + PI * 2 * (i + 0.5) / (count * 2)).toFloat()
        val length = (visualizer.bars[bar] * reach).coerceAtLeast(stroke / 2f)
        val from = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
        val to = Offset(center.x + cos(angle) * (inner + length), center.y + sin(angle) * (inner + length))
        drawLine(barColor(visualizer, accent, bar, count), from, to, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

private fun DrawScope.radialWave(visualizer: MusicVisualizer, accent: Color, inner: Float, path: Path) {
    val wave = visualizer.wave
    val reach = (min(size.width, size.height) / 2f - inner).coerceAtLeast(1f)
    val base = inner + reach * 0.4f
    path.rewind()
    for (i in 0..wave.size) {
        val sample = wave[i % wave.size]
        val angle = (-PI / 2 + PI * 2 * i / wave.size).toFloat()
        val radius = base + (sample * reach * WAVE_REACH).coerceIn(-reach * 0.4f, reach * 0.6f)
        val x = center.x + cos(angle) * radius
        val y = center.y + sin(angle) * radius
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, accent, style = Stroke(width = 2.dp.toPx()))
}

private fun DrawScope.pulse(visualizer: MusicVisualizer, accent: Color, quiet: Color, inner: Float) {
    val reach = (min(size.width, size.height) / 2f - inner).coerceAtLeast(1f)
    drawCircle(accent.copy(alpha = 0.18f), radius = inner + reach * visualizer.level.coerceIn(0f, 1f))
    drawCircle(
        accent.copy(alpha = (0.25f + 0.75f * visualizer.bass).coerceIn(0f, 1f)),
        radius = inner + reach * 0.15f + reach * 0.6f * visualizer.bass,
        style = Stroke(width = 3.dp.toPx()),
    )
    drawCircle(
        quiet.copy(alpha = (0.6f * visualizer.treble).coerceIn(0f, 1f)),
        radius = inner + reach * 0.05f + reach * 0.3f * visualizer.treble,
        style = Stroke(width = 1.5.dp.toPx()),
    )
}

private fun DrawScope.ambientLight(visualizer: MusicVisualizer, accent: Color) {
    val glow = (0.12f + 0.6f * visualizer.bass + 0.2f * visualizer.onset).coerceIn(0f, 0.85f)
    val radius = min(size.width, size.height) * (0.55f + 0.2f * visualizer.level.coerceIn(0f, 1f))
    drawRect(Brush.radialGradient(listOf(accent.copy(alpha = glow), Color.Transparent), center = center, radius = radius))
}

private const val DIGITAL_ROWS = 12

/** How far the waveform swings for a full-scale sound, as a share of the room it has. */
private const val WAVE_REACH = 1.6f
