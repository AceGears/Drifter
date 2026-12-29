package com.acegears.drifter.feature.videoplayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.AspectMode
import com.acegears.drifter.core.common.TapZone
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoFrame
import com.acegears.drifter.core.common.VideoGestures
import com.acegears.drifter.core.designsystem.DrifterIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What a gesture just did, shown briefly in the middle of the picture. */
internal data class GestureFeedback(val icon: ImageVector, val text: String, val level: Float? = null)

/**
 * The full-screen video player. It covers the whole app, hides the system bars and keeps the
 * screen on while a video plays. Closing it (the back gesture or the close button) saves the
 * position and frees the decoder.
 */
@Composable
fun VideoPlayerScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: VideoPlayerViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs = viewModel.preferences.collectAsStateWithLifecycle().value
    val inPip by viewModel.inPictureInPicture.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val currentOnClose by rememberUpdatedState(onClose)

    // Nothing is open, for example after Android restarted the app: there is nothing to show.
    LaunchedEffect(state.isOpen) { if (!state.isOpen) currentOnClose() }
    if (prefs == null || !state.isOpen) {
        Box(modifier.fillMaxSize().background(Color.Black))
        return
    }

    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var orientation by rememberSaveable { mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }
    // Any touch on a control bumps this, which restarts the countdown to hiding them.
    var interactions by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var feedback by remember { mutableStateOf<GestureFeedback?>(null) }
    var zoom by remember(state.video?.id) { mutableFloatStateOf(1f) }
    var pan by remember(state.video?.id) { mutableStateOf(Offset.Zero) }
    val aspect = AspectMode.fromKey(prefs.videoAspect)
    val skipMs = prefs.videoSkipSeconds * 1000L

    val close = {
        viewModel.close()
        currentOnClose()
    }
    BackHandler {
        when {
            sheet != PlayerSheet.NONE -> sheet = PlayerSheet.NONE
            locked -> controlsVisible = true
            else -> close()
        }
    }

    // Leaving the screen any other way (the overlay being dropped) must also stop playback,
    // but a rebuild of the activity for a configuration change must not.
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations != true) viewModel.close() }
    }

    // System bars away, screen kept on while playing, and everything put back on leaving.
    DisposableEffect(activity) {
        val window = activity?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            insets?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
            if (activity?.isChangingConfigurations != true) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
    LaunchedEffect(state.isPlaying, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        if (state.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    LaunchedEffect(orientation, activity) { activity?.requestedOrientation = orientation }

    // Video does not play unseen: there is no background playback for video yet. A floating
    // window keeps the activity started, so playback continues there.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }

    // Picture-in-picture: keep the system's idea of the window current, and listen for its button.
    val pipSupported = remember(context) { VideoPip.isSupported(context) }
    // Where the picture is in the window; the floating window grows out of it.
    var pipSource by remember { mutableStateOf<android.graphics.Rect?>(null) }
    LaunchedEffect(state.isPlaying, state.displayWidth, state.displayHeight, prefs.videoAutoPip, activity, pipSource) {
        viewModel.notePictureSource(pipSource)
        if (pipSupported && activity != null) {
            val auto = prefs.videoAutoPip && state.isPlaying
            activity.setPictureInPictureParams(
                VideoPip.params(activity, state.displayWidth, state.displayHeight, state.isPlaying, auto, pipSource),
            )
        }
    }
    DisposableEffect(context, pipSupported) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(received: Context, intent: Intent) {
                viewModel.togglePlayPause()
            }
        }
        if (pipSupported) {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(VideoPip.ACTION_TOGGLE_PLAYBACK),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose {
            if (pipSupported) {
                context.unregisterReceiver(receiver)
                viewModel.notePictureSource(null)
                // The player is gone: going home must no longer shrink the app into a window.
                activity?.setPictureInPictureParams(VideoPip.params(context, 0, 0, isPlaying = false, autoEnter = false))
            }
        }
    }

    // Controls hide themselves while playing and nothing is being touched.
    LaunchedEffect(controlsVisible, state.isPlaying, interactions, sheet, locked) {
        if (controlsVisible && state.isPlaying && sheet == PlayerSheet.NONE) {
            delay((if (locked) LOCK_HINT_SECONDS else prefs.videoControlsHideSeconds) * 1000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(FEEDBACK_MS)
            feedback = null
        }
    }

    // Values captured when a drag begins.
    var dragStartMs by remember { mutableLongStateOf(0L) }
    var dragTargetMs by remember { mutableLongStateOf(0L) }
    var dragStartLevel by remember { mutableFloatStateOf(0f) }
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val handlers = GestureHandlers(
        onTap = { controlsVisible = !controlsVisible },
        onDoubleTap = { zone ->
            when (zone) {
                TapZone.LEFT -> {
                    viewModel.seekBy(-skipMs)
                    feedback = GestureFeedback(DrifterIcons.Rewind, "− ${prefs.videoSkipSeconds} s")
                }
                TapZone.RIGHT -> {
                    viewModel.seekBy(skipMs)
                    feedback = GestureFeedback(DrifterIcons.Forward, "+ ${prefs.videoSkipSeconds} s")
                }
                TapZone.CENTER -> {
                    feedback = if (state.isPlaying) GestureFeedback(DrifterIcons.Pause, "Paused") else GestureFeedback(DrifterIcons.Play, "Playing")
                    viewModel.togglePlayPause()
                }
            }
        },
        onHoldStart = {
            if (state.isPlaying) {
                viewModel.beginHoldSpeed()
                feedback = GestureFeedback(DrifterIcons.Speed, "2× while held")
            }
        },
        onHoldEnd = { viewModel.endHoldSpeed() },
        onDragStart = { kind ->
            when (kind) {
                DragKind.SEEK -> {
                    dragStartMs = viewModel.positionMs.value
                    dragTargetMs = dragStartMs
                }
                DragKind.BRIGHTNESS -> {
                    val current = activity?.window?.attributes?.screenBrightness ?: -1f
                    // Negative means "the system's own brightness", which an app cannot read reliably.
                    dragStartLevel = if (current < 0f) DEFAULT_BRIGHTNESS else current
                }
                DragKind.VOLUME -> {
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    dragStartLevel = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                }
            }
        },
        onDrag = { kind, travel, extent ->
            when (kind) {
                DragKind.SEEK -> {
                    val delta = VideoGestures.seekDeltaMs(travel, extent, state.durationMs)
                    dragTargetMs = VideoGestures.seekTarget(dragStartMs, delta, state.durationMs)
                    val sign = if (dragTargetMs >= dragStartMs) "+" else "−"
                    val moved = TimeFormat.duration(kotlin.math.abs(dragTargetMs - dragStartMs))
                    feedback = GestureFeedback(
                        if (dragTargetMs >= dragStartMs) DrifterIcons.Forward else DrifterIcons.Rewind,
                        "${TimeFormat.duration(dragTargetMs)}  ($sign$moved)",
                    )
                }
                DragKind.BRIGHTNESS -> {
                    val level = VideoGestures.levelAfterDrag(dragStartLevel, travel, extent).coerceAtLeast(MIN_BRIGHTNESS)
                    activity?.window?.let { it.attributes = it.attributes.apply { screenBrightness = level } }
                    feedback = GestureFeedback(DrifterIcons.Brightness, "Brightness ${(level * 100).roundToInt()}%", level)
                }
                DragKind.VOLUME -> {
                    val level = VideoGestures.levelAfterDrag(dragStartLevel, travel, extent)
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    feedback = try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0)
                        GestureFeedback(DrifterIcons.Volume, "Volume ${(level * 100).roundToInt()}%", level)
                    } catch (_: SecurityException) {
                        // Some phones refuse volume changes from apps while Do Not Disturb is on.
                        GestureFeedback(DrifterIcons.Volume, "Volume is locked by the phone right now")
                    }
                }
            }
        },
        onDragEnd = { kind -> if (kind == DragKind.SEEK) viewModel.seekTo(dragTargetMs) },
        onTransform = { zoomChange, panChange ->
            zoom = (zoom * zoomChange).coerceIn(1f, VideoFrame.MAX_ZOOM)
            pan = if (zoom == 1f) Offset.Zero else pan + panChange
            if (zoomChange != 1f) feedback = GestureFeedback(DrifterIcons.Aspect, "Zoom ${(zoom * 100).roundToInt()}%")
        },
    )
    val gestures = GestureConfig(
        doubleTap = prefs.videoGestureDoubleTap,
        seek = prefs.videoGestureSeek,
        brightness = prefs.videoGestureBrightness,
        volume = prefs.videoGestureVolume,
        zoom = prefs.videoGestureZoom,
        holdSpeed = prefs.videoGestureHoldSpeed,
    )
    val touchModifier = if (locked || inPip) Modifier else Modifier.videoGestures(gestures, handlers)

    var boxInWindow by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { boxInWindow = it.positionInWindow() }
            .background(Color.Black)
            .clipToBounds()
            .then(touchModifier),
    ) {
        val boxWidth = constraints.maxWidth
        val boxHeight = constraints.maxHeight
        val rect = VideoFrame.place(
            boxWidth.toFloat(), boxHeight.toFloat(), state.displayWidth, state.displayHeight,
            if (inPip) AspectMode.FIT else aspect,
            if (inPip) 1f else zoom,
            pan.x, pan.y,
        )
        if (!inPip) {
            val seen = VideoFrame.visible(rect, boxWidth.toFloat(), boxHeight.toFloat())
            val source = seen?.let {
                val left = (boxInWindow.x + it.left).roundToInt()
                val top = (boxInWindow.y + it.top).roundToInt()
                android.graphics.Rect(left, top, left + it.width.roundToInt(), top + it.height.roundToInt())
            }
            SideEffect { if (pipSource != source) pipSource = source }
        }
        // Keep the stored pan inside what placement allowed, so dragging back responds at once.
        val allowedPan = Offset(rect.left - (boxWidth - rect.width) / 2f, rect.top - (boxHeight - rect.height) / 2f)
        LaunchedEffect(allowedPan) { if (!inPip && allowedPan != pan) pan = allowedPan }

        AndroidView(
            factory = { viewContext -> SurfaceView(viewContext).also(viewModel::attach) },
            onRelease = viewModel::detach,
            modifier = Modifier.layout { measurable, _ ->
                val width = rect.width.roundToInt().coerceAtLeast(1)
                val height = rect.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(boxWidth, boxHeight) { placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
            },
        )

        SubtitleOverlay(viewModel = viewModel, prefs = prefs, compact = inPip)

        if (!inPip) {
            feedback?.let { GestureFeedbackPill(it) }
            if (locked) {
                LockedOverlay(
                    showButton = controlsVisible,
                    onTouch = { controlsVisible = true },
                    onUnlock = {
                        locked = false
                        controlsVisible = true
                    },
                )
            } else {
                PlayerControls(
                    viewModel = viewModel,
                    state = state,
                    visible = controlsVisible || state.error != null || state.ended,
                    skipSeconds = prefs.videoSkipSeconds,
                    aspect = aspect,
                    orientation = orientation,
                    pipSupported = pipSupported,
                    onInteraction = { interactions++ },
                    onClose = close,
                    onLock = {
                        locked = true
                        controlsVisible = true
                    },
                    onCycleAspect = {
                        val next = AspectMode.entries[(aspect.ordinal + 1) % AspectMode.entries.size]
                        viewModel.setAspect(next)
                        zoom = 1f
                        pan = Offset.Zero
                        feedback = GestureFeedback(DrifterIcons.Aspect, next.label)
                    },
                    onCycleOrientation = {
                        orientation = when (orientation) {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    },
                    onEnterPip = {
                        if (activity != null) VideoPip.enter(activity, state.displayWidth, state.displayHeight, state.isPlaying, pipSource)
                    },
                    onOpenSheet = { sheet = it },
                )
            }
        }
    }

    if (sheet != PlayerSheet.NONE && !inPip) {
        PlayerSheetHost(sheet = sheet, viewModel = viewModel, state = state, onDismiss = { sheet = PlayerSheet.NONE })
    }
}

private const val FEEDBACK_MS = 800L
private const val LOCK_HINT_SECONDS = 2
private const val DEFAULT_BRIGHTNESS = 0.5f
private const val MIN_BRIGHTNESS = 0.01f
