package com.acegears.drifter.feature.musiceditor

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.AudioAnalysis
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioExportSettings
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.AudioPart
import com.acegears.drifter.core.common.AudioRenderer
import com.acegears.drifter.core.common.AudioSegment
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.Markers
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.EditHistory
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.SoundSpeed
import com.acegears.drifter.core.common.UnderTrack
import com.acegears.drifter.core.common.WaveformPeaks
import com.acegears.drifter.core.designsystem.makeCoverJpeg
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.Level
import com.acegears.drifter.media.export.DecodeResult
import com.acegears.drifter.media.export.DecodedAudio
import com.acegears.drifter.media.export.EditPlayer
import com.acegears.drifter.media.export.EditSound
import com.acegears.drifter.media.export.EditSoundResult
import com.acegears.drifter.media.export.ExportRepository
import com.acegears.drifter.media.export.PcmStore
import com.acegears.drifter.media.export.ProjectStore
import com.acegears.drifter.media.export.RelinkResult
import com.acegears.drifter.media.export.openEdit
import com.acegears.drifter.media.export.relink
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The open project's cover picture for the export dialog: the picture small, and what went wrong choosing one. */
data class CoverState(val picture: ImageBitmap? = null, val problem: String? = null)

data class AudioEditorUi(
    /** A sound is being decoded; [loadProgress] runs from 0 to 1. */
    val loading: Boolean = false,
    val loadProgress: Float = 0f,
    val problem: String? = null,
    /** The file [problem] is about, when choosing it again could mend the project. */
    val missing: AudioPart? = null,
    val project: Project? = null,
    val peaks: WaveformPeaks? = null,
    /** The selected range in frames of the edited sound; there is a selection when the end is past the start. */
    val selectionStart: Long = 0,
    val selectionEnd: Long = 0,
    val loop: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Length of what was last copied, in frames; 0 when nothing has been. */
    val clipboardFrames: Long = 0,
    /** A longer job in progress ("Measuring loudness"), or null. */
    val busy: String? = null,
    /** Why the last marker asked for was not put in, in words; null when it was. */
    val markerRefusal: String? = null,
) {
    val edit: AudioEdit? get() = project?.audioEdit
    val hasSelection: Boolean get() = selectionEnd > selectionStart
}

/**
 * The Music Editor's workspace. The sound is decoded once into working storage; every edit
 * changes only the project's list of pieces, is saved automatically and can be undone. The
 * original file is read, never written.
 */
