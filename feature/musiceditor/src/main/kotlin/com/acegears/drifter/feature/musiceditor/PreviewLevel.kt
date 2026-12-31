package com.acegears.drifter.feature.musiceditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.dsp.LevelMeter

/**
 * The preview's level meter: a bar for each side, filled as far as the sound's mean level,
 * with a line at its peak, on a scale of even steps in decibels from the meter's floor to
 * full scale; under it the peak in figures. Clipping is said in words as well as shown.
 * It reads the level by itself, so that only this row is drawn again as the level moves.
 */
@Composable
internal fun PreviewLevel(viewModel: AudioEditorViewModel) {
    val level by viewModel.level.collectAsStateWithLifecycle()
    val words = LevelMeter.inWords(level)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val fillColor = MaterialTheme.colorScheme.primary
    val peakColor = MaterialTheme.colorScheme.onSurface
    val clipColor = MaterialTheme.colorScheme.error
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            // One thing to a screen reader: what it is and what it reads now.
            .clearAndSetSemantics { contentDescription = "Level. $words" },
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(Spacing.lg)) {
            val gap = size.height / 8
            val bar = (size.height - gap) / 2
            drawSide(0f, bar, level.rmsLeft, level.peakLeft, level.clipped, trackColor, fillColor, peakColor, clipColor)
            drawSide(bar + gap, bar, level.rmsRight, level.peakRight, level.clipped, trackColor, fillColor, peakColor, clipColor)
        }
        Text(
            text = words,
            style = MaterialTheme.typography.bodySmall,
            color = if (level.clipped) clipColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun DrawScope.drawSide(
    top: Float,
    height: Float,
    rms: Float,
    peak: Float,
    clipped: Boolean,
    trackColor: Color,
    fillColor: Color,
    peakColor: Color,
    clipColor: Color,
) {
    drawRect(trackColor, topLeft = Offset(0f, top), size = Size(size.width, height))
    val filled = size.width * LevelMeter.fraction(rms)
    if (filled > 0f) drawRect(fillColor, topLeft = Offset(0f, top), size = Size(filled, height))
    val peakAt = size.width * LevelMeter.fraction(peak)
    if (peakAt > 0f) {
        val line = height / 3
        drawRect(
            color = if (clipped) clipColor else peakColor,
            topLeft = Offset((peakAt - line).coerceAtLeast(0f), top),
            size = Size(line, height),
        )
    }
}
