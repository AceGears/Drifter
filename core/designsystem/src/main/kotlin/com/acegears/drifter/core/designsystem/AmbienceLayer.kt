package com.acegears.drifter.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.AmbienceMotion
import kotlin.math.min

/**
 * The ambience [spec]'s theme asks for, drawn behind whatever is put over it: embers, stars,
 * aurora, water, scan lines or grain, in the theme's own colours. While [moving] it runs
 * with the screen's frames, redrawing every [every]th of them (1 is every frame); otherwise
 * it stands still as it was, which costs nothing. A theme without ambience draws nothing.
 * It is decoration and has no place among what a screen reader reads.
 */
@Composable
fun AmbienceLayer(spec: ThemeSpec, moving: Boolean, every: Int, modifier: Modifier = Modifier) {
    if (spec.ambience == Ambience.NONE) return
    val clock = remember { mutableFloatStateOf(0f) }
    val path = remember { Path() }
    LaunchedEffect(moving, every) {
        if (!moving || every <= 0) return@LaunchedEffect
        // It goes on from where it stood, so that coming back to it does not jump.
        var elapsed = clock.floatValue.toDouble()
        var last = 0L
        var frame = 0L
        while (true) {
            withFrameNanos { now ->
                // No frames come while Drifter is not on screen; the first one after that counts as one.
                if (last != 0L) elapsed += ((now - last) / 1e9).coerceIn(0.0, MAX_STEP_SECONDS)
                last = now
                if (frame++ % every == 0L) clock.floatValue = elapsed.toFloat()
            }
        }
    }
    // The clock is read while drawing, not while composing: a new frame redraws and nothing else.
    Canvas(modifier = modifier) { drawAmbience(spec.ambience, clock.floatValue, spec, path) }
}

/**
 * Draws ambience [kind] as it is at [clock] seconds, in [spec]'s colours, over the whole of
 * this scope. Everything goes into one layer that is laid on at [AmbienceMotion.MAX_OPACITY],
 * so however the marks overlap, no point of the background is covered more than that.
 * [scratch] is working space, so that nothing is made per frame.
 */
fun DrawScope.drawAmbience(kind: Ambience, clock: Float, spec: ThemeSpec, scratch: Path) {
    if (kind == Ambience.NONE) return
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), layerPaint)
        when (kind) {
            Ambience.EMBERS -> embers(clock, spec)
            Ambience.STARS -> stars(clock, spec)
            Ambience.AURORA -> aurora(clock, spec, scratch)
            Ambience.WATER -> water(clock, spec)
            Ambience.SCANLINES -> scanLines(clock, spec)
            Ambience.VINYL_GRAIN -> grain(clock, spec)
            Ambience.NONE -> Unit
        }
        canvas.restore()
    }
}

private val layerPaint = Paint().apply { alpha = AmbienceMotion.MAX_OPACITY }

/** Sparks that rise from the foot of the screen, swaying, each with a faint glow round it. */
private fun DrawScope.embers(clock: Float, spec: ThemeSpec) {
    val small = 1.5.dp.toPx()
    val grow = 2.5.dp.toPx()
    for (i in 0 until AmbienceMotion.EMBERS) {
        val height = AmbienceMotion.emberHeight(i, clock)
        val glow = AmbienceMotion.strength(AmbienceMotion.emberGlow(height))
        val at = Offset(size.width * AmbienceMotion.emberX(i, clock), size.height * (1f - height))
        val radius = small + grow * AmbienceMotion.scatter(i, 12)
        val color = if (i % 3 == 0) spec.accentSecondary else spec.accent
        drawCircle(color.copy(alpha = glow * 0.35f), radius = radius * 2.6f, center = at)
        drawCircle(color.copy(alpha = glow), radius = radius, center = at)
    }
}

/** Stars that keep their places and twinkle, a few of them in the theme's accent. */
private fun DrawScope.stars(clock: Float, spec: ThemeSpec) {
    val small = 0.8.dp.toPx()
    val grow = 1.6.dp.toPx()
    for (i in 0 until AmbienceMotion.STARS) {
        val color = if (i % 7 == 0) spec.accent else spec.textPrimary
        drawCircle(
            color.copy(alpha = AmbienceMotion.strength(AmbienceMotion.starTwinkle(i, clock))),
            radius = small + grow * AmbienceMotion.scatter(i, 13),
            center = Offset(size.width * AmbienceMotion.scatter(i, 1), size.height * AmbienceMotion.scatter(i, 2)),
        )
    }
}

