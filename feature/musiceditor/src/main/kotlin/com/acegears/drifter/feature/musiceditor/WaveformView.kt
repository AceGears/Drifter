package com.acegears.drifter.feature.musiceditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.EditedWaveform
import com.acegears.drifter.core.common.WaveformPeaks
import kotlin.math.abs

/** The part of the sound on screen: it starts at [start] and shows [frames] frames. */
internal data class WaveformWindow(val start: Long, val frames: Long)

internal class WaveformHandlers(
    val onTap: (frame: Long) -> Unit,
    val onSelect: (from: Long, to: Long) -> Unit,
    /** Two fingers: [zoom] is the change in scale, [anchor] the frame under the fingers, [panFrames] how far they moved. */
    val onTransform: (zoom: Float, anchor: Long, panFrames: Long) -> Unit,
)

/**
 * Draws the edited sound's outline for the window on screen, with the selection and the
 * playhead. One finger taps to place the playhead or drags to select (starting on a
 * selection edge moves that edge); two fingers zoom and scroll. The sliders and buttons
 * under the waveform do all of the same things without gestures.
 */
@Composable
internal fun WaveformView(
    edit: AudioEdit,
    peaks: WaveformPeaks,
    window: WaveformWindow,
    selectionStart: Long,
    selectionEnd: Long,
    playhead: Long,
    handlers: WaveformHandlers,
    modifier: Modifier = Modifier,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val columnPx = with(LocalDensity.current) { 2.dp.toPx() }
    val grabPx = with(LocalDensity.current) { 24.dp.toPx() }
    val columns = (size.width / columnPx).toInt().coerceAtLeast(1)
    // Recomputed only when the sound, the window or the width changes, not on every playhead move.
    val outline = remember(edit, peaks, window, columns) {
        val min = FloatArray(columns)
        val max = FloatArray(columns)
        EditedWaveform.columns(edit, peaks, window.start, window.start + window.frames, columns, min, max)
        min to max
    }
    val waveColor = MaterialTheme.colorScheme.primary
    val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val edgeColor = MaterialTheme.colorScheme.tertiary
    val playheadColor = MaterialTheme.colorScheme.onSurface
    val markerColor = MaterialTheme.colorScheme.secondary
    val centreColor = MaterialTheme.colorScheme.outlineVariant

    val current by rememberUpdatedState(handlers)
    val state by rememberUpdatedState(Triple(window, selectionStart, selectionEnd))

    Canvas(
        modifier = modifier
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val (view, selStart, selEnd) = state
                    fun frameAt(x: Float): Long = view.start + (x / this.size.width.coerceAtLeast(1) * view.frames).toLong()
                    fun xOf(frame: Long): Float = (frame - view.start).toFloat() / view.frames * this.size.width
                    // Starting on an edge of the selection moves that edge; anywhere else starts a new selection.
                    val anchor = when {
                        selEnd > selStart && abs(down.position.x - xOf(selStart)) <= grabPx -> selEnd
                        selEnd > selStart && abs(down.position.x - xOf(selEnd)) <= grabPx -> selStart
                        else -> frameAt(down.position.x)
                    }
                    var moved = 0f
                    var dragging = false
                    var transformed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            transformed = true
                            val centroid = event.calculateCentroid()
                            val pan = event.calculatePan()
                            val panFrames = (-pan.x / this.size.width.coerceAtLeast(1) * state.first.frames).toLong()
                            val under = state.first.start + (centroid.x / this.size.width.coerceAtLeast(1) * state.first.frames).toLong()
                            current.onTransform(event.calculateZoom(), under, panFrames)
                            pressed.forEach { it.consume() }
                        } else if (!transformed) {
                            val change = pressed.first()
                            moved += abs(change.positionChange().x)
                            if (!dragging && moved > viewConfiguration.touchSlop) dragging = true
                            if (dragging) {
                                current.onSelect(anchor, frameAt(change.position.x))
                                change.consume()
                            }
                        }
                    }
                    if (!dragging && !transformed) current.onTap(frameAt(down.position.x))
                }
            },
    ) {
        val (mins, maxs) = outline
        val middle = this.size.height / 2
        fun x(frame: Long): Float = (frame - window.start).toFloat() / window.frames * this.size.width
        if (selectionEnd > selectionStart) {
            val left = x(selectionStart).coerceIn(0f, this.size.width)
            val right = x(selectionEnd).coerceIn(0f, this.size.width)
            drawRect(selectionColor, topLeft = Offset(left, 0f), size = Size(right - left, this.size.height))
            for (edge in listOf(selectionStart, selectionEnd)) {
                val at = x(edge)
                if (at in 0f..this.size.width) drawLine(edgeColor, Offset(at, 0f), Offset(at, this.size.height), strokeWidth = 2.dp.toPx())
            }
        }
        drawLine(centreColor, Offset(0f, middle), Offset(this.size.width, middle), strokeWidth = 1f)
        for (column in mins.indices) {
            val at = (column + 0.5f) * columnPx
            // At least a dot, so quiet passages are still drawn as sound and not as nothing.
            val top = middle - maxs[column] * middle
            val bottom = (middle - mins[column] * middle).coerceAtLeast(top + 1f)
            drawLine(waveColor, Offset(at, top), Offset(at, bottom), strokeWidth = columnPx * 0.7f)
        }
        // Markers: a line each, with a small flag at its top so that it is not taken for the playhead.
        val flag = 7.dp.toPx()
        for (marker in edit.markers) {
            val at = x(marker.frame)
            if (at < 0f || at > this.size.width) continue
            drawLine(markerColor, Offset(at, 0f), Offset(at, this.size.height), strokeWidth = 1.5.dp.toPx())
            drawRect(markerColor, topLeft = Offset(at, 0f), size = Size(flag, flag))
        }
        val head = x(playhead)
        if (head in 0f..this.size.width) drawLine(playheadColor, Offset(head, 0f), Offset(head, this.size.height), strokeWidth = 2.dp.toPx())
    }
}