@HiltViewModel
class AudioEditorViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: ProjectStore,
    private val pcm: PcmStore,
    private val player: EditPlayer,
    private val exports: ExportRepository,
) : ViewModel() {

    private var history: EditHistory<AudioEdit>? = null
    private var audio: EditSound? = null

    // The sound for each set of files met in this sitting, so that undoing an added file (and making it again) has its sound at hand.
    private val sounds = HashMap<Pair<List<AudioPart>, AudioPart?>, EditSound>()
    private var clipboard: List<AudioSegment> = emptyList()
    private var loadJob: Job? = null

    // The project that could not be opened because of one file; kept so that the file can be chosen again.
    private var unopened: Project? = null

    private val _ui = MutableStateFlow(AudioEditorUi())
    val ui: StateFlow<AudioEditorUi> = _ui.asStateFlow()

    private val _cover = MutableStateFlow(CoverState())

    /** The open project's cover picture as the export dialog shows it. Kept apart from [ui], which is made anew with every edit. */
    val cover: StateFlow<CoverState> = _cover.asStateFlow()

    val isPlaying: StateFlow<Boolean> = player.isPlaying
    val position: StateFlow<Long> = player.position

    /** How loud the preview is where it is being heard. */
    val level: StateFlow<Level> = player.level

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Starts a new project from a sound file. */
    fun openSource(uri: String, name: String) = open {
        val decoded = decode(uri) ?: return@open
        // A new project smooths its cuts; one made before smoothing existed stays as it was saved.
        val edit = AudioEditor.setSmoothCuts(AudioEditor.initial(decoded.sampleRate, decoded.channels, decoded.frames), true)
        val now = System.currentTimeMillis()
        val durationMs = edit.durationMs.coerceAtLeast(ProjectEditor.MIN_CLIP_MS)
        val project = Project(
            id = store.newId(),
            name = name.substringBeforeLast('.').take(80).ifBlank { "Untitled" },
            kind = ProjectKind.AUDIO,
            createdAtMs = now,
            updatedAtMs = now,
            clips = listOf(Clip(store.newId(), uri, name, durationMs, 0, durationMs)),
            audioEdit = edit,
        )
        show(project, EditSound(AudioSources.of(project), listOf(decoded), decoded.sampleRate, decoded.channels))
    }

    /**
     * Joins another sound file to the end of the edit. It is decoded like the first; a file
     * at another rate or with other channels is brought to the project's as it is read.
     */
    fun addSource(uri: String, name: String) {
        val changes = history ?: return
        val project = _ui.value.project ?: return
        val sound = audio ?: return
        if (_ui.value.busy != null) return
        if (sound.parts.size >= AudioSources.MAX_PARTS) {
            _messages.tryEmit("A project can be made of ${AudioSources.MAX_PARTS} sounds at most.")
            return
        }
        player.pause()
        _ui.update { it.copy(busy = "Opening the sound to add") }
        viewModelScope.launch {
            val result = pcm.open(uri)
            _ui.update { it.copy(busy = null) }
            val decoded = when (result) {
                is DecodeResult.Failed -> {
                    _messages.tryEmit(result.message)
                    return@launch
                }
                is DecodeResult.Ok -> result.audio
            }
            val edit = changes.current
            // The edit may have changed while the file was decoded; the files it is made of are what count.
            val now = soundFor(project, edit) ?: return@launch
            val part = AudioPart(uri, name, decoded.sampleRate, decoded.channels, decoded.frames)
            val joined = AudioEditor.appendSource(edit, now.parts, part)
            if (joined === edit) {
                _messages.tryEmit("That sound could not be added.")
                return@launch
            }
            sounds[joined.parts to now.underPart] = EditSound(joined.parts, now.decoded + decoded, edit.sampleRate, edit.channels, now.underPart, now.underDecoded)
            // The screen's own line says what the edit is now made of; a message would lie over the tools.
            commit({ joined }, selection = null, keepSelection = true)
        }
    }

    /**
     * Puts a second sound under the edit (music under a voice), in place of any that was
     * there: from the start, at half loudness, its ends faded. It is decoded like any other.
     */
    fun addUnder(uri: String, name: String) {
        val changes = history ?: return
        val project = _ui.value.project ?: return
        if (audio == null || _ui.value.busy != null) return
        player.pause()
        _ui.update { it.copy(busy = "Opening the sound to put under") }
        viewModelScope.launch {
            val result = pcm.open(uri)
            _ui.update { it.copy(busy = null) }
            val decoded = when (result) {
                is DecodeResult.Failed -> {
                    _messages.tryEmit(result.message)
                    return@launch
                }
                is DecodeResult.Ok -> result.audio
            }
            val edit = changes.current
            val now = soundFor(project, edit) ?: return@launch
            val part = AudioPart(uri, name, decoded.sampleRate, decoded.channels, decoded.frames)
            val under = AudioEditor.setUnder(edit, UnderTrack(part))
            if (under === edit) {
                _messages.tryEmit("That sound could not be put under this one.")
                return@launch
            }
            sounds[now.parts to part] = EditSound(now.parts, now.decoded, edit.sampleRate, edit.channels, part, decoded)
            commit({ under }, selection = null, keepSelection = true)
        }
    }

    /** Changes the sound under the edit: its level, where it starts, whether it repeats or fades. */
    fun changeUnder(change: (UnderTrack) -> UnderTrack) =
        commit({ edit -> edit.under?.let { AudioEditor.setUnder(edit, change(it)) } ?: edit }, selection = null, keepSelection = true)

    fun removeUnder() = commit({ AudioEditor.setUnder(it, null) }, selection = null, keepSelection = true)

    /** Reopens a saved Music Editor project. */
    fun openProject(id: String) = open {
        val entry = store.load(id)
        val project = entry.project
        val edit = project?.audioEdit
        val parts = if (project == null) emptyList() else AudioSources.of(project)
        if (project == null || edit == null || parts.isEmpty()) {
            _ui.value = AudioEditorUi(problem = entry.problem ?: "This is not a Music Editor project.")
            return@open
        }
        if (openFiles(project) && entry.recovered) _messages.tryEmit("This project's last save was damaged; the save before it was opened.")
    }

    /** Opens [project]'s files and shows it; when one file is the reason it cannot be, that file can be chosen again. */
    private suspend fun openFiles(project: Project): Boolean {
        val edit = project.audioEdit ?: return false
        val opened = pcm.openEdit(AudioSources.of(project), edit.sampleRate, edit.channels, edit.under?.part) { fraction ->
            _ui.update { it.copy(loadProgress = fraction) }
        }
        return when (opened) {
            is EditSoundResult.Failed -> {
                unopened = project.takeIf { opened.part != null }
                _ui.value = AudioEditorUi(problem = opened.message, missing = opened.part)
                false
            }
            is EditSoundResult.Ok -> {
                show(project, opened.sound)
                true
            }
        }
    }

    /**
     * The file the project could not be opened for, chosen again at [uri]. It is taken only
     * when it is exactly the sound the edit was made from; the project is then saved naming
     * it and opened. Otherwise nothing changes and the reason is shown. A project made of
     * several files that have gone asks for the next one after this.
     */
    fun relink(uri: String, name: String) {
        val project = unopened ?: return
        val part = _ui.value.missing ?: return
        open {
            val result = pcm.relink(project, part, uri, name) { fraction -> _ui.update { it.copy(loadProgress = fraction) } }
            when (result) {
                is RelinkResult.Refused -> {
                    unopened = project
                    _ui.value = AudioEditorUi(problem = result.message, missing = part)
                }
                is RelinkResult.Ok -> {
                    if (result.project !== project && !store.save(result.project)) {
                        unopened = project
                        _ui.value = AudioEditorUi(problem = "The project could not be saved with the file chosen. Check that there is free storage.", missing = part)
                    } else {
                        openFiles(result.project)
                    }
                }
            }
        }
    }

    /** Stops the preview and writes any save still waiting. Call when the editor is left. */
    fun close() {
        player.pause()
        viewModelScope.launch { store.flush() }
    }

    fun select(from: Long, to: Long) {
        val frames = _ui.value.edit?.frames ?: return
        val a = minOf(from, to).coerceIn(0, frames)
        val b = maxOf(from, to).coerceIn(0, frames)
        _ui.update { it.copy(selectionStart = a, selectionEnd = b) }
    }

    fun selectAll() = select(0, Long.MAX_VALUE)

    fun clearSelection() = _ui.update { it.copy(selectionStart = 0, selectionEnd = 0) }

    fun setLoop(on: Boolean) {
        val wasPlaying = isPlaying.value
        _ui.update { it.copy(loop = on) }
        if (wasPlaying) play()
    }

    fun seek(frame: Long) {
        val wasPlaying = isPlaying.value
        player.seek(frame)
        if (wasPlaying) play()
    }

    fun togglePlay() {
        if (isPlaying.value) player.pause() else play()
    }

    fun undo() = step { it.undo() }

    fun redo() = step { it.redo() }

    // Edits. Those that need a part to act on say so when nothing is selected; the rest act on everything.

    fun trimToSelection() = onSelection { edit, a, b -> AudioEditor.keep(edit, a, b) to null }

    fun cutSelection() = onSelection { edit, a, b -> AudioEditor.delete(edit, a, b) to null }

    fun silenceSelection() = onSelection { edit, a, b -> AudioEditor.silence(edit, a, b) to (a to b) }

    fun duplicateSelection() = onSelection { edit, a, b -> AudioEditor.duplicate(edit, a, b) to (b to b + (b - a)) }

    fun copySelection() {
        val state = _ui.value
        val edit = state.edit ?: return
        if (!state.hasSelection) {
            _messages.tryEmit("Select a part of the sound first.")
            return
        }
        clipboard = AudioEditor.copy(edit, state.selectionStart, state.selectionEnd)
        _ui.update { it.copy(clipboardFrames = clipboard.sumOf { piece -> piece.frames }) }
    }

    /** Inserts what was copied at the playhead. */
    fun paste() {
        if (clipboard.isEmpty()) return
        val at = position.value
        val length = clipboard.sumOf { it.frames }
        commit({ AudioEditor.paste(it, clipboard, at) }, selection = at to at + length)
    }

    fun insertSilence(seconds: Float) {
        val edit = _ui.value.edit ?: return
        val frames = (seconds * edit.sampleRate).toLong()
        val at = position.value
        commit({ AudioEditor.insertSilence(it, at, frames) }, selection = at to at + frames)
    }

    fun changeVolume(decibels: Float) = onRange { edit, a, b -> AudioEditor.amplify(edit, a, b, AudioEditor.factor(decibels)) }

    fun fadeIn() = onRange { edit, a, b -> AudioEditor.fadeIn(edit, a, b) }

    fun fadeOut() = onRange { edit, a, b -> AudioEditor.fadeOut(edit, a, b) }

    fun reverse() = onRange { edit, a, b -> AudioEditor.reverse(edit, a, b) }

    /** How fast the whole finished sound plays, at the same pitch. */
    fun setTempo(tempo: Float) = commit({ AudioEditor.setSpeed(it, it.speed.copy(tempo = tempo)) }, selection = null, keepSelection = true)

    /** How high the whole finished sound is, in semitones, at the same tempo. */
    fun setPitch(semitones: Float) = commit({ AudioEditor.setSpeed(it, it.speed.copy(semitones = semitones)) }, selection = null, keepSelection = true)

    fun resetSpeed() = commit({ AudioEditor.setSpeed(it, SoundSpeed.PLAIN) }, selection = null, keepSelection = true)

    /** The equalizer of the whole finished sound; one that changes nothing takes it off. */
    fun setTone(tone: EffectSettings) = commit({ AudioEditor.setTone(it, tone) }, selection = null, keepSelection = true)

    /** Whether joins between pieces are crossed over a few thousandths of a second instead of cut straight. */
    // Markers: named places that stay with the sound they mark. Each change is an edit like any other, so Undo takes it back.

    /** Puts a marker where the playhead is; it is called by its place until it is given a name. */
    fun addMarker() {
        val edit = _ui.value.edit ?: return
        val at = position.value
        val reason = Markers.refusal(edit, at)
        _ui.update { it.copy(markerRefusal = reason) }
        if (reason == null) commit({ AudioEditor.addMarker(it, at, "") }, selection = null, keepSelection = true)
    }

    fun renameMarker(frame: Long, label: String) = commit({ AudioEditor.renameMarker(it, frame, label) }, selection = null, keepSelection = true)

    fun removeMarker(frame: Long) = commit({ AudioEditor.removeMarker(it, frame) }, selection = null, keepSelection = true)

    fun goToMarker(frame: Long) {
        _ui.update { it.copy(markerRefusal = null) }
        seek(frame)
    }

    fun previousMarker() {
        Markers.before(_ui.value.edit?.markers.orEmpty(), position.value)?.let { goToMarker(it.frame) }
    }

    fun nextMarker() {
        Markers.after(_ui.value.edit?.markers.orEmpty(), position.value)?.let { goToMarker(it.frame) }
    }

    fun setSmoothCuts(smooth: Boolean) = commit({ AudioEditor.setSmoothCuts(it, smooth) }, selection = null, keepSelection = true)

    /** Raises or lowers the selection (or everything) so that its loudest moment is just under full scale. */
    fun normalize() {
        val state = _ui.value
        val edit = state.edit ?: return
        val decoded = audio ?: return
        val (a, b) = if (state.hasSelection) state.selectionStart to state.selectionEnd else 0L to edit.frames
        player.pause()
        _ui.update { it.copy(busy = "Measuring loudness") }
        viewModelScope.launch {
            val peak = withContext(Dispatchers.Default) {
                decoded.openSource().use { source -> AudioAnalysis.peak(AudioRenderer(edit, source), a, b, edit.channels) }
            }
            _ui.update { it.copy(busy = null) }
            if (peak <= 0f) {
                _messages.tryEmit("That part is silent, so there is nothing to normalize.")
            } else {
                commit({ AudioEditor.amplify(it, a, b, NORMALIZE_TARGET / peak) }, selection = null, keepSelection = true)
            }
        }
    }

    fun rename(name: String) {
        val project = _ui.value.project ?: return
        val renamed = ProjectEditor.rename(project, name)
        if (renamed == project) return
        val saved = renamed.copy(updatedAtMs = System.currentTimeMillis())
        _ui.update { it.copy(project = saved) }
        store.autosave(saved)
    }

    /**
     * Queues the edited sound for export and calls [onStarted] once it is queued. It runs in
     * this view model's scope, not the screen's, so that an export asked for is queued also
     * when the screen is left at that moment.
     */
    fun export(fileName: String, format: AudioFormat, bitrateKbps: Int, tags: SoundTags, destination: android.net.Uri?, onStarted: () -> Unit) {
        viewModelScope.launch { if (queue(fileName, format, bitrateKbps, tags, destination)) onStarted() }
    }

    /** Queues the edited sound for export. False when there is nothing to export. */
    private suspend fun queue(fileName: String, format: AudioFormat, bitrateKbps: Int, tags: SoundTags, destination: android.net.Uri?): Boolean {
        // The details are kept with the project, so that the next export offers them again.
        val current = _ui.value.project ?: return false
        val project = current.copy(audio = AudioExportSettings(bitrateKbps, format, SoundTagWriter.tidy(tags), cover = current.audio.cover))
        if (!project.isExportable) return false
        player.pause()
        store.flush()
        store.save(project)
        _ui.update { it.copy(project = project) }
        exports.enqueue(project, FileNames.sanitize(fileName), destination)
        return true
    }

    val canExportToMusicFolder: Boolean get() = exports.hasDefaultLocation

    override fun onCleared() {
        player.release()
    }

    private fun open(block: suspend () -> Unit) {
        loadJob?.cancel()
        player.pause()
        history = null
        audio = null
        unopened = null
        _ui.value = AudioEditorUi(loading = true)
        loadJob = viewModelScope.launch { block() }
    }

    private suspend fun decode(uri: String): DecodedAudio? =
        when (val result = pcm.open(uri) { fraction -> _ui.update { it.copy(loadProgress = fraction) } }) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> {
                _ui.value = AudioEditorUi(problem = result.message)
                null
            }
        }

    private fun show(project: Project, sound: EditSound) {
        val edit = project.audioEdit ?: return
        sounds.clear()
        sounds[sound.parts to sound.underPart] = sound
        audio = sound
        history = EditHistory(edit)
        player.load(sound, edit)
        player.seek(0)
        _ui.value = AudioEditorUi(project = project, peaks = sound.peaks)
        _cover.value = CoverState()
        if (project.audio.cover) viewModelScope.launch { showCover(project.id) }
    }

    private suspend fun showCover(projectId: String) {
        val kept = store.cover(projectId)
        // Small: it is drawn the size of a thumb.
        val picture = kept?.jpeg?.let { bytes ->
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
            }
        }
        if (_ui.value.project?.id == projectId) _cover.value = CoverState(picture = picture)
    }

    /**
     * Makes the picture at [uri] the project's cover: a small JPEG of it is kept beside the
     * project (the picture itself is only read) and goes into the files exported from now on.
     * A picture that cannot be read changes nothing and is said so.
     */
    fun setCover(uri: String) {
        val id = _ui.value.project?.id ?: return
        viewModelScope.launch {
            val jpeg = makeCoverJpeg(context, uri)
            if (jpeg == null || !store.setCover(id, jpeg)) {
                if (_ui.value.project?.id == id) _cover.update { it.copy(problem = "That picture could not be read, so the cover was not changed.") }
                return@launch
            }
            keepCoverFlag(id, true)
            showCover(id)
        }
    }

    /** The project has no cover any more. The picture it was made from is not touched. */
    fun removeCover() {
        val id = _ui.value.project?.id ?: return
        viewModelScope.launch {
            store.clearCover(id)
            keepCoverFlag(id, false)
            if (_ui.value.project?.id == id) _cover.value = CoverState()
        }
    }

    /** Says in the project whether it has a cover, on the project as it is now: an edit made meanwhile is kept. */
    private fun keepCoverFlag(id: String, has: Boolean) {
        var changed: Project? = null
        _ui.update { old ->
            val project = old.project
            if (project == null || project.id != id || project.audio.cover == has) {
                old
            } else {
                project.copy(audio = project.audio.copy(cover = has), updatedAtMs = System.currentTimeMillis()).let { saved ->
                    changed = saved
                    old.copy(project = saved)
                }
            }
        }
        changed?.let(store::autosave)
    }

    /**
     * The sound made of the files [edit] is made of, with the sound under it. Every file an
     * edit in this sitting's history names has been opened in some sound already, so one
     * not met in this pairing is put together from those.
     */
    private fun soundFor(project: Project, edit: AudioEdit): EditSound? {
        val parts = AudioSources.of(project.copy(audioEdit = edit))
        val under = edit.under?.part
        sounds[parts to under]?.let { return it }
        val files = sounds.values.firstOrNull { it.parts == parts } ?: return null
        val below = if (under == null) null else sounds.values.firstOrNull { it.underPart == under }?.underDecoded ?: return null
        return EditSound(parts, files.decoded, edit.sampleRate, edit.channels, under, below).also { sounds[parts to under] = it }
    }

    private fun onSelection(change: (AudioEdit, Long, Long) -> Pair<AudioEdit, Pair<Long, Long>?>) {
        val state = _ui.value
        val edit = state.edit ?: return
        if (!state.hasSelection) {
            _messages.tryEmit("Select a part of the sound first.")
            return
        }
        val (changed, selection) = change(edit, state.selectionStart, state.selectionEnd)
        if (changed.frames <= 0) {
            _messages.tryEmit("That would leave nothing. Select less.")
            return
        }
        commit({ changed }, selection, playhead = state.selectionStart)
    }

    private fun onRange(change: (AudioEdit, Long, Long) -> AudioEdit) {
        val state = _ui.value
        val edit = state.edit ?: return
        val (a, b) = if (state.hasSelection) state.selectionStart to state.selectionEnd else 0L to edit.frames
        commit({ change(it, a, b) }, selection = null, keepSelection = true)
    }

    /** Makes one edit: records it for undo, loads it into the preview player and saves it. */
    private fun commit(change: (AudioEdit) -> AudioEdit, selection: Pair<Long, Long>?, keepSelection: Boolean = false, playhead: Long? = null) {
        val changes = history ?: return
        val project = _ui.value.project ?: return
        val edited = change(changes.current)
        if (edited == changes.current) return
        // An edit is only made when its sound is at hand; one that is not would be an undo step that plays nothing.
        if (soundFor(project, edited) == null) {
            _messages.tryEmit("That could not be done: one of this project's sounds is not open.")
            return
        }
        changes.push(edited)
        publish(project, edited, selection, keepSelection, playhead)
    }

    private fun step(move: (EditHistory<AudioEdit>) -> AudioEdit?) {
        val changes = history ?: return
        val project = _ui.value.project ?: return
        val edit = move(changes) ?: return
        publish(project, edit, selection = null, keepSelection = false, playhead = null)
    }

    private fun publish(project: Project, edit: AudioEdit, selection: Pair<Long, Long>?, keepSelection: Boolean, playhead: Long?) {
        // Undoing or redoing an added file changes which files the edit is made of.
        val sound = soundFor(project, edit) ?: return
        audio = sound
        val at = (playhead ?: position.value).coerceIn(0, edit.frames)
        player.load(sound, edit)
        player.seek(at)
        val saved = project.copy(audioEdit = edit, updatedAtMs = System.currentTimeMillis())
        _ui.update { old ->
            val (a, b) = when {
                selection != null -> selection
                keepSelection -> old.selectionStart to old.selectionEnd
                else -> 0L to 0L
            }
            old.copy(
                project = saved,
                peaks = sound.peaks,
                selectionStart = a.coerceIn(0, edit.frames),
                selectionEnd = b.coerceIn(0, edit.frames),
                canUndo = history?.canUndo == true,
                canRedo = history?.canRedo == true,
            )
        }
        store.autosave(saved)
    }

    private fun play() {
        val state = _ui.value
        if (state.hasSelection) {
            val at = position.value
            // Outside the selection, or at its end: start from its beginning.
            if (at < state.selectionStart || at >= state.selectionEnd) player.seek(state.selectionStart)
            player.play(until = state.selectionEnd, loopFrom = if (state.loop) state.selectionStart else -1)
        } else {
            player.play(loopFrom = if (state.loop) 0 else -1)
        }
    }

    private companion object {
        /** One decibel under full scale. */
        const val NORMALIZE_TARGET = 0.891f
    }
}
