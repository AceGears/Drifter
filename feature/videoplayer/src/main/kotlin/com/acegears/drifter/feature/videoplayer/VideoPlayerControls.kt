package com.acegears.drifter.feature.videoplayer

import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.common.AspectMode
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.VideoPlayerState

/** The panels that slide up from the bottom of the player. */
internal enum class PlayerSheet { NONE, SPEED, AUDIO, SUBTITLES }

// The player draws white controls over the picture on dark scrims, whatever the app theme:
// a light theme's colours would be unreadable on video.
private val OnVideo = Color.White
private val OnVideoMuted = Color.White.copy(alpha = 0.72f)
private val Scrim = Color.Black.copy(alpha = 0.62f)

/**
 * Everything drawn over the picture while the controls are showing. Empty areas take no
 * touches, so taps and drags there still reach the gesture layer underneath.
 */
@Composable
internal fun PlayerControls(
    viewModel: VideoPlayerViewModel,
    state: VideoPlayerState,
    visible: Boolean,
    skipSeconds: Int,
    aspect: AspectMode,
    orientation: Int,
    pipSupported: Boolean,
    onInteraction: () -> Unit,
    onClose: () -> Unit,
    onLock: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleOrientation: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
) {
    val motion = LocalMotion.current
    val error = state.error
    Box(modifier = Modifier.fillMaxSize()) {
        if (state.buffering && error == null) {
            CircularProgressIndicator(color = OnVideo, modifier = Modifier.align(Alignment.Center).size(48.dp))
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(motion.duration(150))),
            exit = fadeOut(tween(motion.duration(150))),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                TopBar(
                    viewModel = viewModel,
                    state = state,
                    pipSupported = pipSupported,
                    onInteraction = onInteraction,
                    onClose = onClose,
                    onLock = onLock,
                    onEnterPip = onEnterPip,
                    onOpenSheet = onOpenSheet,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                if (error != null) {
                    ErrorPanel(
                        message = error,
                        hasNext = state.hasNext,
                        onRetry = viewModel::retry,
                        onNext = viewModel::next,
                        onClose = onClose,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    TransportRow(
                        viewModel = viewModel,
                        state = state,
                        skipSeconds = skipSeconds,
                        onInteraction = onInteraction,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                BottomBar(
                    viewModel = viewModel,
                    state = state,
                    aspect = aspect,
                    orientation = orientation,
                    onInteraction = onInteraction,
                    onCycleAspect = onCycleAspect,
                    onCycleOrientation = onCycleOrientation,
                    onOpenSheet = onOpenSheet,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    viewModel: VideoPlayerViewModel,
    state: VideoPlayerState,
    pipSupported: Boolean,
    onInteraction: () -> Unit,
    onClose: () -> Unit,
    onLock: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val favorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val external by viewModel.externalSubtitles.collectAsStateWithLifecycle()
    val video = state.video
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Scrim, Color.Transparent)))
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrifterIconButton(DrifterIcons.Back, "Close the player", onClick = onClose, tint = OnVideo)
        Column(modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm)) {
            Text(
                text = video?.title.orEmpty(),
                color = OnVideo,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOfNotNull(
                if (state.count > 1) "${state.index + 1} of ${state.count}" else null,
                VideoLabels.resolution(state.displayWidth, state.displayHeight).ifEmpty { null },
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, color = OnVideoMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        DrifterIconButton(
            icon = if (favorite) DrifterIcons.HeartFilled else DrifterIcons.Heart,
            description = if (favorite) "Remove from favorites" else "Add to favorites",
            onClick = {
                onInteraction()
                viewModel.toggleFavorite()
            },
            tint = if (favorite) MaterialTheme.colorScheme.primary else OnVideo,
        )
        val subtitlesOn = external != null || state.subtitleTracks.any { it.selected }
        DrifterIconButton(
            icon = DrifterIcons.Subtitles,
            description = if (subtitlesOn) "Subtitles, on" else "Subtitles, off",
            onClick = { onOpenSheet(PlayerSheet.SUBTITLES) },
            tint = if (subtitlesOn) MaterialTheme.colorScheme.primary else OnVideo,
        )
        if (state.audioTracks.size > 1) {
            DrifterIconButton(DrifterIcons.Track, "Audio track", onClick = { onOpenSheet(PlayerSheet.AUDIO) }, tint = OnVideo)
        }
        if (pipSupported) {
            DrifterIconButton(DrifterIcons.Pip, "Picture in picture", onClick = onEnterPip, tint = OnVideo)
        }
        DrifterIconButton(DrifterIcons.Lock, "Lock the screen against touches", onClick = onLock, tint = OnVideo)
    }
}

@Composable
private fun TransportRow(
    viewModel: VideoPlayerViewModel,
    state: VideoPlayerState,
    skipSeconds: Int,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val act: (() -> Unit) -> () -> Unit = { action ->
        {
            onInteraction()
            action()
        }
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.count > 1) {
            RoundControl(DrifterIcons.SkipPrevious, "Previous video", enabled = state.hasPrevious, onClick = act(viewModel::previous))
        }
        RoundControl(DrifterIcons.Rewind, "Back $skipSeconds seconds", onClick = act { viewModel.seekBy(-skipSeconds * 1000L) })
        RoundControl(
            icon = if (state.isPlaying) DrifterIcons.Pause else DrifterIcons.Play,
            description = when {
                state.isPlaying -> "Pause"
                state.ended -> "Play again"
                else -> "Play"
            },
            large = true,
            onClick = act(viewModel::togglePlayPause),
        )
        RoundControl(DrifterIcons.Forward, "Forward $skipSeconds seconds", onClick = act { viewModel.seekBy(skipSeconds * 1000L) })
        if (state.count > 1) {
            RoundControl(DrifterIcons.SkipNext, "Next video", enabled = state.hasNext, onClick = act(viewModel::next))
        }
    }
}

@Composable
private fun RoundControl(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    large: Boolean = false,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(if (large) 72.dp else 56.dp)
            .clip(CircleShape)
            .background(Scrim),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) OnVideo else OnVideo.copy(alpha = 0.38f),
            modifier = Modifier.size(if (large) 36.dp else 26.dp),
        )
    }
}

