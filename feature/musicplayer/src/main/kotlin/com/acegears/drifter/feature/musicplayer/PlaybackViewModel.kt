package com.acegears.drifter.feature.musicplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.Bookmark
import com.acegears.drifter.media.library.BookmarkRepository
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.playback.AbRepeat
import com.acegears.drifter.media.playback.PlaybackUiState
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the mini player and Now Playing screen show, and the controls they offer. */
@HiltViewModel
class PlaybackViewModel @Inject constructor(
    private val player: PlayerConnection,
    private val repository: MusicRepository,
    private val bookmarkRepository: BookmarkRepository,
) : ViewModel() {

    val state: StateFlow<PlaybackUiState> = player.state
    val positionMs: StateFlow<Long> = player.positionMs
    val errors: SharedFlow<String> = player.errors
    val sleepTimerEndsAtMs: StateFlow<Long?> = player.sleepTimerEndsAtMs
    val abRepeat: StateFlow<AbRepeat?> = player.abRepeat

    val isCurrentFavorite: StateFlow<Boolean> =
        combine(player.state, repository.favoriteIds()) { playback, favorites -> playback.trackId in favorites }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The bookmarks of the track that plays, in the track's order. */
    val bookmarks: StateFlow<List<Bookmark>> = player.state
        .map { it.trackId }
        .distinctUntilChanged()
        .flatMapLatest { trackId -> if (trackId < 0) flowOf(emptyList()) else bookmarkRepository.observe(trackId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _bookmarkRefusal = MutableStateFlow<String?>(null)

    /** Why the last bookmark asked for was not kept, in words; null when it was, or nothing was asked. */
    val bookmarkRefusal: StateFlow<String?> = _bookmarkRefusal.asStateFlow()

    init {
        // Connect early so the saved queue appears in the mini player without a tap.
        player.connect()
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun setShuffle(enabled: Boolean) = player.setShuffle(enabled)
    fun cycleRepeat() = player.cycleRepeat()
    fun setSpeed(speed: Float) = player.setSpeed(speed)
    fun setPitch(pitch: Float) = player.setPitch(pitch)
    fun startSleepTimer(minutes: Int) = player.startSleepTimer(minutes)
    fun cancelSleepTimer() = player.cancelSleepTimer()
    fun cycleAbRepeat() = player.cycleAbRepeat()
    fun selectQueueItem(queueIndex: Int) = player.selectQueueItem(queueIndex)
    fun skipTo(queueIndex: Int) = player.skipTo(queueIndex)
    fun moveQueueItem(from: Int, to: Int) = player.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = player.removeQueueItem(index)
    fun clearQueue() = player.clearQueue()

    /** Keeps the place the player is at in the track that plays, under [label] if one is given. */
    fun addBookmark(label: String) {
        val playing = state.value
        if (playing.trackId < 0) return
        val at = positionMs.value
        viewModelScope.launch { _bookmarkRefusal.value = bookmarkRepository.add(playing.trackId, at, playing.durationMs, label) }
    }

    fun renameBookmark(id: Long, label: String) {
        viewModelScope.launch { bookmarkRepository.rename(id, label) }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { bookmarkRepository.remove(id) }
    }

    /** Moves the player to a bookmark of the track that plays; one of another track is left alone. */
    fun goToBookmark(bookmark: Bookmark) {
        if (bookmark.trackId == state.value.trackId) player.seekTo(bookmark.positionMs)
    }

    fun forgetBookmarkRefusal() {
        _bookmarkRefusal.value = null
    }

    fun toggleFavorite() {
        val trackId = state.value.trackId
        if (trackId < 0) return
        val makeFavorite = !isCurrentFavorite.value
        viewModelScope.launch { repository.setFavorite(trackId, makeFavorite) }
    }
}
