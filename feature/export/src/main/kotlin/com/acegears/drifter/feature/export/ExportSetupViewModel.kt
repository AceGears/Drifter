package com.acegears.drifter.feature.export

import android.content.Context
import android.content.Intent
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.EditHistory
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.export.ExportRepository
import com.acegears.drifter.media.export.ProjectStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExportSetupUi(
    /** The project being set up; null while one is loading or when it cannot be opened. */
    val project: Project? = null,
    val fileName: String = "",
    /** A source file of the project can no longer be read. */
    val sourceMissing: Boolean = false,
    /** The newest save was damaged and the previous one was opened. */
    val recovered: Boolean = false,
    /** Why the project cannot be opened; null when it can. */
    val problem: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** A project is being read or prepared. */
    val loading: Boolean = false,
    val h265Available: Boolean = false,
    val hasDefaultLocation: Boolean = true,
    val defaultFolder: String = "",
)

/**
 * Sets up one export: how to write a project, and for a project of a single clip also which
 * part of the video to use. A project of several clips comes from the Video Editor, where its
 * clips are arranged. Every change is saved automatically and can be undone; source videos
 * are only ever read.
 */
@HiltViewModel
class ExportSetupViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: ProjectStore,
    private val exports: ExportRepository,
) : ViewModel() {

    private var history: EditHistory<Project>? = null

    @Volatile private var h265 = false

    private val _ui = MutableStateFlow(blank())
    val ui: StateFlow<ExportSetupUi> = _ui.asStateFlow()

    init {
        // Listing the device's encoders can take a moment; keep it off the main thread.
        viewModelScope.launch(Dispatchers.Default) {
            h265 = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
                codec.isEncoder && codec.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) }
            }
            _ui.update { it.copy(h265Available = h265) }
        }
    }

    /**
     * Starts a new project for one video from the library. It is saved as a project once
     * something is changed or it is exported, not merely for having been looked at.
     */
    fun startFor(video: Video) {
        _ui.value = blank().copy(loading = true)
        history = null
        viewModelScope.launch {
            var durationMs = video.durationMs
            var width = video.width
            var height = video.height
            // The media library does not always know a file's length or picture size; the file does.
            if (durationMs <= 0 || width <= 0 || height <= 0) {
                val found = withContext(Dispatchers.IO) { describe(Uri.parse(video.uri)) }
                if (found != null) {
                    durationMs = found.durationMs
                    width = found.width
                    height = found.height
                }
            }
            if (durationMs <= 0) {
                _ui.value = blank().copy(problem = "Drifter cannot read this video's length, so it cannot be exported.")
                return@launch
            }
            val now = System.currentTimeMillis()
            val clip = Clip(
                id = store.newId(),
                sourceUri = video.uri,
                sourceName = video.fileName,
                sourceDurationMs = durationMs,
                startMs = 0,
                endMs = durationMs,
                width = width,
                height = height,
            )
            val project = Project(
                id = store.newId(),
                name = video.title.take(80).ifBlank { "Untitled" },
                kind = ProjectKind.VIDEO,
                createdAtMs = now,
                updatedAtMs = now,
                clips = listOf(ProjectEditor.sanitize(clip)),
            )
            show(project, recovered = false)
        }
    }

    /** Reopens a saved project. */
    fun openProject(id: String) {
        _ui.value = blank().copy(loading = true)
        history = null
        viewModelScope.launch {
            val entry = store.load(id)
            val project = entry.project
            if (project == null) {
                _ui.value = blank().copy(problem = entry.problem ?: "This project cannot be opened.")
            } else {
                show(project, entry.recovered)
            }
        }
    }

    /** Applies one edit, records it for undo and saves it. An edit that changes nothing is ignored. */
    fun edit(change: (Project) -> Project) {
        val before = history?.current ?: return
        val changed = change(before)
        if (changed == before) return
        val after = changed.copy(updatedAtMs = System.currentTimeMillis())
        history?.push(after)
        publish(after)
        store.autosave(after)
    }

    /**
     * Renames the project. The name is not part of undo: typing it would otherwise fill the
     * history with one step per letter.
     */
    fun rename(name: String) {
        val changes = history ?: return
        val renamed = ProjectEditor.rename(changes.current, name)
        if (renamed == changes.current) return
        val after = renamed.copy(updatedAtMs = System.currentTimeMillis())
        changes.replaceCurrent(after)
        publish(after)
        store.autosave(after)
    }

    fun undo() = step { it.undo() }

    fun redo() = step { it.redo() }

    fun setFileName(name: String) {
        _ui.update { it.copy(fileName = name.take(100)) }
    }

    /** Points the project's clip at a file the user picked, after its source went missing. */
    fun relink(uri: Uri) {
        val clip = history?.current?.clips?.singleOrNull() ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { describe(uri) }
            if (found == null) {
                _ui.update { it.copy(sourceMissing = true) }
                return@launch
            }
            try {
                // Keeps read access to this one file after a restart. Nothing is copied.
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Access lasts for this session only; the project will ask again next time.
            }
            edit { project ->
                val relinked = clip.copy(
                    sourceUri = uri.toString(),
                    sourceName = found.name,
                    sourceDurationMs = found.durationMs,
                    width = found.width,
                    height = found.height,
                )
                project.copy(clips = listOf(ProjectEditor.sanitize(relinked)))
            }
            _ui.update { it.copy(sourceMissing = false) }
        }
    }

    /**
     * Queues the export and calls [onStarted] once it is queued. It runs in this view model's
     * scope, not the screen's: an export that was asked for is queued also when the screen
     * is left at that moment (the save before it can take most of a second).
     */
    fun export(destination: Uri?, onStarted: () -> Unit) {
        viewModelScope.launch { if (queue(destination)) onStarted() }
    }

    /** Queues the export. False when there is nothing that can be exported. */
    private suspend fun queue(destination: Uri?): Boolean {
        val project = history?.current ?: return false
        if (!project.isExportable || _ui.value.sourceMissing) return false
        store.flush()
        // An exported setup is always kept as a project, changed or not.
        store.save(project)
        exports.enqueue(project, FileNames.sanitize(_ui.value.fileName), destination)
        return true
    }

    /** Writes any save that is still waiting. Call when the screen is left. */
    fun flush() {
        viewModelScope.launch { store.flush() }
    }

    private fun step(move: (EditHistory<Project>) -> Project?) {
        val changes = history ?: return
        val name = changes.current.name
        // Undo and redo move the edits, not the name.
        val project = (move(changes) ?: return).copy(name = name, updatedAtMs = System.currentTimeMillis())
        changes.replaceCurrent(project)
        publish(project)
        store.autosave(project)
    }

    private fun show(project: Project, recovered: Boolean) {
        history = EditHistory(project)
        _ui.value = blank().copy(
            project = project,
            // One clip is named after its video; several are named after the project.
            fileName = if (project.clips.size == 1) FileNames.suggest(project.clips.first().sourceName) else FileNames.sanitize(project.name),
            recovered = recovered,
        )
        val sources = project.clips.map { it.sourceUri }.distinct()
        if (sources.isEmpty()) return
        viewModelScope.launch {
            val readable = withContext(Dispatchers.IO) { sources.all { canRead(Uri.parse(it)) } }
            // Only if the same project is still on screen.
            _ui.update { if (it.project?.id == project.id) it.copy(sourceMissing = !readable) else it }
        }
    }

    private fun publish(project: Project) {
        _ui.update { it.copy(project = project, canUndo = history?.canUndo == true, canRedo = history?.canRedo == true) }
    }

    private fun blank() = ExportSetupUi(
        h265Available = h265,
        hasDefaultLocation = exports.hasDefaultLocation,
        defaultFolder = exports.defaultFolder(isVideo = true),
    )

    private fun canRead(uri: Uri): Boolean = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    private class SourceInfo(val name: String, val durationMs: Long, val width: Int, val height: Int)

    /** Reads a picked file's name, length and picture size; null when it is not a playable video. */
    private fun describe(uri: Uri): SourceInfo? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (duration <= 0) return null
            val rotated = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in listOf(90, 270)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            } ?: uri.lastPathSegment.orEmpty()
            SourceInfo(name, duration, if (rotated) height else width, if (rotated) width else height)
        } catch (_: RuntimeException) {
            // MediaMetadataRetriever reports unreadable and unsupported files this way.
            null
        } finally {
            try {
                retriever.release()
            } catch (_: IOException) {
                // Nothing to do: the retriever is being thrown away.
            }
        }
    }
}
