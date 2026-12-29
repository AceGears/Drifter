package com.acegears.drifter.media.playback

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.Timeline
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PreviewState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** Which clip is being shown. */
    val clipIndex: Int = 0,
    /** Picture size of the clip being shown, as it should be displayed; 0 until known. */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Why the clip being shown cannot be played, in words for the user; null when it can. */
    val error: String? = null,
)

/**
 * Plays a video project as it stands, for the Video Editor: the clips one after another, each
 * cut to its used part, muted clips silent. It is an ordinary player given the clips as a
 * list, not a render of the export, so what the export adds on top (one picture size for all
 * clips) is laid out by the screen instead. Sources are only read.
 *
 * Positions are timeline times: milliseconds from the start of the first clip. Call from the
 * main thread.
 */
@Singleton
class ProjectPreview @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var surface: SurfaceView? = null
    private var clips: List<Clip> = emptyList()
    private var starts: List<Long> = emptyList()
    private var totalMs = 0L
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    /**
     * Shows [project] at [timelineMs]. When the clips' sources or cuts differ from what is
     * loaded, playback stops and the new list is loaded; a change that leaves them alone
     * (muting, renaming, export settings) carries on undisturbed.
     */
    fun show(project: Project, timelineMs: Long) {
        val next = project.clips
        val sameCuts = next.size == clips.size && next.indices.all { index ->
            val old = clips[index]
            val new = next[index]
            old.sourceUri == new.sourceUri && old.startMs == new.startMs && old.endMs == new.endMs
        }
        clips = next
        starts = Timeline.starts(project)
        totalMs = project.durationMs
        if (next.isEmpty()) {
            player?.let { exo ->
                exo.pause()
                exo.clearMediaItems()
            }
            _positionMs.value = 0
            _state.value = PreviewState()
            return
        }
        val exo = player ?: create().also { player = it }
        if (!sameCuts || exo.mediaItemCount != next.size) {
            exo.pause()
            val at = timelineMs.coerceIn(0, totalMs)
            val index = Timeline.clipIndexAt(project, at).coerceAtLeast(0)
            exo.setMediaItems(next.map(::item), index, within(index, at))
            exo.prepare()
            _positionMs.value = at
        }
        publish(exo)
    }

    fun attach(view: SurfaceView) {
        surface = view
        player?.setVideoSurfaceView(view)
    }

    fun detach(view: SurfaceView) {
        if (surface === view) surface = null
        player?.clearVideoSurfaceView(view)
    }

    fun play() {
        val exo = player ?: return
        if (clips.isEmpty()) return
        when (exo.playbackState) {
            // After an error: try again from where it stopped.
            Player.STATE_IDLE -> exo.prepare()
            Player.STATE_ENDED -> exo.seekTo(0, 0)
            else -> Unit
        }
        exo.play()
    }

    fun pause() {
        player?.pause()
    }

    fun toggle() {
        if (player?.isPlaying == true) pause() else play()
    }

    fun seekTo(timelineMs: Long) {
        val exo = player ?: return
        if (clips.isEmpty()) return
        val at = timelineMs.coerceIn(0, totalMs)
        val index = starts.indexOfLast { it <= at }.coerceAtLeast(0)
        exo.seekTo(index, within(index, at))
        // Shown at once, so a dragged slider does not wait for the player to catch up.
        _positionMs.value = at
    }

    /** Stops and frees the player. [show] starts a new one. */
    fun release() {
        ticker?.cancel()
        ticker = null
        player?.let { exo ->
            exo.removeListener(listener)
            exo.release()
        }
        player = null
        clips = emptyList()
        starts = emptyList()
        totalMs = 0
        _positionMs.value = 0
        _state.value = PreviewState()
    }

    /** The position inside clip [index] for timeline time [at], kept short of the clip's end so a frame is shown. */
    private fun within(index: Int, at: Long): Long {
        val length = clips[index].durationMs
        return (at - starts[index]).coerceIn(0, (length - END_MARGIN_MS).coerceAtLeast(0))
    }

    private fun item(clip: Clip): MediaItem = MediaItem.Builder()
        .setMediaId(clip.id)
        .setUri(clip.sourceUri)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.startMs)
                .setEndPositionMs(if (clip.endMs >= clip.sourceDurationMs) C.TIME_END_OF_SOURCE else clip.endMs)
                .build(),
        )
        .build()

    private fun create(): ExoPlayer {
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { exo ->
                exo.addListener(listener)
                surface?.let(exo::setVideoSurfaceView)
            }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            ticker?.cancel()
            ticker = null
            if (isPlaying) {
                ticker = scope.launch {
                    while (true) {
                        player?.let(::notePosition)
                        delay(TICK_MS)
                    }
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width <= 0 || videoSize.height <= 0) return
            // Some files store pixels that are not square; the width is corrected for display.
            val width = (videoSize.width * videoSize.pixelWidthHeightRatio).roundToInt().coerceAtLeast(1)
            _state.value = _state.value.copy(videoWidth = width, videoHeight = videoSize.height)
        }

        override fun onPlayerError(error: PlaybackException) {
            val name = clips.getOrNull(player?.currentMediaItemIndex ?: -1)?.sourceName.orEmpty().ifEmpty { "This clip" }
            val reason = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                -> "its file cannot be read. It may have been moved or deleted."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                -> "this device cannot decode its format."
                else -> "it could not be opened (${error.errorCodeName})."
            }
            _state.value = _state.value.copy(error = "$name cannot be played: $reason")
        }
    }

    private fun notePosition(exo: Player) {
        if (clips.isEmpty() || exo.mediaItemCount == 0) return
        val index = exo.currentMediaItemIndex.coerceIn(0, clips.lastIndex)
        val into = exo.currentPosition.coerceIn(0, clips[index].durationMs)
        _positionMs.value = (starts[index] + into).coerceIn(0, totalMs)
    }

    private fun publish(exo: Player) {
        if (clips.isEmpty() || exo.mediaItemCount == 0) return
        val index = exo.currentMediaItemIndex.coerceIn(0, clips.lastIndex)
        // A muted clip plays without its sound, as it will be exported.
        exo.volume = if (clips[index].muted) 0f else 1f
        // A seek that is still being carried out already shows where it is going.
        if (exo.playbackState == Player.STATE_READY || exo.playbackState == Player.STATE_ENDED) notePosition(exo)
        if (exo.playbackState == Player.STATE_ENDED) _positionMs.value = totalMs
        val current = _state.value
        _state.value = current.copy(
            isPlaying = exo.isPlaying,
            isBuffering = exo.playbackState == Player.STATE_BUFFERING,
            clipIndex = index,
            // An error stays until the player is working again.
            error = if (exo.playbackState == Player.STATE_READY) null else current.error,
        )
    }

    private companion object {
        const val TICK_MS = 50L
        const val END_MARGIN_MS = 40L
    }
}
