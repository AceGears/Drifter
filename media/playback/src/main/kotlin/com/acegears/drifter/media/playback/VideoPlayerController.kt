package com.acegears.drifter.media.playback

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.acegears.drifter.core.common.FrameStep
import com.acegears.drifter.core.common.SleepTimer
import com.acegears.drifter.core.common.VideoResume
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.library.VideoRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One audio or subtitle track inside the playing file. */
data class VideoTrackOption(val groupIndex: Int, val trackIndex: Int, val label: String, val selected: Boolean)

data class VideoPlayerState(
    /** The video being shown; null when the player is closed. */
    val video: Video? = null,
    val index: Int = 0,
    val count: Int = 0,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val durationMs: Long = 0,
    /** Picture size after the file's pixel shape is applied; 0 until the first frame is known. */
    val displayWidth: Int = 0,
    val displayHeight: Int = 0,
    val frameRate: Float = 0f,
    val speed: Float = 1f,
    val loop: Boolean = false,
    val audioTracks: List<VideoTrackOption> = emptyList(),
    val subtitleTracks: List<VideoTrackOption> = emptyList(),
    /** The file has sound, but in a format this device cannot decode. */
    val audioUnsupported: Boolean = false,
    /** Why playback stopped, in words for the user; null while there is no error. */
    val error: String? = null,
) {
    val isOpen: Boolean get() = video != null
    val hasNext: Boolean get() = index < count - 1
    val hasPrevious: Boolean get() = index > 0
}

/**
 * Plays videos. It owns its own ExoPlayer, separate from the music service, created when a
 * video is opened and released when the player is closed. Screens never see ExoPlayer: they
 * read [state], [positionMs] and [cues], call the functions here, and hand over the
 * `SurfaceView` to draw on.
 *
 * Every function must be called on the main thread. Starting a video takes audio focus, which
 * pauses music. Source files are only read.
 */
