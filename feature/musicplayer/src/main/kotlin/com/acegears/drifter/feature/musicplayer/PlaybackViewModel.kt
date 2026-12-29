package com.acegears.drifter.feature.musicplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.playback.AbRepeat
import com.acegears.drifter.media.playback.PlaybackUiState
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the mini player and Now Playing screen show, and the controls they offer. */
@HiltViewModel
class PlaybackViewModel @Inject constructor(
    private val player: PlayerConnection,
    private val repository: MusicRepository,
) : ViewModel() {

    val state: StateFlow<PlaybackUiState> = player.state
    val positionMs: StateFlow<Long> = player.positionMs
    val errors: SharedFlow<String> = player.errors
    val sleepTimerEndsAtMs: StateFlow<Long?> = player.sleepTimerEndsAtMs
    val abRepeat: StateFlow<AbRepeat?> = player.abRepeat

    val isCurrentFavorite: StateFlow<Boolean> =
        combine(player.state, repository.favoriteIds()) { playback, favorites -> playback.trackId in favorites }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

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

    fun toggleFavorite() {
        val trackId = state.value.trackId
        if (trackId < 0) return
        val makeFavorite = !isCurrentFavorite.value
        viewModelScope.launch { repository.setFavorite(trackId, makeFavorite) }
    }
}
