package com.acegears.drifter.core.common

/** What a project produces. An audio project has no picture. */
enum class ProjectKind { AUDIO, VIDEO }

/** What an export writes: the video with its sound, or only the sound. */
enum class ExportOutput { VIDEO, AUDIO_ONLY }

enum class VideoCodec(val label: String) {
    H264("H.264 (plays everywhere)"),
    H265("H.265 (smaller files)"),
}

enum class ExportQuality(val label: String) { LOW("Smaller file"), MEDIUM("Balanced"), HIGH("Best quality") }

/** The shape of the exported picture. A clip of another shape is fitted inside it, never cropped or stretched. */
enum class CanvasShape(val label: String, val widthUnits: Int, val heightUnits: Int) {
    ORIGINAL("Same as the first clip", 0, 0),
    WIDE_16_9("16:9", 16, 9),
    TALL_9_16("9:16", 9, 16),
    SQUARE("1:1", 1, 1),
    CLASSIC_4_3("4:3", 4, 3),
    TALL_3_4("3:4", 3, 4),
    TALL_4_5("4:5", 4, 5),
    CINEMA_21_9("21:9", 21, 9),
}

/** A picture size in pixels. */
data class FrameSize(val width: Int, val height: Int)

data class VideoExportSettings(
    /** Length of the picture's shorter side in pixels; 0 keeps the source size. */
    val shortSide: Int = 0,
    val codec: VideoCodec = VideoCodec.H264,
    val quality: ExportQuality = ExportQuality.MEDIUM,
    val includeAudio: Boolean = true,
    val shape: CanvasShape = CanvasShape.ORIGINAL,
)

/** The file types an edited sound can be saved as. */
enum class AudioFormat(val label: String, val extension: String, val mimeType: String) {
    M4A("M4A (AAC, small)", "m4a", "audio/mp4"),
    WAV("WAV (uncompressed, exact)", "wav", "audio/x-wav"),
}

data class AudioExportSettings(val bitrateKbps: Int = 192, val format: AudioFormat = AudioFormat.M4A)

/**
 * A piece of one source file: which file, and the part of it that is used. A clip only points
 * at its source; editing a clip never changes the file.
 */
data class Clip(
    val id: String,
    val sourceUri: String,
    val sourceName: String,
    val sourceDurationMs: Long,
    /** Where the used part begins in the source. */
    val startMs: Long,
    /** Where it ends in the source (exclusive). */
    val endMs: Long,
    val muted: Boolean = false,
    /** Picture size of the source; 0 for audio or when unknown. */
    val width: Int = 0,
    val height: Int = 0,
) {
    val durationMs: Long get() = endMs - startMs
}

/** An editing project: an ordered list of clips and how to export them. Sources are only referenced. */
data class Project(
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val clips: List<Clip> = emptyList(),
    val output: ExportOutput = if (kind == ProjectKind.AUDIO) ExportOutput.AUDIO_ONLY else ExportOutput.VIDEO,
    val video: VideoExportSettings = VideoExportSettings(),
    val audio: AudioExportSettings = AudioExportSettings(),
    /**
     * For a project made in the Music Editor: how the one source sound has been cut up and
     * re-weighted. Null for every other project.
     */
    val audioEdit: AudioEdit? = null,
) {
    val durationMs: Long get() = audioEdit?.durationMs ?: clips.sumOf { it.durationMs }

    val isExportable: Boolean
        get() = if (audioEdit != null) {
            clips.isNotEmpty() && audioEdit.frames > 0
        } else {
            clips.isNotEmpty() && clips.all { it.durationMs >= ProjectEditor.MIN_CLIP_MS }
        }
}

/** A place on the project's timeline, as a clip and a time in that clip's source. */
data class ClipPosition(val clipIndex: Int, val sourceMs: Long)

/**
 * Every change that can be made to a project. Each returns a new project and leaves the one
 * it was given untouched, which is what makes undo simple. A change that does nothing returns
 * the same instance.
 */
object ProjectEditor {
    const val MIN_CLIP_MS = 100L
    private const val MAX_NAME_LENGTH = 80

    fun rename(project: Project, name: String): Project {
        val clean = name.trim().take(MAX_NAME_LENGTH)
        return if (clean.isEmpty() || clean == project.name) project else project.copy(name = clean)
    }

    fun addClip(project: Project, clip: Clip, index: Int = project.clips.size): Project {
        val clips = project.clips.toMutableList()
        clips.add(index.coerceIn(0, clips.size), sanitize(clip))
        return project.copy(clips = clips)
    }

