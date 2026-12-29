package com.acegears.drifter.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.media.export.ExportJob
import com.acegears.drifter.media.export.ExportProgress
import com.acegears.drifter.media.export.ExportRepository
import com.acegears.drifter.media.export.ProjectEntry
import com.acegears.drifter.media.export.ProjectStore
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How much space Drifter's own editing files take. Exported files are not counted: they are the user's. */
data class ExportStorage(val projectBytes: Long = 0, val workingBytes: Long = 0)

/** The exports list, the saved projects and the storage they use. */
@HiltViewModel
class ExportsViewModel @Inject constructor(
    private val exports: ExportRepository,
    private val store: ProjectStore,
    private val music: MusicRepository,
    private val player: PlayerConnection,
) : ViewModel() {

    val jobs: StateFlow<List<ExportJob>> = exports.jobs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val progress: StateFlow<ExportProgress?> = exports.progress
    val projects: StateFlow<List<ProjectEntry>> = store.projects

    private val _storage = MutableStateFlow(ExportStorage())
    val storage: StateFlow<ExportStorage> = _storage.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Reads the projects and the storage figures from disk. Call when the screen opens. */
    fun refresh() = launch {
        store.refresh()
        measure()
    }

    fun cancel(id: Long) = launch { exports.cancel(id) }

    fun exportAgain(id: Long) = launch {
        if (!exports.exportAgain(id)) {
            _messages.tryEmit("This export cannot be run again from here. Open its project, or start a new export.")
        }
    }

    fun removeFromHistory(id: Long) = launch { exports.removeFromHistory(id) }

    fun renameProject(id: String, name: String) = launch {
        if (!store.rename(id, name)) _messages.tryEmit("The project could not be renamed.")
    }

    fun duplicateProject(id: String) = launch {
        if (store.duplicate(id) == null) _messages.tryEmit("The project could not be copied.")
        measure()
    }

    fun deleteProject(id: String) = launch {
        store.delete(id)
        measure()
    }

    fun clearWorkingFiles() = launch {
        val freed = exports.clearTemporaryFiles()
        measure()
        _messages.tryEmit(if (freed > 0) "Working files removed." else "There were no working files to remove.")
    }

    /**
     * Plays an exported sound file in the music player. It has to be in the music library
     * for that, which it is when it was saved to Drifter's folder in Music.
     */
    fun playAudio(job: ExportJob) = launch {
        val id = job.mediaStoreId
        if (id >= 0 && music.hasPermission()) music.rescan()
        val track = if (id >= 0) music.tracksByIds(listOf(id)).firstOrNull() else null
        if (track != null) {
            player.playTracks(listOf(track))
        } else {
            _messages.tryEmit("The file was saved, but it is not in the music library, so it cannot be played from here.")
        }
    }

    private suspend fun measure() {
        _storage.value = ExportStorage(projectBytes = store.storageBytes(), workingBytes = exports.temporaryBytes())
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
