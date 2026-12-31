package com.acegears.drifter.media.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.acegears.drifter.core.model.RepeatMode
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.media.dsp.PlayFade
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** An A–B loop. [endMs] is null while only the start has been marked. */
data class AbRepeat(val startMs: Long, val endMs: Long?)

data class QueueItem(
    val trackId: Long,
    val title: String,
    val artist: String,
    val artworkUri: String,
    val durationMs: Long,
)

/** What is playing, as the UI needs it. The play position is published separately. */
data class PlaybackUiState(
    val connected: Boolean = false,
    val trackId: Long = -1,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUri: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val speed: Float = 1f,
    /** 1 is the original pitch; changing it does not change the speed. */
    val pitch: Float = 1f,
    val queue: List<QueueItem> = emptyList(),
    val queueIndex: Int = -1,
) {
    val hasMedia: Boolean get() = queueIndex >= 0 && queue.isNotEmpty()
}

/**
 * The app's only way to control playback: a wrapper around a [MediaController] connected to
 * [PlaybackService]. Commands issued before the connection is ready are run once it is.
 * All methods must be called on the main thread.
 */
@Singleton
class PlayerConnection @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = ArrayList<(MediaController) -> Unit>()
    private var ticker: Job? = null

    // Until when a pause asked for here is taken as done, whatever the player still says (uptime).
    private var pausingUntilMs = 0L
    private var pauseSettled: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private var sleepJob: Job? = null
    private val _sleepTimerEndsAtMs = MutableStateFlow<Long?>(null)

    /** Wall-clock time at which the sleep timer will pause playback, or null when it is off. */
    val sleepTimerEndsAtMs: StateFlow<Long?> = _sleepTimerEndsAtMs.asStateFlow()

    private val _abRepeat = MutableStateFlow<AbRepeat?>(null)

    /** The A–B loop in the current track, or null. Cleared when the track changes. */
    val abRepeat: StateFlow<AbRepeat?> = _abRepeat.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One message per track that could not be played. */
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    /** Connects to the playback service if not already connected or connecting. */
    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val connected = future.get()
                    controller = connected
                    connected.addListener(listener)
                    publish(connected, rebuildQueue = true)
                    val queued = ArrayList(pending)
                    pending.clear()
                    queued.forEach { it(connected) }
                } catch (_: Exception) {
                    // The service could not be reached; a later command will try again.
                    controllerFuture = null
                    pending.clear()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    // Commands

    fun playTracks(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        withController { player ->
            player.setMediaItems(tracks.map { it.toMediaItem() }, index, C.TIME_UNSET)
            player.prepare()
            start(player)
        }
    }

    fun shuffleTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { player ->
            player.shuffleModeEnabled = true
            player.setMediaItems(tracks.map { it.toMediaItem() }, tracks.indices.random(), C.TIME_UNSET)
            player.prepare()
            start(player)
        }
    }

    fun playNext(track: Track) = withController { player ->
        if (player.mediaItemCount == 0) {
            player.setMediaItem(track.toMediaItem())
            player.prepare()
        } else {
            player.addMediaItem(player.currentMediaItemIndex + 1, track.toMediaItem())
        }
    }

    /**
     * Shows [tracks] with the details they have now wherever they stand in the queue (after
     * their details or their album's name were edited). The player takes new details for the
     * same file without interrupting what plays. No player is started for this: a queue that
     * is only saved is read from the library, as it now is, when it is next restored.
     */
    fun refresh(tracks: List<Track>) {
        val player = controller ?: return
        val byId = tracks.associateBy { it.id.toString() }
        for (index in 0 until player.mediaItemCount) {
            val track = byId[player.getMediaItemAt(index).mediaId] ?: continue
            player.replaceMediaItem(index, track.toMediaItem())
        }
    }

    fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { player ->
            val wasEmpty = player.mediaItemCount == 0
            player.addMediaItems(tracks.map { it.toMediaItem() })
            if (wasEmpty) player.prepare()
        }
    }

    fun togglePlayPause() = withController { player ->
        if (shownPlaying(player)) {
            // With a fade at pause set the player goes on for the fade's length. The screens say
            // "paused" from the press: a second press then means Play, and turns the fade round.
            pausingUntilMs = SystemClock.uptimeMillis() + PAUSE_SETTLES_MS
            player.pause()
            publish(player, rebuildQueue = false)
            pauseSettled?.cancel()
            pauseSettled = scope.launch {
                delay(PAUSE_SETTLES_MS)
                controller?.let { publish(it, rebuildQueue = false) }
            }
        } else {
            when (player.playbackState) {
                Player.STATE_IDLE -> player.prepare()
                Player.STATE_ENDED -> player.seekToDefaultPosition(0)
                else -> Unit
            }
            start(player)
        }
    }

    /** Whether the screens should say that music plays: it does, and no pause asked for here is on its way. */
    private fun shownPlaying(player: Player): Boolean = player.isPlaying && SystemClock.uptimeMillis() >= pausingUntilMs

    private fun start(player: Player) {
        pausingUntilMs = 0L
        player.play()
    }

    fun next() = withController { it.seekToNextMediaItem() }

    /** Restarts the current track, or goes to the previous one when near its start. */
    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { player ->
        player.seekTo(positionMs.coerceAtLeast(0))
        _positionMs.value = positionMs.coerceAtLeast(0)
    }

    fun skipTo(queueIndex: Int) = withController { player ->
        if (queueIndex in 0 until player.mediaItemCount) {
            player.seekToDefaultPosition(queueIndex)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            start(player)
        }
    }

    fun setShuffle(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    fun cycleRepeat() = withController { player ->
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setSpeed(speed: Float) = withController { player ->
        player.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 4f), player.playbackParameters.pitch)
    }

    /** Changes pitch without changing speed. 1 is the original pitch. */
    fun setPitch(pitch: Float) = withController { player ->
        player.playbackParameters = PlaybackParameters(player.playbackParameters.speed, pitch.coerceIn(0.5f, 2f))
    }

    /** Makes a queue item current without starting playback if it is paused. */
    fun selectQueueItem(queueIndex: Int) = withController { player ->
        if (queueIndex in 0 until player.mediaItemCount && queueIndex != player.currentMediaItemIndex) {
            player.seekToDefaultPosition(queueIndex)
        }
    }

    // Sleep timer

    /** Fades out and pauses after [minutes]. Replaces any timer already running. */
    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        val durationMs = minutes.coerceIn(1, 720) * 60_000L
        _sleepTimerEndsAtMs.value = System.currentTimeMillis() + durationMs
        sleepJob = scope.launch {
            delay(durationMs)
            controller?.let { player ->
                if (player.isPlaying) {
                    for (step in FADE_STEPS - 1 downTo 0) {
                        player.volume = step / FADE_STEPS.toFloat()
                        delay(FADE_STEP_MS)
                    }
                    player.pause()
                    player.volume = 1f
                }
            }
            _sleepTimerEndsAtMs.value = null
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimerEndsAtMs.value = null
        controller?.volume = 1f
    }

    // A–B repeat

    /** First call marks A, the second marks B and starts looping, the third clears the loop. */
    fun cycleAbRepeat() = withController { player ->
        val position = player.currentPosition.coerceAtLeast(0)
        val loop = _abRepeat.value
        _abRepeat.value = when {
            loop == null -> AbRepeat(position, null)
            loop.endMs == null && position > loop.startMs + MIN_LOOP_MS -> loop.copy(endMs = position)
            else -> null
        }
        restartTicker(player)
    }

    fun moveQueueItem(from: Int, to: Int) = withController { player ->
        val count = player.mediaItemCount
        if (from in 0 until count && to in 0 until count && from != to) player.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) = withController { player ->
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    fun clearQueue() = withController { it.clearMediaItems() }

    // Internals

    private fun withController(action: (MediaController) -> Unit) {
        val ready = controller
        if (ready != null) {
            action(ready)
        } else {
            pending += action
            connect()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val queueChanged = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_METADATA_CHANGED,
            )
            publish(player, rebuildQueue = queueChanged)
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) _abRepeat.value = null
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) restartTicker(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            val title = controller?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
            _errors.tryEmit(if (title.isEmpty()) "A track could not be played" else "Could not play \"$title\"")
        }
    }

    private fun publish(player: Player, rebuildQueue: Boolean) {
        val current = player.currentMediaItem
        val metadata = current?.mediaMetadata
        val reported = player.duration
        val previous = _state.value
        _state.value = PlaybackUiState(
            connected = true,
            trackId = current?.trackId ?: -1L,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            album = metadata?.albumTitle?.toString().orEmpty(),
            artworkUri = metadata?.artworkUri?.toString().orEmpty(),
            isPlaying = shownPlaying(player),
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            durationMs = if (reported != C.TIME_UNSET && reported > 0) reported else current?.knownDurationMs ?: 0L,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode.toModel(),
            speed = player.playbackParameters.speed,
            pitch = player.playbackParameters.pitch,
            queue = if (rebuildQueue) buildQueue(player) else previous.queue,
            queueIndex = if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex,
        )
        _positionMs.value = player.currentPosition.coerceAtLeast(0)
    }

    private fun buildQueue(player: Player): List<QueueItem> {
        val count = player.mediaItemCount
        val items = ArrayList<QueueItem>(count)
        for (index in 0 until count) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            items += QueueItem(
                trackId = item.trackId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                artworkUri = metadata.artworkUri?.toString().orEmpty(),
                durationMs = item.knownDurationMs,
            )
        }
        return items
    }

    /** Polls the position only while something is actually playing. */
    private fun restartTicker(player: Player) {
        ticker?.cancel()
        if (!player.isPlaying) return
        ticker = scope.launch {
            while (isActive) {
                val position = player.currentPosition.coerceAtLeast(0)
                val loop = _abRepeat.value
                val loopEnd = loop?.endMs
                if (loop != null && loopEnd != null && position >= loopEnd) {
                    player.seekTo(loop.startMs)
                    _positionMs.value = loop.startMs
                } else {
                    _positionMs.value = position
                }
                // A loop needs a finer clock than the progress bar does.
                delay(if (loopEnd != null) LOOP_INTERVAL_MS else POSITION_INTERVAL_MS)
            }
        }
    }

    private companion object {
        /** Longer than the longest fade at pause and the way to the player and back. */
        const val PAUSE_SETTLES_MS = PlayFade.MAX_MS + 500L

        const val POSITION_INTERVAL_MS = 500L
        const val LOOP_INTERVAL_MS = 50L
        const val MIN_LOOP_MS = 500L
        const val FADE_STEPS = 10
        const val FADE_STEP_MS = 300L
    }
}
