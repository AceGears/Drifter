package com.acegears.drifter.feature.videoplayer

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.AspectMode
import com.acegears.drifter.core.common.SubtitleFormat
import com.acegears.drifter.core.common.SleepTimer
import com.acegears.drifter.core.common.SubtitleParser
import com.acegears.drifter.core.common.SubtitleText
import com.acegears.drifter.core.common.SubtitleTrack
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.library.StillResult
import com.acegears.drifter.media.library.VideoRepository
import com.acegears.drifter.media.library.VideoStills
import com.acegears.drifter.media.playback.AbRepeat
import com.acegears.drifter.media.playback.VideoPlayerController
import com.acegears.drifter.media.playback.VideoPlayerState
import com.acegears.drifter.media.playback.VideoTrackOption
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A subtitle file the user picked. The bytes are kept so it can be re-read in another encoding. */
class ExternalSubtitles(
    val uri: String,
    val name: String,
    val format: SubtitleFormat,
    val track: SubtitleTrack,
    /** The encoding the user chose, or null while it is being guessed. */
    val charsetName: String?,
    internal val bytes: ByteArray,
)

/** Everything the video player screen shows and does. The player itself outlives this view model. */
@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val controller: VideoPlayerController,
    private val repository: VideoRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val pictureInPicture: PictureInPictureState,
    private val stills: VideoStills,
) : ViewModel() {

    val state: StateFlow<VideoPlayerState> = controller.state
    val positionMs: StateFlow<Long> = controller.positionMs
    val embeddedCues: StateFlow<List<String>> = controller.cues
    val abRepeat: StateFlow<AbRepeat?> = controller.abRepeat
    val inPictureInPicture: StateFlow<Boolean> = pictureInPicture.active

    /** Tells the activity where the video is on screen, for entering picture-in-picture. */
    fun notePictureSource(rect: Rect?) {
        pictureInPicture.sourceRect = rect
    }

    /** Null until the saved settings have been read. */
    val preferences: StateFlow<UserPreferences?> = run {
        val nullable: Flow<UserPreferences?> = preferencesRepository.preferences
        nullable.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }

    val isFavorite: StateFlow<Boolean> =
        combine(controller.state.map { it.video?.id }.distinctUntilChanged(), repository.states) { id, states ->
            id != null && states[id]?.favorite == true
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _external = MutableStateFlow<ExternalSubtitles?>(null)
    val externalSubtitles: StateFlow<ExternalSubtitles?> = _external.asStateFlow()

    /** Positive shows the picked file's subtitles later, negative earlier. Remembered for each video. */
    private val _subtitleDelayMs = MutableStateFlow(0L)
    val subtitleDelayMs: StateFlow<Long> = _subtitleDelayMs.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    override fun onCleared() {
        controller.setFineTiming(false)
    }

    init {
        // A subtitle file's lines are timed by the position: it is published more often while one is shown.
        viewModelScope.launch { _external.collect { controller.setFineTiming(it != null) } }
        // Subtitles belong to one video: forget them when the video changes, then bring back
        // the file the user chose for the new one, if any.
        viewModelScope.launch {
            controller.state.map { it.video?.id }.distinctUntilChanged().collect { videoId ->
                _external.value = null
                _subtitleDelayMs.value = 0
                if (videoId == null) return@collect
                val remembered = repository.stateOf(videoId)
                val saved = remembered?.subtitleUri.orEmpty()
                if (saved.isNotEmpty()) {
                    // The timing was set for that file with this video: it comes back with it.
                    _subtitleDelayMs.value = (remembered?.subtitleDelayMs ?: 0).coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
                    loadSubtitles(Uri.parse(saved), videoId, chosenNow = false)
                }
            }
        }
    }

    /** Plays [videos] starting at [index]; [fromStart] ignores the saved position. */
    fun open(videos: List<Video>, index: Int, fromStart: Boolean = false) {
        controller.open(videos, index, resume = !fromStart && (preferences.value?.videoResume ?: true))
    }

    fun close() = controller.close()
    fun attach(view: android.view.SurfaceView) = controller.attach(view)
    fun detach(view: android.view.SurfaceView) = controller.detach(view)
    fun play() = controller.play()
    fun pause() = controller.pause()
    fun togglePlayPause() = controller.togglePlayPause()
    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)
    fun seekBy(deltaMs: Long) = controller.seekBy(deltaMs)
    fun next() = controller.next()
    fun previous() = controller.previous()
    fun setSpeed(speed: Float) = controller.setSpeed(speed)

    private val _stillNote = MutableStateFlow<String?>(null)

    /** What became of the last picture saved from the video, in words for the player itself; null when there is nothing to say. */
    val stillNote: StateFlow<String?> = _stillNote.asStateFlow()

    /**
     * Saves the picture at the place the video is at as a new file. A playing video is paused
     * first, so that the picture saved is the one that stays on screen.
     */
    fun saveStill() {
        val video = controller.state.value.video ?: return
        controller.pause()
        val at = controller.positionMs.value
        _stillNote.value = "Saving the picture…"
        viewModelScope.launch {
            _stillNote.value = when (val result = stills.save(video, at)) {
                is StillResult.Saved -> "Picture saved to ${result.where} as ${result.name} (${result.width} × ${result.height})."
                is StillResult.Failed -> result.message
            }
        }
    }

    fun clearStillNote() {
        _stillNote.value = null
    }

    /** One picture forward or back; pauses a playing video. */
    fun stepFrame(forward: Boolean) = controller.stepFrame(forward)

    /** The timer that will pause the video, or null. */
    val sleepTimer: StateFlow<SleepTimer?> = controller.sleepTimer

    /** Pauses the video [minutes] from now; null for no timer. */
    fun setSleepTimer(minutes: Int?) =
        controller.setSleepTimer(minutes?.let { SleepTimer.startingAt(System.currentTimeMillis(), it) })
    fun beginHoldSpeed() = controller.beginHoldSpeed()
    fun endHoldSpeed() = controller.endHoldSpeed()
    fun setLoop(on: Boolean) = controller.setLoop(on)
    fun cycleAbRepeat() = controller.cycleAbRepeat()
    fun retry() = controller.retry()
    fun selectAudioTrack(option: VideoTrackOption) = controller.selectAudioTrack(option)

    fun selectEmbeddedSubtitles(option: VideoTrackOption?) {
        // One set of subtitles at a time: choosing a track in the file puts the picked file away.
        if (option != null) _external.value = null
        controller.selectSubtitleTrack(option)
    }

    fun setAspect(mode: AspectMode) {
        viewModelScope.launch { preferencesRepository.setVideoAspect(mode.key) }
    }

    fun toggleFavorite() {
        val id = state.value.video?.id ?: return
        val favorite = !isFavorite.value
        viewModelScope.launch { repository.setFavorite(id, favorite) }
    }

    /** Shows no subtitles. A file chosen for this video is kept for next time; "Forget this file" drops it. */
    fun turnSubtitlesOff() {
        _external.value = null
        controller.selectSubtitleTrack(null)
    }

    /** Reads a subtitle file the user just picked and remembers it for this video. */
    fun chooseSubtitles(uri: Uri) {
        val videoId = state.value.video?.id ?: return
        // Another file: the timing found for the one before says nothing about it.
        setSubtitleDelay(0)
        viewModelScope.launch { loadSubtitles(uri, videoId, chosenNow = true) }
    }

    /** Re-reads the picked file in another text encoding; null goes back to guessing. */
    fun setSubtitleCharset(charsetName: String?) {
        val current = _external.value ?: return
        val parsed = parse(current.name, current.bytes, charsetName) ?: return
        _external.value = ExternalSubtitles(current.uri, current.name, parsed.first, parsed.second, charsetName, current.bytes)
    }

    fun removeSubtitles() {
        val videoId = state.value.video?.id ?: return
        _external.value = null
        _subtitleDelayMs.value = 0
        viewModelScope.launch {
            repository.setSubtitle(videoId, "")
            repository.setSubtitleDelay(videoId, 0)
        }
    }

    fun nudgeSubtitleDelay(deltaMs: Long) = setSubtitleDelay(_subtitleDelayMs.value + deltaMs)

    fun resetSubtitleDelay() = setSubtitleDelay(0)

    private fun setSubtitleDelay(delayMs: Long) {
        val delay = delayMs.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        _subtitleDelayMs.value = delay
        // Kept with the video, so the file's timing need not be found again next time.
        val videoId = state.value.video?.id ?: return
        viewModelScope.launch { repository.setSubtitleDelay(videoId, delay) }
    }

    private suspend fun loadSubtitles(uri: Uri, videoId: Long, chosenNow: Boolean) {
        val file = withContext(Dispatchers.IO) { read(uri) }
        // The video may have changed while the file was being read.
        if (state.value.video?.id != videoId) return
        if (file == null) {
            if (chosenNow) {
                _messages.tryEmit("That file could not be read, or is too large to be subtitles.")
            } else {
                // The file chosen earlier is gone; stop looking for it.
                _messages.tryEmit("The subtitle file chosen for this video is no longer available.")
                repository.setSubtitle(videoId, "")
            }
            return
        }
        val parsed = parse(file.first, file.second, charsetName = null)
        if (parsed == null) {
            _messages.tryEmit("No subtitles found in that file. Drifter reads SRT, VTT, ASS, SSA and MicroDVD SUB.")
            if (!chosenNow) repository.setSubtitle(videoId, "")
            return
        }
        _external.value = ExternalSubtitles(uri.toString(), file.first, parsed.first, parsed.second, null, file.second)
        controller.selectSubtitleTrack(null)
        if (chosenNow) {
            try {
                // Keeps read access to this one file after a restart; nothing is copied.
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                repository.setSubtitle(videoId, uri.toString())
            } catch (_: SecurityException) {
                _messages.tryEmit("Subtitles loaded for now. This file's location does not allow remembering it.")
            }
        }
    }

    private fun parse(name: String, bytes: ByteArray, charsetName: String?): Pair<SubtitleFormat, SubtitleTrack>? {
        val text = SubtitleText.decode(bytes, charsetName)
        val format = SubtitleParser.detect(name, text) ?: return null
        val frameRate = state.value.frameRate.takeIf { it > 0f }?.toDouble() ?: DEFAULT_FRAME_RATE
        val cues = SubtitleParser.parse(text, format, frameRate)
        return if (cues.isEmpty()) null else format to SubtitleTrack(cues)
    }

    /** The file's name and bytes, or null when it cannot be read or is larger than a text file should be. */
    private fun read(uri: Uri): Pair<String, ByteArray>? {
        try {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: uri.lastPathSegment.orEmpty()
            val out = ByteArrayOutputStream()
            val complete = resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(16 * 1024)
                var withinLimit = true
                while (withinLimit) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    withinLimit = out.size() <= MAX_SUBTITLE_BYTES
                }
                withinLimit
            } ?: false
            return if (complete) name to out.toByteArray() else null
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
    }

    private companion object {
        const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
        const val MAX_DELAY_MS = 60_000L
        const val DEFAULT_FRAME_RATE = 23.976
    }
}
