package com.acegears.drifter.media.playback

import com.acegears.drifter.core.common.QueueSnapshot
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.media.library.MusicRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

data class RestoredQueue(val tracks: List<Track>, val index: Int, val positionMs: Long)

/**
 * Persists the play queue so it survives the process being killed. Writes are conflated: only
 * the newest snapshot is ever written, and the writer outlives the service that asked.
 */
@Singleton
class QueueStore @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val repository: MusicRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = MutableStateFlow<String?>(null)

    init {
        scope.launch {
            pending.filterNotNull().collectLatest { preferences.setQueueSnapshot(it) }
        }
    }

    /** Saves [snapshot]; null means the queue is now empty. */
    fun save(snapshot: QueueSnapshot?) {
        pending.value = snapshot?.encode().orEmpty()
    }

    /** The saved queue with tracks that no longer exist removed, or null if nothing usable is left. */
    suspend fun restore(): RestoredQueue? {
        val saved = QueueSnapshot.decode(preferences.current().queueSnapshot) ?: return null
        val kept = saved.retaining(repository.existingIds()) ?: return null
        val tracks = repository.tracksByIds(kept.ids)
        if (tracks.isEmpty()) return null
        // A track can vanish between the two reads above; fall back to the start if so.
        return if (tracks.size == kept.ids.size) {
            RestoredQueue(tracks, kept.index, kept.positionMs)
        } else {
            RestoredQueue(tracks, 0, 0)
        }
    }
}
