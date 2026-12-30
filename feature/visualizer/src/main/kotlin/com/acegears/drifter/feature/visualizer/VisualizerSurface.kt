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
import com.acegears.drifter.media.dsp.VisualizerMotion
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
        drawVisualizer(visualizer, accent, quiet, artworkInset.toPx(), path)
    }
}

/**
 * Draws [visualizer] in its style into whatever this scope draws on. [artworkInsetPx] as for
 * [VisualizerSurface]; [path] is scratch space, so that nothing is allocated per frame.
 */
internal fun DrawScope.drawVisualizer(visualizer: MusicVisualizer, accent: Color, quiet: Color, artworkInsetPx: Float, path: Path) {
    val inner = (min(size.width, size.height) / 2f - artworkInsetPx).coerceAtLeast(1f)
    when (visualizer.style) {
        VisualizerStyle.SPECTRUM -> spectrum(visualizer, accent, quiet)
        VisualizerStyle.DIGITAL -> digital(visualizer, accent)
        VisualizerStyle.WAVEFORM -> waveform(visualizer, accent, path)
        VisualizerStyle.CIRCULAR -> circular(visualizer, accent, inner)
        VisualizerStyle.RADIAL_WAVE -> radialWave(visualizer, accent, inner, path)
        VisualizerStyle.PULSE -> pulse(visualizer, accent, quiet, inner)
        VisualizerStyle.AMBIENT_LIGHT -> ambientLight(visualizer, accent)
        VisualizerStyle.CYBERNETIC -> cybernetic(visualizer, accent, quiet)
        VisualizerStyle.PARTICLES -> particles(visualizer, accent, inner)
        VisualizerStyle.VINYL -> vinyl(visualizer, accent, quiet, inner)
        VisualizerStyle.LIGHT_WAVES -> lightWaves(visualizer, accent, path)
        VisualizerStyle.OFF, VisualizerStyle.PULSING_ARTWORK -> Unit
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

/**
 * Bars that grow both ways from a line across the middle, thin as traces on a circuit board,
 * each ending in a bright node; faint rules behind them, and the peaks marked on both sides.
 */
private fun DrawScope.cybernetic(visualizer: MusicVisualizer, accent: Color, quiet: Color) {
    val count = visualizer.barCount
    val middle = size.height / 2f
    val step = size.width / count
    val trace = 2.dp.toPx()
    val node = (step * 0.5f).coerceIn(trace, 6.dp.toPx())
    for (rule in 1 until CYBER_RULES) {
        val y = size.height * rule / CYBER_RULES
        drawLine(quiet.copy(alpha = 0.1f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
    drawLine(accent.copy(alpha = 0.5f), Offset(0f, middle), Offset(size.width, middle), strokeWidth = trace / 2f)
    for (i in 0 until count) {
        val x = step * (i + 0.5f)
        val reach = (visualizer.bars[i] * middle).coerceAtLeast(node / 2f)
        val color = barColor(visualizer, accent, i, count)
        drawLine(color.copy(alpha = 0.55f), Offset(x, middle - reach), Offset(x, middle + reach), strokeWidth = trace)
        drawRect(color, Offset(x - node / 2f, middle - reach - node / 2f), Size(node, node))
        drawRect(color, Offset(x - node / 2f, middle + reach - node / 2f), Size(node, node))
        val peak = visualizer.barPeaks[i] * middle
        if (peak > reach + node) {
            drawLine(quiet, Offset(x - node / 2f, middle - peak), Offset(x + node / 2f, middle - peak), strokeWidth = trace / 2f)
            drawLine(quiet, Offset(x - node / 2f, middle + peak), Offset(x + node / 2f, middle + peak), strokeWidth = trace / 2f)
        }
    }
}

/**
 * Dots that fly outwards from the artwork's edge, each in its own direction (see
 * VisualizerMotion). A dot is as large and as bright as the part of the spectrum it stands
 * for is loud, and all of them fly faster when the sound is louder.
 */
private fun DrawScope.particles(visualizer: MusicVisualizer, accent: Color, inner: Float) {
    val reach = (min(size.width, size.height) / 2f - inner).coerceAtLeast(1f)
    val count = visualizer.barCount
    val small = 1.5.dp.toPx()
    val grow = 3.5.dp.toPx()
    val travel = visualizer.travel
    for (i in 0 until PARTICLE_COUNT) {
        val bar = i % count
        val loud = visualizer.bars[bar]
        val distance = VisualizerMotion.particleDistance(i, travel)
        val angle = (VisualizerMotion.particleAngle(i) * PI / 180.0).toFloat()
        val radius = inner + reach * distance
        val alpha = (VisualizerMotion.particleFade(distance) * (0.25f + 0.75f * loud)).coerceIn(0f, 1f)
        drawCircle(
            barColor(visualizer, accent, bar, count).copy(alpha = alpha),
            radius = small + grow * loud,
            center = Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius),
        )
    }
}

/**
 * A record behind the artwork, as if half out of its sleeve: a dark disc with grooves, two
 * bands of light across it that turn with the record, and a rim that glows with the
 * loudness. It runs up to speed when sound begins and slows to a stop when it ends.
 */
private fun DrawScope.vinyl(visualizer: MusicVisualizer, accent: Color, quiet: Color, inner: Float) {
    val outer = min(size.width, size.height) / 2f
    val band = (outer - inner).coerceAtLeast(1f)
    drawCircle(Color.Black.copy(alpha = 0.55f), radius = outer)
    val grooveAlpha = (0.14f + 0.3f * visualizer.bass).coerceIn(0f, 0.6f)
    for (groove in 1 until VINYL_GROOVES) {
        drawCircle(quiet.copy(alpha = grooveAlpha), radius = inner + band * groove / VINYL_GROOVES, style = Stroke(width = 1f))
    }
    val turned = VisualizerMotion.vinylDegrees(visualizer.spin)
    val ring = inner + band / 2f
    val sheen = Stroke(width = band)
    for (side in 0..1) {
        drawArc(
            color = quiet.copy(alpha = 0.16f),
            startAngle = turned + side * 180f - VINYL_SHEEN_DEGREES / 2f,
            sweepAngle = VINYL_SHEEN_DEGREES,
            useCenter = false,
            topLeft = Offset(center.x - ring, center.y - ring),
            size = Size(ring * 2f, ring * 2f),
            style = sheen,
        )
    }
    // A mark on the record, so that its turning is seen also where the light is faint.
    val mark = (turned * PI / 180.0).toFloat()
    drawCircle(accent, radius = 3.dp.toPx(), center = Offset(center.x + cos(mark) * (outer - band * 0.2f), center.y + sin(mark) * (outer - band * 0.2f)))
    drawCircle(
        accent.copy(alpha = (0.2f + 0.7f * visualizer.level).coerceIn(0f, 1f)),
        radius = outer - 1.dp.toPx(),
        style = Stroke(width = 2.dp.toPx()),
    )
}

/**
 * Three waves of light that drift across each other: the lowest notes move the first, the
 * middle the second and the highest the third. Each is drawn twice, once wide and faint as
 * its glow and once thin and clear.
 */
private fun DrawScope.lightWaves(visualizer: MusicVisualizer, accent: Color, path: Path) {
    val middle = size.height / 2f
    val phase = visualizer.travel
    for (wave in 0 until VisualizerMotion.LIGHT_WAVES) {
        val loud = when (wave) {
            0 -> visualizer.bass
            1 -> visualizer.mid
            else -> visualizer.treble
        }
        val swing = middle * 0.9f * (0.12f + 0.88f * loud.coerceIn(0f, 1f))
        path.rewind()
        for (point in 0..LIGHT_WAVE_POINTS) {
            val x = point / LIGHT_WAVE_POINTS.toFloat()
            val y = middle - VisualizerMotion.waveHeight(x, wave, phase) * swing
            if (point == 0) path.moveTo(0f, y) else path.lineTo(size.width * x, y)
        }
        val color = barColor(visualizer, accent, wave, VisualizerMotion.LIGHT_WAVES)
        val clear = 0.9f - 0.22f * wave
        drawPath(path, color.copy(alpha = clear * 0.22f), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
        drawPath(path, color.copy(alpha = clear), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

private const val DIGITAL_ROWS = 12
private const val CYBER_RULES = 6
private const val PARTICLE_COUNT = 64
private const val VINYL_GROOVES = 14
private const val VINYL_SHEEN_DEGREES = 26f
private const val LIGHT_WAVE_POINTS = 64

/** How far the waveform swings for a full-scale sound, as a share of the room it has. */
private const val WAVE_REACH = 1.6f