    fun removeClip(project: Project, clipId: String): Project {
        if (project.clips.none { it.id == clipId }) return project
        return project.copy(clips = project.clips.filterNot { it.id == clipId })
    }

    fun moveClip(project: Project, clipId: String, toIndex: Int): Project {
        val from = project.clips.indexOfFirst { it.id == clipId }
        if (from < 0) return project
        val clips = project.clips.toMutableList()
        val clip = clips.removeAt(from)
        clips.add(toIndex.coerceIn(0, clips.size), clip)
        return if (clips == project.clips) project else project.copy(clips = clips)
    }

    fun duplicateClip(project: Project, clipId: String, newId: String): Project {
        val index = project.clips.indexOfFirst { it.id == clipId }
        if (index < 0) return project
        val clips = project.clips.toMutableList()
        clips.add(index + 1, clips[index].copy(id = newId))
        return project.copy(clips = clips)
    }

    /** Sets the used part of a clip, kept inside its source and never shorter than [MIN_CLIP_MS]. */
    fun trimClip(project: Project, clipId: String, startMs: Long, endMs: Long): Project =
        update(project, clipId) { sanitize(it.copy(startMs = startMs, endMs = endMs)) }

    fun setMuted(project: Project, clipId: String, muted: Boolean): Project =
        update(project, clipId) { it.copy(muted = muted) }

    /** Cuts a clip in two at [atSourceMs], a time in its source. Nothing changes unless the cut is inside the clip. */
    fun splitClip(project: Project, clipId: String, atSourceMs: Long, newId: String): Project {
        val index = project.clips.indexOfFirst { it.id == clipId }
        if (index < 0) return project
        val clip = project.clips[index]
        if (atSourceMs < clip.startMs + MIN_CLIP_MS || atSourceMs > clip.endMs - MIN_CLIP_MS) return project
        val clips = project.clips.toMutableList()
        clips[index] = clip.copy(endMs = atSourceMs)
        clips.add(index + 1, clip.copy(id = newId, startMs = atSourceMs))
        return project.copy(clips = clips)
    }

    /** Which clip is at [timelineMs], and where in its source; null outside the project. */
    fun locate(project: Project, timelineMs: Long): ClipPosition? {
        if (timelineMs < 0) return null
        var clipStart = 0L
        project.clips.forEachIndexed { index, clip ->
            if (timelineMs < clipStart + clip.durationMs) return ClipPosition(index, clip.startMs + (timelineMs - clipStart))
            clipStart += clip.durationMs
        }
        return null
    }

    /** Brings a clip's times back inside its source. Used on every edit and when a file is loaded. */
    fun sanitize(clip: Clip): Clip {
        val source = clip.sourceDurationMs.coerceAtLeast(MIN_CLIP_MS)
        val start = clip.startMs.coerceIn(0, source - MIN_CLIP_MS)
        val end = clip.endMs.coerceIn(start + MIN_CLIP_MS, source)
        return if (start == clip.startMs && end == clip.endMs) clip else clip.copy(startMs = start, endMs = end)
    }

    private fun update(project: Project, clipId: String, change: (Clip) -> Clip): Project {
        val index = project.clips.indexOfFirst { it.id == clipId }
        if (index < 0) return project
        val changed = change(project.clips[index])
        if (changed == project.clips[index]) return project
        return project.copy(clips = project.clips.toMutableList().also { it[index] = changed })
    }
}

/**
 * Undo and redo for anything that is replaced as a whole on each edit, such as a [Project].
 * Keeps at most [limit] steps back; older ones are forgotten.
 */
class EditHistory<T>(initial: T, private val limit: Int = 100) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()

    var current: T = initial
        private set

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Records a new state. Pushing the state that is already current does nothing. */
    fun push(state: T) {
        if (state == current) return
        past.addLast(current)
        while (past.size > limit) past.removeFirst()
        future.clear()
        current = state
    }

    /**
     * Swaps the current state for [state] without adding an undo step, for changes that are
     * not meant to be undone one by one (typing a name, for example).
     */
    fun replaceCurrent(state: T) {
        current = state
    }

    /** Steps back and returns the state now current, or null when there is nothing to undo. */
    fun undo(): T? {
        val previous = past.removeLastOrNull() ?: return null
        future.addLast(current)
        current = previous
        return previous
    }

    fun redo(): T? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current)
        current = next
        return next
    }
}
