package com.acegears.drifter.feature.videoeditor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipLook
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.Transition
import com.acegears.drifter.core.common.TransitionKind
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import kotlin.math.roundToInt

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)
private const val LONGEST_FADE_MS = 5_000L
private const val MOST_CUT_FROM_A_SIDE = 0.9f
private const val FIRST_TRANSITION_MS = 1_000L

/** A slider that follows the finger and makes its edit once, when it is let go: one step to undo. */
@Composable
internal fun CommitSlider(
    name: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    snap: (Float) -> Float,
    words: (Float) -> String,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var held by remember(value) { mutableStateOf<Float?>(null) }
    val shown = held ?: value
    Column(modifier = modifier) {
        Text("$name ${words(shown)}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = shown.coerceIn(range.start, range.endInclusive),
            onValueChange = { held = snap(it) },
            onValueChangeFinished = {
                held?.let(onCommit)
                held = null
            },
            valueRange = range,
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = words(shown)
            },
        )
    }
}

@Composable
internal fun PanelEnd(text: String, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = onDone) { Text("Done") }
    }
}

internal fun percent(fraction: Float): String = "${(fraction * 100).roundToInt()} %"

private fun seconds(ms: Float): String = if (ms < 50f) "off" else "${ClipLook.number(ms / 1000f)} s"

/** How loud a clip is, and how its sound comes in and goes out. */
@Composable
internal fun SoundPanel(clip: Clip, onVolume: (Float) -> Unit, onFades: (Long, Long) -> Unit, onDone: () -> Unit) {
    val longest = clip.durationMs.coerceAtMost(LONGEST_FADE_MS).coerceAtLeast(100).toFloat()
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        CommitSlider(
            name = "Clip volume",
            value = clip.volume,
            range = 0f..ProjectEditor.MAX_VOLUME,
            snap = { (it * 20).roundToInt() / 20f },
            words = ::percent,
            onCommit = onVolume,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            CommitSlider(
                name = "Fade in",
                value = clip.fadeInMs.toFloat(),
                range = 0f..longest,
                snap = { (it / 100).roundToInt() * 100f },
                words = ::seconds,
                onCommit = { onFades(it.toLong(), clip.fadeOutMs) },
                modifier = Modifier.weight(1f),
            )
            CommitSlider(
                name = "Fade out",
                value = clip.fadeOutMs.toFloat(),
                range = 0f..longest,
                snap = { (it / 100).roundToInt() * 100f },
                words = ::seconds,
                onCommit = { onFades(clip.fadeInMs, it.toLong()) },
                modifier = Modifier.weight(1f),
            )
        }
        PanelEnd(
            text = if (clip.muted) "This clip is muted, so none of this is heard until it is unmuted." else "100 % is the sound as it was recorded.",
            onDone = onDone,
        )
    }
}

/** How fast a clip plays. */
@Composable
internal fun SpeedPanel(clip: Clip, onSpeed: (Float) -> Unit, onDone: () -> Unit) {
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SPEEDS.forEach { speed ->
                FilterChip(
                    selected = clip.speed == speed,
                    onClick = { onSpeed(speed) },
                    label = { Text("${ClipLook.number(speed)}×") },
                    modifier = Modifier.semantics { contentDescription = "${ClipLook.number(speed)} times speed" },
                )
            }
        }
        PanelEnd(
            text = "This clip now lasts ${precise(clip.durationMs)}. Its sound gets higher when it is faster and lower when it is slower.",
            onDone = onDone,
        )
    }
}

/** A clip's picture: turned, mirrored, and cut down to a part of itself. */
@Composable
internal fun PicturePanel(
    clip: Clip,
    onTurn: (Int) -> Unit,
    onFlip: (horizontal: Boolean) -> Unit,
    onCrop: (CropRect) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    var cropping by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        if (cropping) {
            CropSliders(clip = clip, onCrop = onCrop)
            PanelEnd(text = "Each side is cut as you see the picture now.", onDone = { cropping = false })
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextButton(onClick = { onTurn(-1) }) { Text("Turn left") }
                TextButton(onClick = { onTurn(1) }) { Text("Turn right") }
                TextButton(onClick = { onFlip(true) }) { Text("Mirror") }
                TextButton(onClick = { onFlip(false) }) { Text("Flip upside down") }
                TextButton(onClick = { cropping = true }) { Text("Crop") }
                TextButton(onClick = onReset, enabled = !ClipLook.isUntouched(clip)) { Text("Reset picture") }
            }
            PanelEnd(
                text = if (ClipLook.isUntouched(clip)) "The picture is as it is in the video file." else "The video file itself is not changed.",
                onDone = onDone,
            )
        }
    }
}

@Composable
private fun CropSliders(clip: Clip, onCrop: (CropRect) -> Unit) {
    val seen = ClipLook.cropAsSeen(clip)
    val range = 0f..MOST_CUT_FROM_A_SIDE
    val snap: (Float) -> Float = { (it * 100).roundToInt() / 100f }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        CommitSlider(
            name = "Cut from the left",
            value = seen.left,
            range = range,
            snap = snap,
            words = ::percent,
            onCommit = { onCrop(seen.copy(left = it)) },
            modifier = Modifier.weight(1f),
        )
        CommitSlider(
            name = "Cut from the right",
            value = 1f - seen.right,
            range = range,
            snap = snap,
            words = ::percent,
            onCommit = { onCrop(seen.copy(right = 1f - it)) },
            modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        CommitSlider(
            name = "Cut from the top",
            value = seen.top,
            range = range,
            snap = snap,
            words = ::percent,
            onCommit = { onCrop(seen.copy(top = it)) },
            modifier = Modifier.weight(1f),
        )
        CommitSlider(
            name = "Cut from the bottom",
            value = 1f - seen.bottom,
            range = range,
            snap = snap,
            words = ::percent,
            onCommit = { onCrop(seen.copy(bottom = 1f - it)) },
            modifier = Modifier.weight(1f),
        )
    }
}

/** How the picture gets from this clip to the next, or, after the last clip, how the project ends. */
@Composable
internal fun TransitionPanel(clip: Clip, isLast: Boolean, onTransition: (TransitionKind, Long) -> Unit, onDone: () -> Unit) {
    val transition = clip.transitionAfter
    val isCut = transition.kind == TransitionKind.CUT
    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            TransitionKind.entries.forEach { kind ->
                FilterChip(
                    selected = transition.kind == kind,
                    // A transition chosen for the first time gets an ordinary length; one already set keeps its own.
                    onClick = { onTransition(kind, if (isCut) FIRST_TRANSITION_MS else transition.durationMs) },
                    label = { Text(kind.label) },
                )
            }
        }
        CommitSlider(
            name = "Transition length",
            value = if (isCut) FIRST_TRANSITION_MS.toFloat() else transition.durationMs.toFloat(),
            range = Transition.MIN_MS.toFloat()..Transition.MAX_MS.toFloat(),
            snap = { (it / 100).roundToInt() * 100f },
            words = ::seconds,
            onCommit = { onTransition(transition.kind, it.toLong()) },
            enabled = !isCut,
        )
        PanelEnd(
            text = when {
                isCut && isLast -> "The project ends with this clip's last frame."
                isCut -> "The next clip follows at once."
                isLast -> "The project's picture ends by fading out over this length. The sound is not faded; Sound does that."
                else -> "Half of this length is the end of this clip and half the start of the next. The sound is not faded; Sound does that."
            },
            onDone = onDone,
        )
    }
}