@Composable
private fun BottomBar(
    viewModel: VideoPlayerViewModel,
    state: VideoPlayerState,
    aspect: AspectMode,
    orientation: Int,
    onInteraction: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleOrientation: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val position by viewModel.positionMs.collectAsStateWithLifecycle()
    val loop by viewModel.abRepeat.collectAsStateWithLifecycle()
    // While the thumb is being dragged the slider shows the finger, not the player.
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val shownMs = scrub?.let { (it * duration).toLong() } ?: position

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Scrim)))
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
    ) {
        if (state.audioUnsupported) {
            Text(
                "This video's sound is in a format this device cannot play.",
                color = OnVideo,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = Spacing.xs),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(TimeFormat.duration(shownMs), color = OnVideo, style = MaterialTheme.typography.labelLarge)
            Slider(
                value = scrub ?: (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = {
                    scrub = it
                    onInteraction()
                },
                onValueChangeFinished = {
                    scrub?.let { viewModel.seekTo((it * duration).toLong()) }
                    scrub = null
                },
                enabled = state.durationMs > 0,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Spacing.sm)
                    .semantics {
                        contentDescription = "Position in the video"
                        stateDescription = "${TimeFormat.duration(shownMs)} of ${TimeFormat.duration(state.durationMs)}"
                    },
            )
            Text(TimeFormat.duration(state.durationMs), color = OnVideo, style = MaterialTheme.typography.labelLarge)
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlChip(
                icon = DrifterIcons.Speed,
                text = speedLabel(state.speed),
                description = "Playback speed, ${speedLabel(state.speed)}",
                active = state.speed != 1f,
                onClick = { onOpenSheet(PlayerSheet.SPEED) },
            )
            ControlChip(
                icon = DrifterIcons.Aspect,
                text = aspect.label,
                description = "Picture size, ${aspect.label}. Changes to the next size.",
                active = aspect != AspectMode.FIT,
                onClick = {
                    onInteraction()
                    onCycleAspect()
                },
            )
            val rotation = when (orientation) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> "Landscape"
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT -> "Portrait"
                else -> "Auto-rotate"
            }
            ControlChip(
                icon = DrifterIcons.Rotate,
                text = rotation,
                description = "Screen rotation, $rotation. Changes to the next setting.",
                active = orientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
                onClick = {
                    onInteraction()
                    onCycleOrientation()
                },
            )
            val current = loop
            val abText = when {
                current == null -> "A–B"
                current.endMs == null -> "A ${TimeFormat.duration(current.startMs)} – set B"
                else -> "A–B on"
            }
            ControlChip(
                icon = null,
                text = abText,
                description = when {
                    current == null -> "A to B repeat, off. Marks the start of the loop."
                    current.endMs == null -> "A to B repeat, start marked. Marks the end and begins looping."
                    else -> "A to B repeat, on. Turns it off."
                },
                active = current != null,
                onClick = {
                    onInteraction()
                    viewModel.cycleAbRepeat()
                },
            )
            ControlChip(
                icon = DrifterIcons.RepeatOne,
                text = "Loop",
                description = if (state.loop) "Loop this video, on" else "Loop this video, off",
                active = state.loop,
                onClick = {
                    onInteraction()
                    viewModel.setLoop(!state.loop)
                },
            )
        }
    }
}