/** Three broad bands of light across the upper half, drifting. */
private fun DrawScope.aurora(clock: Float, spec: ThemeSpec, path: Path) {
    val breadth = size.height * 0.09f
    for (band in 0 until AmbienceMotion.AURORA_BANDS) {
        path.rewind()
        for (point in 0..AURORA_POINTS) {
            val x = point / AURORA_POINTS.toFloat()
            val y = size.height * AmbienceMotion.auroraLine(x, band, clock)
            if (point == 0) path.moveTo(0f, y) else path.lineTo(size.width * x, y)
        }
        val color = if (band == 1) spec.accentSecondary else spec.accent
        drawPath(path, color.copy(alpha = 0.3f), style = Stroke(width = breadth * 2f, cap = StrokeCap.Round))
        drawPath(path, color.copy(alpha = 0.6f), style = Stroke(width = breadth * 0.7f, cap = StrokeCap.Round))
    }
}

/** Rings that widen from a few places and fade as they widen, each with a second ring inside it. */
private fun DrawScope.water(clock: Float, spec: ThemeSpec) {
    val reach = min(size.width, size.height) * 0.38f
    val line = Stroke(width = 1.5.dp.toPx())
    for (i in 0 until AmbienceMotion.RIPPLES) {
        val grown = AmbienceMotion.rippleSize(i, clock)
        val clear = AmbienceMotion.strength(AmbienceMotion.rippleFade(grown))
        val at = Offset(size.width * AmbienceMotion.scatter(i, 14), size.height * AmbienceMotion.scatter(i, 15))
        val color = if (i % 2 == 0) spec.accent else spec.accentSecondary
        drawCircle(color.copy(alpha = clear), radius = reach * grown, center = at, style = line)
        drawCircle(color.copy(alpha = clear * 0.5f), radius = reach * grown * 0.6f, center = at, style = line)
    }
}

/** Fine lines across the whole screen, as on an old monitor, and one bright line that travels down it with a short trail. */
private fun DrawScope.scanLines(clock: Float, spec: ThemeSpec) {
    val step = 4.dp.toPx().coerceAtLeast(2f)
    var y = step / 2f
    while (y < size.height) {
        drawLine(spec.textPrimary.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
    val sweep = size.height * AmbienceMotion.scanSweep(clock)
    for (trail in 0 until SCAN_TRAIL) {
        val alpha = AmbienceMotion.strength(1f - trail / SCAN_TRAIL.toFloat())
        drawLine(spec.accent.copy(alpha = alpha), Offset(0f, sweep - trail * step), Offset(size.width, sweep - trail * step), strokeWidth = step / 2f)
    }
}

/** Specks of dust that are somewhere else a moment later, and two fine scratches, as on worn film or a played record. */
private fun DrawScope.grain(clock: Float, spec: ThemeSpec) {
    val small = 1.dp.toPx()
    for (i in 0 until AmbienceMotion.GRAINS) {
        val side = small * (1f + AmbienceMotion.scatter(i, 16))
        drawRect(
            spec.textPrimary.copy(alpha = AmbienceMotion.strength(0.5f + 0.5f * AmbienceMotion.scatter(i, 17))),
            topLeft = Offset(size.width * AmbienceMotion.grainX(i, clock), size.height * AmbienceMotion.grainY(i, clock)),
            size = Size(side, side),
        )
    }
    for (scratch in 0 until GRAIN_SCRATCHES) {
        val x = size.width * AmbienceMotion.grainX(GRAIN_SCRATCH_SEED + scratch, clock)
        val top = size.height * AmbienceMotion.grainY(GRAIN_SCRATCH_SEED + scratch, clock)
        drawLine(spec.accent.copy(alpha = 0.5f), Offset(x, top), Offset(x, top + size.height * 0.12f), strokeWidth = 1f)
    }
}

private const val MAX_STEP_SECONDS = 0.1
private const val AURORA_POINTS = 48
private const val SCAN_TRAIL = 6
private const val GRAIN_SCRATCHES = 2
private const val GRAIN_SCRATCH_SEED = 500
