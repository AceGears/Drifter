package com.acegears.drifter.feature.videoeditor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.Timeline
import com.acegears.drifter.core.common.TimelineLayout
import com.acegears.drifter.core.designsystem.Spacing
import kotlin.math.roundToInt

private val BLOCK_HEIGHT = 64.dp
private val MIN_BLOCK_WIDTH = 48.dp
private val PLAYHEAD_WIDTH = 2.dp

/**
 * The project's clips in a row, each as wide as it is long, with the playhead drawn across
 * them. Tapping a clip selects it and moves the playhead to the place tapped. The row scrolls
 * sideways and follows the playhead when it leaves the visible part.
 */
@Composable
internal fun TimelineStrip(
    project: Project,
    positionMs: Long,
    selectedClipId: String?,
    missingSources: Set<String>,
    /** How many pixels one second of video takes. */
    pxPerSecond: Float,
    still: suspend (Clip, Int) -> Bitmap?,
    onTap: (clipId: String, timelineMs: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val minPx = with(density) { MIN_BLOCK_WIDTH.toPx() }
    val edgePx = with(density) { Spacing.lg.toPx() }
    val stillHeightPx = with(density) { BLOCK_HEIGHT.roundToPx() }
    val widths = remember(project.clips, pxPerSecond, minPx) { TimelineLayout.widths(project, pxPerSecond, minPx) }
    val starts = remember(project.clips) { Timeline.starts(project) }
    val playheadX = TimelineLayout.xOf(project, widths, positionMs)
    val scroll = rememberScrollState()

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val viewportPx = constraints.maxWidth
        // Bring the playhead back into view when it has run or been moved out of it.
        LaunchedEffect(playheadX, viewportPx) {
            val x = playheadX + edgePx
            if (x < scroll.value + edgePx || x > scroll.value + viewportPx - edgePx) {
                scroll.scrollTo((x - viewportPx / 3f).roundToInt().coerceIn(0, scroll.maxValue))
            }
        }
        // Only the clips on screen, and a screen's width on either side of it, are drawn (a
        // project can have hundreds); the row keeps its whole width, so places and scrolling
        // are as if all were. The state changes only when another clip comes into that range.
        val view by remember(widths, viewportPx, edgePx) {
            derivedStateOf { TimelineLayout.inView(widths, scroll.value - edgePx, viewportPx.toFloat(), viewportPx.toFloat()) }
        }
        Box(modifier = Modifier.horizontalScroll(scroll)) {
            Row(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
                if (view.before > 0f) Spacer(Modifier.width(with(density) { view.before.toDp() }).height(BLOCK_HEIGHT))
                for (index in view.first..view.last) {
                    val clip = project.clips.getOrNull(index) ?: continue
                    key(clip.id) {
                        ClipBlock(
                            clip = clip,
                            number = index + 1,
                            count = project.clips.size,
                            widthPx = widths[index],
                            selected = clip.id == selectedClipId,
                            missing = clip.sourceUri in missingSources,
                            stillHeightPx = stillHeightPx,
                            still = still,
                            onTap = { fraction -> onTap(clip.id, starts[index] + (clip.durationMs * fraction).toLong()) },
                        )
                    }
                }
                if (view.after > 0f) Spacer(Modifier.width(with(density) { view.after.toDp() }).height(BLOCK_HEIGHT))
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset((edgePx + playheadX - PLAYHEAD_WIDTH.toPx() / 2).roundToInt(), 0) }
                    .width(PLAYHEAD_WIDTH)
                    .height(BLOCK_HEIGHT + Spacing.sm)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun ClipBlock(
    clip: Clip,
    number: Int,
    count: Int,
    widthPx: Float,
    selected: Boolean,
    missing: Boolean,
    stillHeightPx: Int,
    still: suspend (Clip, Int) -> Bitmap?,
    /** Called with how far across the block the tap was, 0 to 1. */
    onTap: (Float) -> Unit,
) {
    val density = LocalDensity.current
    // The tap handler outlives recompositions; it must see the clip's place as it is now.
    val currentOnTap by rememberUpdatedState(onTap)
    val bitmap by produceState<Bitmap?>(null, clip.sourceUri, clip.startMs) { value = still(clip, stillHeightPx) }
    val outline = when {
        missing -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val spoken = buildString {
        append("Clip $number of $count, ${clip.sourceName.ifEmpty { "unnamed" }}, ${TimeFormat.duration(clip.durationMs)}")
        if (clip.muted) append(", muted")
        if (missing) append(", file missing")
    }
    Box(
        modifier = Modifier
            .width(with(density) { widthPx.toDp() })
            .height(BLOCK_HEIGHT)
            .padding(horizontal = 1.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (selected || missing) 2.dp else 1.dp, outline, MaterialTheme.shapes.small)
            .pointerInput(clip.id, widthPx) {
                detectTapGestures { offset -> currentOnTap((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                this.selected = selected
                onClick(label = "Select") {
                    onTap(0f)
                    true
                }
            },
    ) {
        val frame = bitmap
        if (frame != null) {
            // A strip of film, not artwork: a block narrower than the still shows its left part.
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxHeight().aspectRatio(frame.width.toFloat() / frame.height.coerceAtLeast(1), matchHeightConstraintsFirst = true),
            )
        }
        val label = when {
            missing -> "Missing"
            clip.muted -> "${TimeFormat.duration(clip.durationMs)} · muted"
            else -> TimeFormat.duration(clip.durationMs)
        }
        // A label that would lose its end in a narrow block (a short clip, a large font) is
        // left out: half a length is worse than none, and the whole of it is in the block's
        // spoken description and in the selected clip's line under the timeline.
        val labelStyle = MaterialTheme.typography.labelSmall
        val measurer = rememberTextMeasurer()
        // The room is counted a little short: each edge is rounded to whole pixels when it is laid out.
        val roomPx = widthPx - with(density) { (2.dp + Spacing.xs * 4 + 4.dp).toPx() }
        val labelFits = remember(label, labelStyle, roomPx, density) {
            measurer.measure(label, labelStyle, softWrap = false, maxLines = 1).size.width <= roomPx
        }
        if (labelFits) {
            Text(
                text = label,
                color = Color.White,
                style = labelStyle,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(Spacing.xs)
                    .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = Spacing.xs),
            )
        }
    }
}