/** A labelled control in the bottom row. Its state is in its text and spoken description, not only its colour. */
@Composable
private fun ControlChip(icon: ImageVector?, text: String, description: String, active: Boolean, onClick: () -> Unit) {
    val color = if (active) MaterialTheme.colorScheme.primary else OnVideo
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.xs))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun ErrorPanel(
    message: String,
    hasNext: Boolean,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(Spacing.xl)
            .widthIn(max = 420.dp)
            .background(Scrim, RoundedCornerShape(16.dp))
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = OnVideo, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilledTonalButton(onClick = onRetry) { Text("Try again") }
            if (hasNext) OutlinedButton(onClick = onNext) { Text("Next video", color = OnVideo) }
            OutlinedButton(onClick = onClose) { Text("Close", color = OnVideo) }
        }
    }
}

/** Covers the player while it is locked: touches do nothing except reveal the unlock button. */
@Composable
internal fun LockedOverlay(showButton: Boolean, onTouch: () -> Unit, onUnlock: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onTouch() } },
    ) {
        if (showButton) {
            FilledTonalButton(
                onClick = onUnlock,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(bottom = Spacing.xxl),
            ) {
                Icon(DrifterIcons.Unlock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text("Unlock")
            }
        }
    }
}

/** What a gesture just changed: an icon, a few words and, for brightness and volume, a level bar. */
@Composable
internal fun GestureFeedbackPill(feedback: GestureFeedback) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .background(Scrim, RoundedCornerShape(16.dp))
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Icon(feedback.icon, contentDescription = null, tint = OnVideo, modifier = Modifier.size(24.dp))
                Text(feedback.text, color = OnVideo, style = MaterialTheme.typography.titleMedium)
            }
            feedback.level?.let { level ->
                LinearProgressIndicator(
                    progress = { level },
                    color = OnVideo,
                    trackColor = OnVideo.copy(alpha = 0.25f),
                    modifier = Modifier.width(160.dp).height(4.dp),
                )
            }
        }
    }
}

internal fun speedLabel(speed: Float): String {
    val hundredths = (speed * 100).toInt()
    return when {
        hundredths % 100 == 0 -> "${hundredths / 100}×"
        hundredths % 10 == 0 -> "${hundredths / 100}.${hundredths % 100 / 10}×"
        else -> "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}×"
    }
}
