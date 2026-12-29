package com.acegears.drifter.media.playback

import com.acegears.drifter.core.common.NowPlayingSnapshot
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The current "what is playing" snapshot, for anything that must show it without talking to
 * the player: home-screen widgets above all. The playback service publishes it; it is saved
 * so that after the process has been killed the last track can still be shown (as paused).
 */
@Singleton
class NowPlayingStore @Inject constructor(
    private val preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loaded = CompletableDeferred<Unit>()
    private val _snapshot = MutableStateFlow<NowPlayingSnapshot?>(null)
    val snapshot: StateFlow<NowPlayingSnapshot?> = _snapshot.asStateFlow()

    init {
        scope.launch {
            // Whatever was saved is from a process that no longer exists, so it is not playing.
            val saved = NowPlayingSnapshot.decode(preferences.current().nowPlayingSnapshot)?.paused()
            _snapshot.compareAndSet(null, saved)
            loaded.complete(Unit)
            _snapshot.collectLatest { latest ->
                delay(SAVE_DELAY_MS)
                preferences.setNowPlayingSnapshot(latest?.encode().orEmpty())
            }
        }
    }

    /** Suspends until the saved snapshot has been read, so a first draw is never blank. */
    suspend fun awaitLoaded() = loaded.await()

    /** Called by the playback service whenever the state worth showing changes. */
    fun publish(snapshot: NowPlayingSnapshot?) {
        _snapshot.value = snapshot
    }

    private companion object {
        const val SAVE_DELAY_MS = 250L
    }
}
