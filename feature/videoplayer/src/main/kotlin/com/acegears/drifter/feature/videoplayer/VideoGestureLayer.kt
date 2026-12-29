package com.acegears.drifter.feature.videoplayer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import com.acegears.drifter.core.common.TapZone
import com.acegears.drifter.core.common.VideoGestures
import kotlin.math.abs

/** The one-finger drags the player understands. */
internal enum class DragKind { SEEK, BRIGHTNESS, VOLUME }

/** Which gestures are switched on; each maps to a setting. */
internal data class GestureConfig(
    val doubleTap: Boolean,
    val seek: Boolean,
    val brightness: Boolean,
    val volume: Boolean,
    val zoom: Boolean,
    val holdSpeed: Boolean,
)

internal class GestureHandlers(
    val onTap: () -> Unit,
    val onDoubleTap: (TapZone) -> Unit,
    val onHoldStart: () -> Unit,
    val onHoldEnd: () -> Unit,
    val onDragStart: (DragKind) -> Unit,
    /** [travelPx] is the distance since the drag began along its axis; [extentPx] the screen's size along it. */
    val onDrag: (DragKind, travelPx: Float, extentPx: Float) -> Unit,
    val onDragEnd: (DragKind) -> Unit,
    val onTransform: (zoomChange: Float, pan: Offset) -> Unit,
)

/**
 * The player's touch gestures: tap, double tap by screen third, press and hold, horizontal
 * drag to seek, vertical drag on the left for brightness and on the right for volume, and
 * two fingers to zoom and move the picture. Buttons drawn above this take their own touches
 * first. Every gesture has a button or system alternative; none is the only way to do a thing.
 */
@Composable
internal fun Modifier.videoGestures(config: GestureConfig, handlers: GestureHandlers): Modifier {
    val current by rememberUpdatedState(handlers)
    // True from a long press until the finger lifts; drags are ignored meanwhile.
    val holding = remember { mutableStateOf(false) }
    return this
        .pointerInput(config.doubleTap, config.holdSpeed) {
            detectTapGestures(
                onTap = { current.onTap() },
                // Without a double-tap handler a single tap is reported at once, with no wait.
                onDoubleTap = if (config.doubleTap) {
                    { position -> current.onDoubleTap(VideoGestures.zone(position.x, size.width.toFloat())) }
                } else {
                    null
                },
                onLongPress = if (config.holdSpeed) {
                    {
                        holding.value = true
                        current.onHoldStart()
                    }
                } else {
                    null
                },
                onPress = {
                    tryAwaitRelease()
                    if (holding.value) {
                        holding.value = false
                        current.onHoldEnd()
                    }
                },
            )
        }
        // Declared after the tap detector so that it sees movement first: once a drag is
        // recognised it consumes the touch, which cancels the pending tap or long press.
        .pointerInput(config) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var travel = Offset.Zero
                var drag: DragKind? = null
                var decided = false
                var transformed = false
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        // A second finger turns whatever was happening into zoom and pan.
                        drag?.let { current.onDragEnd(it) }
                        drag = null
                        decided = true
                        transformed = true
                        if (config.zoom) {
                            current.onTransform(event.calculateZoom(), event.calculatePan())
                            pressed.forEach { it.consume() }
                        }
                        continue
                    }
                    val change = pressed.first()
                    if (holding.value) continue
                    if (transformed) {
                        // One finger left after a pinch keeps moving the picture.
                        if (config.zoom) {
                            current.onTransform(1f, change.positionChange())
                            change.consume()
                        }
                        continue
                    }
                    travel += change.positionChange()
                    if (!decided && travel.getDistance() > viewConfiguration.touchSlop) {
                        decided = true
                        val horizontal = abs(travel.x) > abs(travel.y)
                        val kind = when {
                            horizontal -> DragKind.SEEK
                            down.position.x < size.width / 2f -> DragKind.BRIGHTNESS
                            else -> DragKind.VOLUME
                        }
                        val enabled = when (kind) {
                            DragKind.SEEK -> config.seek
                            DragKind.BRIGHTNESS -> config.brightness
                            DragKind.VOLUME -> config.volume
                        }
                        if (enabled) {
                            drag = kind
                            // Measure from where the drag was recognised, so nothing jumps.
                            travel = Offset.Zero
                            current.onDragStart(kind)
                        }
                    }
                    val active = drag
                    if (active != null) {
                        if (active == DragKind.SEEK) {
                            current.onDrag(active, travel.x, size.width.toFloat())
                        } else {
                            current.onDrag(active, travel.y, size.height.toFloat())
                        }
                        change.consume()
                    }
                }
                drag?.let { current.onDragEnd(it) }
            }
        }
}
