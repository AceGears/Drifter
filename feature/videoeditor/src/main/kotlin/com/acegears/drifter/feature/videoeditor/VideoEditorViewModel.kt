package com.acegears.drifter.feature.videoeditor

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.CanvasShape
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipText
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.EditHistory
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.Timeline
import com.acegears.drifter.core.common.TimelineFrames
import com.acegears.drifter.core.common.TransitionKind
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.export.ProjectStore
import com.acegears.drifter.media.export.PreviewState
import com.acegears.drifter.media.export.ProjectPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoEditorUi(
    /** The project being edited; null while one is loading or when none is open. */
    val project: Project? = null,
    val loading: Boolean = false,
    /** Why the project cannot be opened; null when it can. */
    val problem: String? = null,
    /** The newest save was damaged and the previous one was opened. */
    val recovered: Boolean = false,
    val selectedClipId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Source files (by URI) that can no longer be read. */
    val missingSources: Set<String> = emptySet(),
    /** Chosen videos are being read before they join the project. */
    val adding: Boolean = false,
)

/**
 * The Video Editor: a project's clips in order, and the changes that can be made to them.
 * Every change is one step of undo and is saved automatically. Source videos are only read;
 * a clip is a reference to a part of one.
 */
@HiltViewModel
class VideoEditorViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val store: ProjectStore,
    private val sources: VideoSources,
    private val preview: ProjectPreview,
) : ViewModel() {

    private var history: EditHistory<Project>? = null

    /** The frame rate each source file states, read once a file. */
    private val frameRates = mutableMapOf<String, Float>()
    private var loadJob: Job? = null

    private val _ui = MutableStateFlow(VideoEditorUi())
    val ui: StateFlow<VideoEditorUi> = _ui.asStateFlow()

    val previewState: StateFlow<PreviewState> = preview.state
    val positionMs: StateFlow<Long> = preview.positionMs

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        // After Android restarted the app with the editor open: carry on with the same project.
        savedState.get<String>(KEY_PROJECT)?.let(::openProject)
    }

    /** Starts a new project from videos in the library, in the order given. */
    fun newProject(videos: List<Video>) = start { videos.map { clipFor(it) } }

    /** Starts a new project from files chosen with the system picker. */
    fun newProjectFromFiles(uris: List<Uri>) = start { uris.map { clipFor(it) } }

    /** Reopens a saved project. */
    fun openProject(id: String) {
        begin()
        loadJob = viewModelScope.launch {
            val entry = store.load(id)
            val project = entry.project
            if (project == null || project.kind != ProjectKind.VIDEO || project.audioEdit != null) {
                savedState[KEY_PROJECT] = null
                _ui.value = VideoEditorUi(problem = entry.problem ?: "This project cannot be opened in the Video Editor.")
            } else {
                show(project, entry.recovered)
            }
        }
    }

    /** Adds library videos after the selected clip, or at the end. */
    fun addVideos(videos: List<Video>) = add { videos.map { clipFor(it) } }

    fun addFiles(uris: List<Uri>) = add { uris.map { clipFor(it) } }

    fun select(clipId: String?) {
        _ui.update { it.copy(selectedClipId = clipId) }
    }

    fun seek(timelineMs: Long) = preview.seekTo(timelineMs)

    fun togglePlay() = preview.toggle()

    /**
     * Moves the playhead to the picture before or after the one showing, paused. Which
     * place that is, is [TimelineFrames]' rule; a file whose frame rate has not been read
     * yet, or that does not state one, is counted at thirty a second.
     */
    fun stepFrame(forward: Boolean) {
        val project = _ui.value.project ?: return
        val at = preview.pauseHere()
        val rate: (Clip) -> Float = { frameRates[it.sourceUri] ?: 0f }
        preview.seekTo(if (forward) TimelineFrames.forward(project, at, rate) else TimelineFrames.back(project, at, rate))
    }

    fun pause() = preview.pause()

    fun attach(view: android.view.SurfaceView) = preview.attach(view)

    fun detach(view: android.view.SurfaceView) = preview.detach(view)

    /** Cuts the clip under the playhead in two. */
    fun splitAtPlayhead() {
        val newId = store.newId()
        val at = preview.positionMs.value
        if (edit { Timeline.split(it, at, newId) }) {
            select(newId)
        } else {
            _messages.tryEmit("Move the playhead inside a clip, at least a tenth of a second from its ends, to split it there.")
        }
    }

    /** Sets the part of its source a clip uses. Afterwards the preview shows the edge that moved. */
    fun trim(clipId: String, startMs: Long, endMs: Long, showEnd: Boolean) {
        edit(
            positionAfter = { project ->
                val start = Timeline.startOf(project, clipId) ?: 0
                val length = project.clips.firstOrNull { it.id == clipId }?.durationMs ?: 0
                if (showEnd) start + (length - END_PEEK_MS).coerceAtLeast(0) else start
            },
        ) { ProjectEditor.trimClip(it, clipId, startMs, endMs) }
    }

    fun toggleMute(clipId: String) {
        edit { project ->
            val clip = project.clips.firstOrNull { it.id == clipId } ?: return@edit project
            ProjectEditor.setMuted(project, clipId, !clip.muted)
        }
    }

    fun setVolume(clipId: String, volume: Float) {
        edit { ProjectEditor.setVolume(it, clipId, volume) }
    }

    fun setFades(clipId: String, fadeInMs: Long, fadeOutMs: Long) {
        edit { ProjectEditor.setFades(it, clipId, fadeInMs, fadeOutMs) }
    }

    /** Changes how fast a clip plays. The clip changes length, so the playhead goes to its start. */
    fun setSpeed(clipId: String, speed: Float) {
        edit(positionAfter = { Timeline.startOf(it, clipId) ?: 0 }) { ProjectEditor.setSpeed(it, clipId, speed) }
    }

    /** Turns a clip's picture a quarter: clockwise for 1, the other way for -1. */
    fun turn(clipId: String, quarterTurns: Int) {
        edit { ProjectEditor.rotate(it, clipId, quarterTurns) }
    }

    /** Mirrors a clip's picture as it is seen: left to right, or top to bottom. */
    fun flip(clipId: String, horizontal: Boolean) {
        edit { ProjectEditor.flipAsSeen(it, clipId, horizontal) }
    }

    /** Keeps [seen] of a clip's picture, measured on the picture as it is shown. */
    fun setCrop(clipId: String, seen: CropRect) {
        edit { ProjectEditor.setCropAsSeen(it, clipId, seen) }
    }

    /** Sets how the picture gets from a clip to the next one, or how the project ends after the last. */
    fun setTransition(clipId: String, kind: TransitionKind, durationMs: Long) {
        edit { ProjectEditor.setTransitionAfter(it, clipId, kind, durationMs) }
    }

    /** Puts new words on a clip and returns the new text's id, or null when nothing was added. */
    fun addText(clipId: String, words: String): String? {
        val textId = store.newId()
        return if (edit { ProjectEditor.addText(it, clipId, textId, words) }) textId else null
    }

    fun changeText(clipId: String, textId: String, change: (ClipText) -> ClipText) {
        edit { ProjectEditor.changeText(it, clipId, textId, change) }
    }

    fun removeText(clipId: String, textId: String) {
        edit { ProjectEditor.removeText(it, clipId, textId) }
    }

    fun resetLook(clipId: String) {
        edit { ProjectEditor.resetLook(it, clipId) }
    }

    fun duplicate(clipId: String) {
        val newId = store.newId()
        if (edit(positionAfter = { Timeline.startOf(it, newId) ?: 0 }) { ProjectEditor.duplicateClip(it, clipId, newId) }) select(newId)
    }

    /** Moves a clip one place earlier (-1) or later (+1). */
    fun move(clipId: String, places: Int) {
        edit(positionAfter = { Timeline.startOf(it, clipId) ?: 0 }) { Timeline.moveBy(it, clipId, places) }
    }

    /** Takes a clip out of the project. The video file it came from is not touched. */
    fun remove(clipId: String) {
        val before = history?.current ?: return
        val start = Timeline.startOf(before, clipId) ?: return
        if (edit(positionAfter = { start.coerceAtMost(it.durationMs) }) { ProjectEditor.removeClip(it, clipId) }) {
            _messages.tryEmit("Clip removed from the project. The video file itself is untouched; Undo brings the clip back.")
        }
    }

    /** Points every clip that used a missing file at a file the user picked instead. */
    fun replaceSource(clipId: String, uri: Uri) {
        val old = history?.current?.clips?.firstOrNull { it.id == clipId }?.sourceUri ?: return
        viewModelScope.launch {
            val found = sources.describe(uri)
            if (found == null) {
                _messages.tryEmit("That file cannot be read as a video.")
                return@launch
            }
            sources.keepAccess(uri)
            edit(positionAfter = { Timeline.startOf(it, clipId) ?: 0 }) { project ->
                project.copy(
                    clips = project.clips.map { clip ->
                        if (clip.sourceUri != old) {
                            clip
                        } else {
                            ProjectEditor.sanitize(
                                clip.copy(
                                    sourceUri = uri.toString(),
                                    sourceName = found.name,
                                    sourceDurationMs = found.durationMs,
                                    width = found.width,
                                    height = found.height,
                                ),
                            )
                        }
                    },
                )
            }
            history?.current?.let(::checkSources)
        }
    }

    /**
     * Renames the project. Like the export settings, the name is not a step of undo: typing
     * it would otherwise fill the history with one step per letter.
     */
    fun rename(name: String) = setting { ProjectEditor.rename(it, name) }

    /** Chooses the shape of the exported picture; clips of another shape are fitted inside it. */
    fun setShape(shape: CanvasShape) = setting { it.copy(video = it.video.copy(shape = shape)) }

    fun undo() = step { it.undo() }

    fun redo() = step { it.redo() }

    /** Saves the project as it stands and returns its id for the export screen; null when it cannot be exported. */
    suspend fun prepareExport(): String? {
        val project = history?.current ?: return null
        if (!project.isExportable) return null
        preview.pause()
        store.flush()
        return if (store.save(project)) project.id else null
    }

    /**
     * Takes over [from], the same project as the export screen left it. That screen edits the
     * project while it covers the editor; without this the editor's next save would undo
     * what was chosen there. A clip trimmed there is an edit like any other and can be
     * undone; the name and the export settings are taken as they are.
     */
    fun adopt(from: Project) {
        val current = history?.current ?: return
        if (current.id != from.id) return
        if (from.clips != current.clips) edit(positionAfter = { 0 }) { it.copy(clips = from.clips) }
        setting { it.copy(name = from.name, output = from.output, video = from.video, audio = from.audio) }
    }

    /** Leaves the editor: the player is freed and any save still waiting is written. */
    fun close() {
        loadJob?.cancel()
        preview.release()
        history = null
        savedState[KEY_PROJECT] = null
        _ui.value = VideoEditorUi()
        viewModelScope.launch { store.flush() }
    }

    /** A still for a clip on the timeline. */
    suspend fun still(clip: Clip, heightPx: Int): Bitmap? = sources.still(clip.sourceUri, clip.startMs, heightPx)

    override fun onCleared() {
        preview.release()
    }

    private fun begin() {
        loadJob?.cancel()
        preview.release()
        history = null
        _ui.value = VideoEditorUi(loading = true)
    }

    private fun start(load: suspend () -> List<Clip?>) {
        begin()
        loadJob = viewModelScope.launch {
            val found = load()
            val clips = found.filterNotNull()
            if (clips.isEmpty()) {
                _ui.value = VideoEditorUi(problem = "None of the chosen videos can be read, so there is nothing to edit.")
                return@launch
            }
            val now = System.currentTimeMillis()
            val first = clips.first().sourceName.substringBeforeLast('.').ifBlank { "Untitled" }
            val name = if (clips.size == 1) first else "${first.take(60)} + ${clips.size - 1} more"
            val project = Project(
                id = store.newId(),
                name = name.take(80),
                kind = ProjectKind.VIDEO,
                createdAtMs = now,
                updatedAtMs = now,
                clips = clips,
            )
            // A project the user asked for is kept from the start, not only once it is changed.
            store.save(project)
            show(project, recovered = false)
            leftOut(found.size - clips.size)
        }
    }

    private fun add(load: suspend () -> List<Clip?>) {
        if (history == null || _ui.value.adding) return
        _ui.update { it.copy(adding = true) }
        viewModelScope.launch {
            val found = load()
            val clips = found.filterNotNull()
            _ui.update { it.copy(adding = false) }
            val after = _ui.value.selectedClipId
            val firstNew = clips.firstOrNull()?.id
            if (edit(positionAfter = { project -> firstNew?.let { Timeline.startOf(project, it) } ?: 0 }) { Timeline.insertAfter(it, after, clips) }) {
                history?.current?.let(::checkSources)
            }
            leftOut(found.size - clips.size)
        }
    }

    private fun leftOut(count: Int) {
        if (count == 1) _messages.tryEmit("One of the chosen videos could not be read and was left out.")
        if (count > 1) _messages.tryEmit("$count of the chosen videos could not be read and were left out.")
    }

    private suspend fun clipFor(video: Video): Clip? {
        // The media library does not always know a file's length or picture size; the file does.
        if (video.durationMs > 0 && video.width > 0 && video.height > 0) {
            return clip(video.uri, video.fileName.ifEmpty { video.title }, video.durationMs, video.width, video.height)
        }
        val found = sources.describe(Uri.parse(video.uri)) ?: return null
        return clip(video.uri, video.fileName.ifEmpty { found.name }, found.durationMs, found.width, found.height)
    }

    private suspend fun clipFor(uri: Uri): Clip? {
        val found = sources.describe(uri) ?: return null
        sources.keepAccess(uri)
        return clip(uri.toString(), found.name, found.durationMs, found.width, found.height)
    }

    private fun clip(uri: String, name: String, durationMs: Long, width: Int, height: Int) = ProjectEditor.sanitize(
        Clip(
            id = store.newId(),
            sourceUri = uri,
            sourceName = name,
            sourceDurationMs = durationMs,
            startMs = 0,
            endMs = durationMs,
            width = width,
            height = height,
        ),
    )

    private fun show(project: Project, recovered: Boolean) {
        history = EditHistory(project)
        savedState[KEY_PROJECT] = project.id
        _ui.value = VideoEditorUi(project = project, recovered = recovered, selectedClipId = project.clips.firstOrNull()?.id)
        preview.show(project, 0)
        checkSources(project)
        learnFrameRates(project)
    }

    /** Reads the frame rate of every file of [project] that has not been read yet, for [stepFrame]. */
    private fun learnFrameRates(project: Project) {
        val unread = project.clips.map { it.sourceUri }.distinct().filterNot { it in frameRates }
        if (unread.isEmpty()) return
        viewModelScope.launch { unread.forEach { frameRates[it] = sources.frameRate(it) } }
    }

    private fun checkSources(project: Project) {
        viewModelScope.launch {
            val missing = project.clips.map { it.sourceUri }.distinct().filterNot { sources.canRead(it) }.toSet()
            // Only if the same project is still open.
            _ui.update { if (it.project?.id == project.id) it.copy(missingSources = missing) else it }
        }
    }

    /**
     * Applies one edit, records it for undo, saves it and shows it. [positionAfter] says where
     * the playhead should be afterwards; by default it stays where it is. False when the edit
     * changed nothing.
     */
    private fun edit(positionAfter: ((Project) -> Long)? = null, change: (Project) -> Project): Boolean {
        val changes = history ?: return false
        val before = changes.current
        val changed = change(before)
        if (changed == before) return false
        val after = changed.copy(updatedAtMs = System.currentTimeMillis())
        changes.push(after)
        apply(after, positionAfter?.invoke(after) ?: preview.positionMs.value)
        store.autosave(after)
        return true
    }

    /** A change to the name or the export settings: saved and shown, but not a step of undo. */
    private fun setting(change: (Project) -> Project) {
        val changes = history ?: return
        val changed = change(changes.current)
        if (changed == changes.current) return
        val after = changed.copy(updatedAtMs = System.currentTimeMillis())
        changes.replaceCurrent(after)
        _ui.update { it.copy(project = after) }
        store.autosave(after)
    }

    private fun step(move: (EditHistory<Project>) -> Project?) {
        val changes = history ?: return
        val now = changes.current
        // Undo and redo move the edits to the clips, not the name or the export settings.
        val project = (move(changes) ?: return).copy(
            name = now.name,
            output = now.output,
            video = now.video,
            audio = now.audio,
            updatedAtMs = System.currentTimeMillis(),
        )
        changes.replaceCurrent(project)
        apply(project, preview.positionMs.value)
        store.autosave(project)
        // A step can bring back a clip whose file has gone, or one that replaced it.
        checkSources(project)
    }

    private fun apply(project: Project, positionMs: Long) {
        _ui.update { ui ->
            ui.copy(
                project = project,
                // A clip that no longer exists cannot stay selected.
                selectedClipId = ui.selectedClipId?.takeIf { id -> project.clips.any { it.id == id } },
                canUndo = history?.canUndo == true,
                canRedo = history?.canRedo == true,
            )
        }
        preview.show(project, positionMs.coerceIn(0, project.durationMs))
        learnFrameRates(project)
    }

    private companion object {
        const val KEY_PROJECT = "videoEditorProject"

        /** How far before a trimmed clip's new end the preview is placed, so the last moment can be seen. */
        const val END_PEEK_MS = 500L
    }
}