@Singleton
class VideoPlayerController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: VideoRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var surface: SurfaceView? = null
    private var queue: List<Video> = emptyList()
    private var ticker: Job? = null

    /**
     * Whether the position is published twenty times a second instead of five: asked for while
     * a subtitle file is shown, whose lines are looked up by the position and would otherwise
     * appear up to a fifth of a second late.
     */
    @Volatile
    private var fineTiming = false

    fun setFineTiming(on: Boolean) {
        fineTiming = on
    }
    private var speedBeforeHold: Float? = null

    // The last video and position seen, so progress can be saved after the player has moved on.
    private var lastVideoId = -1L
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L
    private var lastSavedAtMs = 0L

    private val _state = MutableStateFlow(VideoPlayerState())
    val state: StateFlow<VideoPlayerState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    /** The text of the file's own subtitle track that is on screen now. Picture subtitles are not text. */
    private val _cues = MutableStateFlow<List<String>>(emptyList())
    val cues: StateFlow<List<String>> = _cues.asStateFlow()

    /** Whether a video reached with next or previous continues where it was left; see [open]. */
    private var resumeWhenStepping = false

    /** The place in the queue a next or previous press is on its way to, or -1. */
    private var stepTarget = -1

    private val _abRepeat = MutableStateFlow<AbRepeat?>(null)
    val abRepeat: StateFlow<AbRepeat?> = _abRepeat.asStateFlow()

    private var sleepJob: Job? = null
    private val _sleepTimer = MutableStateFlow<SleepTimer?>(null)

    /** The sleep timer that will pause the video, or null when none is set. */
    val sleepTimer: StateFlow<SleepTimer?> = _sleepTimer.asStateFlow()

    /**
     * Sets the timer that pauses the video when it is over, in place of any other; null for
     * none. It belongs to the open player: closing the player ends it. A video that has
     * already been paused by hand when it is over is left paused.
     */
    fun setSleepTimer(timer: SleepTimer?) {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimer.value = timer
        if (timer == null || player == null) {
            _sleepTimer.value = null
            return
        }
        sleepJob = scope.launch {
            delay(timer.leftMs(System.currentTimeMillis()))
            player?.pause()
            _sleepTimer.value = null
        }
    }

    /**
     * Starts [videos] at [startIndex]. With [resume], the first video continues from where it
     * was left, and so does one reached with next or previous. A video that follows by
     * itself when the one before it ends starts from its beginning.
     */
    fun open(videos: List<Video>, startIndex: Int, resume: Boolean) {
        if (videos.isEmpty()) return
        val index = startIndex.coerceIn(0, videos.lastIndex)
        noteProgress()
        saveProgress()
        val exo = player ?: createPlayer().also { player = it }
        queue = videos
        resumeWhenStepping = resume
        stepTarget = -1
        speedBeforeHold = null
        _abRepeat.value = null
        _cues.value = emptyList()
        _positionMs.value = 0
        // Nothing is known about the new video's progress until it has actually started.
        lastVideoId = -1
        lastPositionMs = 0
        lastDurationMs = 0
        _state.value = VideoPlayerState(video = videos[index], index = index, count = videos.size, durationMs = videos[index].durationMs)
        scope.launch {
            val saved = if (resume) repository.stateOf(videos[index].id) else null
            val start = saved?.let { VideoResume.startPosition(it.positionMs, it.durationMs) } ?: 0L
            // The player may have been closed, or another video opened, while that was read.
            if (player !== exo || queue !== videos) return@launch
            exo.repeatMode = Player.REPEAT_MODE_OFF
            exo.setPlaybackSpeed(1f)
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
            exo.setMediaItems(videos.map { it.toVideoItem() }, index, start)
            exo.prepare()
            exo.play()
            _positionMs.value = start
        }
    }

    /** Stops, remembers the position and frees the decoder. */
    fun close() {
        noteProgress()
        saveProgress()
        ticker?.cancel()
        ticker = null
        player?.let { exo ->
            exo.removeListener(listener)
            exo.release()
        }
        player = null
        setSleepTimer(null)
        queue = emptyList()
        lastVideoId = -1
        _abRepeat.value = null
        _cues.value = emptyList()
        _positionMs.value = 0
        _state.value = VideoPlayerState()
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
        when (exo.playbackState) {
            Player.STATE_IDLE -> exo.prepare()
            Player.STATE_ENDED -> exo.seekTo(0)
            else -> Unit
        }
        exo.play()
    }

    fun pause() {
        player?.pause()
    }

    fun togglePlayPause() {
        if (player?.isPlaying == true) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val target = positionMs.coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        exo.seekTo(target)
        _positionMs.value = target
    }

    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        seekTo(exo.currentPosition + deltaMs)
    }

    /**
     * Moves the picture by one frame, forward or back. A playing video is paused first: a
     * frame is something to look at. Where the next frame is, is [FrameStep]'s rule; the
     * frame rate is the file's own, or thirty a second when the file does not say.
     */
    fun stepFrame(forward: Boolean) {
        val exo = player ?: return
        exo.pause()
        val now = _state.value
        val at = exo.currentPosition
        val to = if (forward) FrameStep.forward(at, now.durationMs, now.frameRate) else FrameStep.back(at, now.frameRate)
        exo.seekTo(to)
        _positionMs.value = to
    }

    fun next() = step(1)

    fun previous() = step(-1)

    /** Moves to the video before or after, continuing it where it was left if that was asked for. */
    private fun step(by: Int) {
        val exo = player ?: return
        val videos = queue
        // A second press while the first is still being looked up counts from where that one goes.
        val from = if (stepTarget >= 0) stepTarget else exo.currentMediaItemIndex
        val target = from + by
        val video = videos.getOrNull(target) ?: return
        if (!resumeWhenStepping) {
            exo.seekToDefaultPosition(target)
            return
        }
        stepTarget = target
        scope.launch {
            val saved = repository.stateOf(video.id)
            val start = saved?.let { VideoResume.startPosition(it.positionMs, it.durationMs) } ?: 0L
            // The player may have been closed, another list opened, or another press made meanwhile.
            if (player !== exo || queue !== videos || stepTarget != target) return@launch
            stepTarget = -1
            exo.seekTo(target, start)
        }
    }

    /** Speed is changed with the pitch kept; that is ExoPlayer's default behaviour. */
    fun setSpeed(speed: Float) {
        speedBeforeHold = null
        player?.setPlaybackSpeed(speed.coerceIn(MIN_SPEED, MAX_SPEED))
    }

    /** Plays at double speed until [endHoldSpeed]; used while a finger is held on the screen. */
    fun beginHoldSpeed() {
        val exo = player ?: return
        if (speedBeforeHold != null || !exo.isPlaying) return
        speedBeforeHold = exo.playbackParameters.speed
        exo.setPlaybackSpeed(HOLD_SPEED)
    }

    fun endHoldSpeed() {
        val restore = speedBeforeHold ?: return
        speedBeforeHold = null
        player?.setPlaybackSpeed(restore)
    }

    fun setLoop(on: Boolean) {
        player?.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    /** First call marks A, the second marks B and starts looping, the third clears the loop. */
    fun cycleAbRepeat() {
        val exo = player ?: return
        val current = _abRepeat.value
        val now = exo.currentPosition
        _abRepeat.value = when {
            current == null -> AbRepeat(now, null)
            current.endMs == null && now > current.startMs + MIN_AB_LENGTH_MS -> AbRepeat(current.startMs, now)
            else -> null
        }
        restartTicker()
    }

    fun selectAudioTrack(option: VideoTrackOption) = selectTrack(C.TRACK_TYPE_AUDIO, option)

    /** Shows one of the file's own subtitle tracks, or none when [option] is null. */
    fun selectSubtitleTrack(option: VideoTrackOption?) {
        if (option != null) {
            selectTrack(C.TRACK_TYPE_TEXT, option)
            return
        }
        val exo = player ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        _cues.value = emptyList()
    }

    /** Tries again after an error, from the same position. */
    fun retry() {
        val exo = player ?: return
        exo.prepare()
        exo.play()
    }

    private fun selectTrack(type: Int, option: VideoTrackOption) {
        val exo = player ?: return
        val group = exo.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        if (group.type != type || option.trackIndex !in 0 until group.length) return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    private fun createPlayer(): ExoPlayer {
        // Decoder fallback: if the preferred (usually hardware) decoder fails to start, the
        // next one the device offers is tried before giving up.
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

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Called before onEvents: what is remembered here still describes the video left
            // behind. A new list being loaded leaves nothing behind (open() saved already).
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) saveProgress()
            lastVideoId = mediaItem?.mediaId?.toLongOrNull() ?: -1
            lastPositionMs = 0
            lastDurationMs = 0
            _abRepeat.value = null
            _cues.value = emptyList()
            _positionMs.value = 0
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            restartTicker()
            if (!isPlaying) {
                noteProgress()
                saveProgress()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                lastPositionMs = lastDurationMs
                saveProgress()
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            _cues.value = cueGroup.cues.mapNotNull { cue -> cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
        }
    }

    private fun publish(exo: Player) {
        val index = exo.currentMediaItemIndex
        val video = queue.getOrNull(index)
        val size = exo.videoSize
        val pixelShape = if (size.pixelWidthHeightRatio > 0f) size.pixelWidthHeightRatio else 1f
        val known = exo.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val tracks = exo.currentTracks
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val videoFormat = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
            ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }
        _state.update { old ->
            old.copy(
                video = video ?: old.video,
                index = index,
                count = queue.size,
                isPlaying = exo.isPlaying,
                buffering = exo.playbackState == Player.STATE_BUFFERING,
                ended = exo.playbackState == Player.STATE_ENDED,
                durationMs = known ?: video?.durationMs ?: 0,
                displayWidth = (size.width * pixelShape).roundToInt(),
                displayHeight = size.height,
                frameRate = videoFormat?.frameRate?.takeIf { it > 0f } ?: 0f,
                speed = exo.playbackParameters.speed,
                loop = exo.repeatMode == Player.REPEAT_MODE_ONE,
                audioTracks = options(tracks, C.TRACK_TYPE_AUDIO),
                subtitleTracks = options(tracks, C.TRACK_TYPE_TEXT),
                audioUnsupported = audioGroups.isNotEmpty() && audioGroups.none { it.isSupported },
                error = exo.playerError?.let(::describe),
            )
        }
        noteProgress()
    }

    private fun options(tracks: Tracks, type: Int): List<VideoTrackOption> {
        val result = ArrayList<VideoTrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != type) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val label = label(group.getTrackFormat(trackIndex), type, result.size + 1)
                result += VideoTrackOption(groupIndex, trackIndex, label, group.isTrackSelected(trackIndex))
            }
        }
        return result
    }

    private fun label(format: Format, type: Int, number: Int): String {
        val language = format.language
            ?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            ?.let { Locale.forLanguageTag(it).displayLanguage }
            ?.takeIf { it.isNotBlank() }
        val name = format.label?.takeIf { it.isNotBlank() }
        val channels = if (type != C.TRACK_TYPE_AUDIO) {
            null
        } else {
            when (format.channelCount) {
                1 -> "Mono"
                2 -> "Stereo"
                6 -> "5.1"
                8 -> "7.1"
                else -> null
            }
        }
        val parts = listOfNotNull(name, language.takeIf { it != name }, channels)
        return if (parts.isEmpty()) "Track $number" else parts.joinToString(" · ")
    }

    private fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        -> "This device has no decoder that can play this video's format."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        -> "This file type is not supported, or the file is damaged."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        -> "The file could not be read. It may have been moved or deleted."
        else -> "This video could not be played (${error.errorCodeName})."
    }

    private fun noteProgress() {
        val exo = player ?: return
        // Before the list is loaded the player's position belongs to nothing.
        if (exo.mediaItemCount == 0) return
        val video = queue.getOrNull(exo.currentMediaItemIndex) ?: return
        lastVideoId = video.id
        lastPositionMs = exo.currentPosition
        lastDurationMs = _state.value.durationMs
    }

    private fun saveProgress() {
        val id = lastVideoId
        val position = lastPositionMs
        val duration = lastDurationMs
        if (id < 0 || duration <= 0) return
        lastSavedAtMs = System.currentTimeMillis()
        scope.launch { repository.saveProgress(id, position, duration) }
    }

    /** While playing: publishes the position, runs the A–B loop and saves progress now and then. */
    private fun restartTicker() {
        ticker?.cancel()
        val exo = player ?: return
        if (!exo.isPlaying) return
        ticker = scope.launch {
            while (true) {
                val position = exo.currentPosition
                val loop = _abRepeat.value
                val end = loop?.endMs
                if (loop != null && end != null && position >= end) {
                    exo.seekTo(loop.startMs)
                    _positionMs.value = loop.startMs
                } else {
                    _positionMs.value = position
                }
                noteProgress()
                if (System.currentTimeMillis() - lastSavedAtMs >= SAVE_EVERY_MS) saveProgress()
                delay(if (end != null || fineTiming) AB_TICK_MS else TICK_MS)
            }
        }
    }

    private fun Video.toVideoItem(): MediaItem = MediaItem.Builder().setUri(uri).setMediaId(id.toString()).build()

    companion object {
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 4f
        private const val HOLD_SPEED = 2f
        private const val TICK_MS = 200L
        private const val AB_TICK_MS = 50L
        private const val SAVE_EVERY_MS = 5_000L
        private const val MIN_AB_LENGTH_MS = 500L
    }
}
