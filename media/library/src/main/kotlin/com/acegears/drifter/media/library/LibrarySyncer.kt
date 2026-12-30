package com.acegears.drifter.media.library

import androidx.room.withTransaction
import com.acegears.drifter.core.common.FolderFilter
import com.acegears.drifter.core.common.LibraryDiffer
import com.acegears.drifter.core.common.TrackEdits
import com.acegears.drifter.core.common.TrackStamp
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.toEntity
import com.acegears.drifter.core.database.toModel
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface ScanState {
    data object Idle : ScanState
    data object Scanning : ScanState
    data class Done(val total: Int, val changed: Int, val removed: Int, val finishedAtMs: Long) : ScanState

    /** Storage permission is missing or the system library could not be read. */
    data object NoAccess : ScanState
    data class Failed(val reason: String) : ScanState
}

/**
 * Brings the Room mirror in line with MediaStore, writing only rows that changed. User state
 * (favourites, play counts, hidden flags, playlists) lives in other tables and is untouched.
 */
@Singleton
class LibrarySyncer @Inject constructor(
    private val source: MediaStoreAudioSource,
    private val database: DrifterDatabase,
    private val preferences: UserPreferencesRepository,
) {
    suspend fun sync(): ScanState = withContext(Dispatchers.IO) {
        val scanned = source.load() ?: return@withContext ScanState.NoAccess
        try {
            val prefs = preferences.current()
            val minDurationMs = prefs.minTrackDurationSec * 1_000L
            val wanted = scanned.filter { track ->
                track.durationMs >= minDurationMs && !FolderFilter.isExcluded(track.folderPath, prefs.excludedFolders)
            }
            val dao = database.trackDao()
            val existing = dao.stamps().map { TrackStamp(it.id, it.dateModifiedSec, it.sizeBytes) }
            val diff = LibraryDiffer.diff(existing, wanted)
            // What the user edited is laid over what the file says each time a row is written, so a
            // changed or re-added file keeps its edited details.
            val edits = if (diff.toUpsert.isEmpty()) emptyMap() else database.trackEditDao().all().associate { it.trackId to it.toModel() }
            val albumTitles = if (diff.toUpsert.isEmpty()) emptyMap() else database.trackEditDao().albums().associate { it.albumId to it.title }
            if (diff.toUpsert.isNotEmpty() || diff.toDeleteIds.isNotEmpty()) {
                database.withTransaction {
                    diff.toDeleteIds.chunked(CHUNK).forEach { dao.deleteByIds(it) }
                    diff.toUpsert.chunked(CHUNK).forEach { chunk -> dao.upsert(chunk.map { TrackEdits.apply(it, edits[it.id], albumTitles[it.albumId]).toEntity() }) }
                }
            }
            ScanState.Done(
                total = wanted.size,
                changed = diff.toUpsert.size,
                removed = diff.toDeleteIds.size,
                finishedAtMs = System.currentTimeMillis(),
            )
        } catch (error: android.database.SQLException) {
            ScanState.Failed(error.message ?: "Database error")
        }
    }

    private companion object {
        /** Below SQLite's 999-variable limit on Android 8–10. */
        const val CHUNK = 500
    }
}
