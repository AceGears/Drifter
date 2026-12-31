package com.acegears.drifter.media.export

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.transformer.CompositionPlayer
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.FrameSize
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.Timeline
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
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
    /** The size of the picture the preview draws, which is the export's shape; the view showing it must have this shape. */
    val frame: FrameSize = FrameSize(1280, 720),
    /** Why the project cannot be played, in words for the user; null when it can. */
    val error: String? = null,
)

/**
 * Plays a video project as it stands, for the Video Editor. It is given the same description
 * of the clips as the export ([ProjectComposition]) and plays it with Media3's composition
 * player, so every clip is shown and heard as it will be exported: cut, at its speed and
 * loudness, cropped, flipped and turned, fitted into the export's shape. Sources are only read.
 *
 * Positions are timeline times: milliseconds from the start of the first clip. Call from the
 * main thread.
 */
@Singleton
class ProjectPreview @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: CompositionPlayer? = null
    private var surface: SurfaceView? = null

    /** The view the player has been given; it refuses to give back any other. */
    private var shownOn: SurfaceView? = null
    private var loaded: List<Clip> = emptyList()
    private var starts: List<Long> = emptyList()
    private var totalMs = 0L
    private var ticker: Job? = null

    /** The project as last shown, kept so that the player can be replaced by a new one playing the same. */
    private var shown: Project? = null
    private var startWatch: Job? = null

    /** True while a new player is being put in the old one's place: the watch must not be stopped by its own work. */
    private var replacing = false

    /** How many players in a row were replaced without one of them playing. */
    private var replacements = 0

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    /**
     * Where the playhead was last put while the preview stood still. Until it plays again
     * that is where it is: the player's own report can be of a seek before this one, which
     * would move the playhead back under a second press of a frame step.
     */
    private var put: Long? = null

    /**
     * Shows [project] at [timelineMs]. When anything that is seen or heard differs from what
     * is loaded, playback stops and the project is loaded again; a change that leaves the
     * clips and the frame alone (renaming, the export's file settings) carries on undisturbed.
     */
    fun show(project: Project, timelineMs: Long) {
        val frame = ExportPlan.previewFrame(project)
        if (project.clips.isEmpty()) {
            release()
            return
        }
        val unchanged = player != null && project.clips == loaded && frame == _state.value.frame
        shown = project
        totalMs = project.durationMs
        starts = Timeline.starts(project)
        if (!unchanged) {
            val exo = player ?: create().also { player = it }
            val at = timelineMs.coerceIn(0, (totalMs - END_MARGIN_MS).coerceAtLeast(0))
            if (!replacing) startWatch?.cancel()
            exo.pause()
            _state.value = _state.value.copy(frame = frame, error = null)
            try {
                exo.setComposition(ProjectComposition.preview(project, frame), at)
                exo.prepare()
                loaded = project.clips
            } catch (error: IllegalArgumentException) {
                // The library refuses a description it cannot play; the reason is its own.
                loaded = emptyList()
                _state.value = _state.value.copy(error = "This project cannot be previewed (${error.message ?: "unknown reason"}).")
            }
            _positionMs.value = at
            put = null
        }
        player?.let(::publish)
    }

    fun attach(view: SurfaceView) {
        surface = view
        player?.let { exo ->
            exo.setVideoSurfaceView(view)
            shownOn = view
        }
    }

    fun detach(view: SurfaceView) {
        if (surface === view) surface = null
        if (shownOn === view) {
            player?.clearVideoSurfaceView(view)
            shownOn = null
        }
    }

    fun play() {
        val exo = player ?: return
        if (loaded.isEmpty()) return
        when (exo.playbackState) {
            // After an error: try again from where it stopped, with a new player. One that has
            // reported an error has not been seen to play again when asked to.
            Player.STATE_IDLE -> if (exo.playerError != null) {
                replace(thenPlay = true)
                watchTheStart()
                return
            } else {
                exo.prepare()
            }
            Player.STATE_ENDED -> exo.seekTo(0)
            else -> Unit
        }
        exo.play()
        watchTheStart()
    }

    /** A new player in the old one's place, given the same project at the same place. */
    private fun replace(thenPlay: Boolean) {
        val project = shown ?: return
        val at = _positionMs.value
        val view = surface
        replacing = true
        try {
            release()
            surface = view
            show(project, at)
            if (thenPlay) player?.play()
        } finally {
            replacing = false
        }
    }

    /**
     * Twice, on the Android 10 emulator, Play was pressed after several edits in a row and the
     * player never began: no error, no picture moving, for a minute and a half. A third time
     * the player had reported a timeout of its own (see [listener]), which points at one of
     * its inner players not letting go of the picture or not ending in the time the library
     * allows, after which it does not play again. So a player that has not begun a while after
     * Play is replaced by a new one given the same project at the same place, once; if that one
     * does not begin either, the screen says so instead of showing a Play button that does nothing.
     */
    private fun watchTheStart() {
        startWatch?.cancel()
        startWatch = scope.launch {
            delay(START_PATIENCE_MS)
            if (!stuck()) return@launch
            replace(thenPlay = true)
            delay(START_PATIENCE_MS)
            if (stuck()) {
                player?.pause()
                _state.value = _state.value.copy(
                    error = "The preview is not starting. Close the project and open it again; exporting does not depend on the preview.",
                )
            }
        }
    }

    /** Asked to play, without an error to show, and still not playing. */
    private fun stuck(): Boolean {
        val exo = player ?: return false
        return loaded.isNotEmpty() && !exo.isPlaying && exo.playbackState != Player.STATE_ENDED && _state.value.error == null
    }

    fun pause() {
        startWatch?.cancel()
        player?.pause()
    }

    fun toggle() {
        if (player?.isPlaying == true) pause() else play()
    }

    /**
     * Pauses and says where the playhead is. While it plays, [positionMs] is behind the
     * player by up to a tick: the player itself is asked, so that a step from here starts
     * at the picture that was showing.
     */
    fun pauseHere(): Long {
        val exo = player
        val wasPlaying = exo?.isPlaying == true
        pause()
        if (exo != null && wasPlaying) notePosition(exo)
        return _positionMs.value
    }

    fun seekTo(timelineMs: Long) {
        val exo = player ?: return
        if (loaded.isEmpty()) return
        // Kept short of the very end, so that a frame is shown there.
        val at = timelineMs.coerceIn(0, (totalMs - END_MARGIN_MS).coerceAtLeast(0))
        exo.seekTo(at)
        // Shown at once, so a dragged slider does not wait for the player to catch up.
        val shownAt = timelineMs.coerceIn(0, totalMs)
        put = if (exo.isPlaying) null else shownAt
        _positionMs.value = shownAt
    }

    /** Stops and frees the player. [show] starts a new one. */
    fun release() {
        ticker?.cancel()
        ticker = null
        if (!replacing) {
            startWatch?.cancel()
            replacements = 0
        }
        player?.let { exo ->
            exo.removeListener(listener)
            exo.release()
        }
        player = null
        shownOn = null
        loaded = emptyList()
        starts = emptyList()
        totalMs = 0
        put = null
        _positionMs.value = 0
        _state.value = PreviewState()
    }

    private fun create(): CompositionPlayer {
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        return CompositionPlayer.Builder(context)
            .setAudioAttributes(attributes, true)
            .build()
            .also { exo ->
                exo.addListener(listener)
                surface?.let { view ->
                    exo.setVideoSurfaceView(view)
                    shownOn = view
                }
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
                put = null
                replacements = 0
                ticker = scope.launch {
                    while (true) {
                        player?.let(::notePosition)
                        delay(TICK_MS)
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // An error that is not about a file or its format is the player's own. Two have been
            // seen, both on emulators after a project was loaded again following several edits: a
            // timeout (Android 10: an inner player did not let go of the picture, or did not end,
            // in the time the library allows) and a failure in drawing the picture (Android 11).
            // Nothing is wrong with the project then, and the player does not play again: a new
            // one takes its place, at most twice running, before the error is shown.
            if (error.errorCode !in FILE_ERRORS && replacements < MAX_REPLACEMENTS) {
                replacements++
                val failed = player
                val wasToPlay = failed?.playWhenReady == true
                scope.launch {
                    // Not from inside the failed player's own callback.
                    delay(REPLACE_AFTER_MS)
                    if (player !== failed || failed == null) return@launch
                    replace(thenPlay = wasToPlay)
                    if (wasToPlay) watchTheStart()
                }
                return
            }
            val index = starts.indexOfLast { it <= _positionMs.value }
            val name = loaded.getOrNull(index)?.sourceName.orEmpty().ifEmpty { "A clip" }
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
                // The library's own words for what gave up or what could not be drawn; no file is named in them.
                PlaybackException.ERROR_CODE_TIMEOUT,
                PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
                -> "the preview player failed three times running (${error.errorCodeName}: ${inTheLibrarysWords(error)})."
                else -> "it could not be opened (${error.errorCodeName})."
            }
            _state.value = _state.value.copy(error = "$name cannot be played: $reason")
        }
    }

    /** The innermost reason the library gives for an error of its own, shortened. */
    private fun inTheLibrarysWords(error: PlaybackException): String =
        generateSequence(error as Throwable) { it.cause }.mapNotNull { it.message }.lastOrNull()?.take(100) ?: "no reason given"

    private fun notePosition(exo: Player) {
        if (loaded.isEmpty()) return
        _positionMs.value = put?.takeUnless { exo.isPlaying } ?: exo.currentPosition.coerceIn(0, totalMs)
    }

    private fun publish(exo: Player) {
        if (loaded.isEmpty()) return
        // A seek that is still being carried out already shows where it is going.
        if (exo.playbackState == Player.STATE_READY) notePosition(exo)
        if (exo.playbackState == Player.STATE_ENDED) _positionMs.value = totalMs
        val current = _state.value
        _state.value = current.copy(
            isPlaying = exo.isPlaying,
            isBuffering = exo.playbackState == Player.STATE_BUFFERING,
            // An error stays until the player is working again.
            error = if (exo.playbackState == Player.STATE_READY) null else current.error,
        )
    }

    private companion object {
        const val TICK_MS = 50L
        const val END_MARGIN_MS = 40L
        const val START_PATIENCE_MS = 6_000L
        const val MAX_REPLACEMENTS = 2

        /** Errors that a new player would only meet again. */
        val FILE_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        )
        const val REPLACE_AFTER_MS = 50L
    }
}
