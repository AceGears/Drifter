package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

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
    FLAC("FLAC (exact, about half of WAV)", "flac", "audio/flac"),

    /** Made by Drifter's own encoder (`Mp3Encoder`): Android has none. */
    MP3("MP3 (plays almost anywhere)", "mp3", "audio/mpeg"),
}

data class AudioExportSettings(
    val bitrateKbps: Int = 192,
    val format: AudioFormat = AudioFormat.M4A,
    val tags: SoundTags = SoundTags(),
    /** Whether a cover picture is kept beside the project, to go into its exported files. The picture itself is not in the project. */
    val cover: Boolean = false,
)

/**
 * The part of a clip's picture that is kept, as fractions of the source picture measured
 * from its top left corner. The crop is taken before the picture is turned or flipped.
 */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    companion object {
        val FULL = CropRect(0f, 0f, 1f, 1f)

        /** The smallest part of a side that a crop may keep. */
        const val MIN_SIDE = 0.1f
    }
}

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
    /** Loudness: 1 is as recorded, 0 silent, up to [ProjectEditor.MAX_VOLUME]. */
    val volume: Float = 1f,
    /** How long the sound takes to rise at the clip's start and to fall at its end, in the clip's own time. */
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
    /** How fast the clip plays: 2 is twice as fast and half as long. */
    val speed: Float = 1f,
    /** Quarter turns clockwise, 0 to 3. */
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val crop: CropRect = CropRect.FULL,
    /** How the picture gets from this clip to the next; after the last clip, how the project ends. */
    val transitionAfter: Transition = Transition.CUT,
    /** Words drawn over this clip's picture. They belong to the clip: they move, are cut and are removed with it. */
    val texts: List<ClipText> = emptyList(),
) {
    /** How much of the source is used. */
    val sourceSpanMs: Long get() = endMs - startMs

    /** How long the clip lasts on the timeline, which its speed decides. */
    val durationMs: Long
        get() = if (speed == 1f) sourceSpanMs else max(1L, (sourceSpanMs / speed.toDouble()).roundToLong())
}

/** What a clip's sound settings do to its loudness. */
object ClipSound {
    /**
     * The factor the sound is multiplied by [intoClipMs] after the clip starts on the
     * timeline: its volume, lowered in a straight line through the fades. Nothing outside it.
     */
    fun gainAt(clip: Clip, intoClipMs: Long): Float = gainAtUs(clip, intoClipMs * 1000)

    /** The same, to the microsecond: fine enough that a fade moves with every sample. */
    fun gainAtUs(clip: Clip, intoClipUs: Long): Float {
        val length = clip.durationMs * 1000
        if (clip.muted || intoClipUs < 0 || intoClipUs > length) return 0f
        var gain = clip.volume
        val fadeIn = clip.fadeInMs * 1000
        val fadeOut = clip.fadeOutMs * 1000
        if (fadeIn > 0 && intoClipUs < fadeIn) gain *= intoClipUs.toFloat() / fadeIn
        if (fadeOut > 0 && intoClipUs > length - fadeOut) gain *= (length - intoClipUs).toFloat() / fadeOut
        return gain
    }

    /** True when the sound is exactly the source's, so that it need not be processed. */
    fun isUntouched(clip: Clip): Boolean = !clip.muted && clip.volume == 1f && clip.fadeInMs == 0L && clip.fadeOutMs == 0L
}

/**
 * A crop as a renderer wants it: edges measured from the middle of the picture, where -1 is
 * the left or bottom edge and 1 the right or top.
 */
data class CropEdges(val left: Float, val right: Float, val bottom: Float, val top: Float)

/**
 * What a clip's crop, turn and flips do to its picture. The order is fixed: the crop is
 * taken from the picture as it is in the file, then that is flipped, then turned.
 */
object ClipLook {
    fun cropEdges(crop: CropRect): CropEdges =
        CropEdges(left = crop.left * 2 - 1, right = crop.right * 2 - 1, bottom = 1 - crop.bottom * 2, top = 1 - crop.top * 2)

    /** The clip's turn as degrees anticlockwise, which is how renderers count. */
    fun counterClockwiseDegrees(clip: Clip): Float = ((4 - clip.quarterTurns % 4) % 4) * 90f

    /** The size of the picture as it is shown: cropped, then turned. Null when the source's size is not known. */
    fun shownSize(clip: Clip): FrameSize? {
        if (clip.width <= 0 || clip.height <= 0) return null
        val width = max(1, (clip.width * clip.crop.width).roundToInt())
        val height = max(1, (clip.height * clip.crop.height).roundToInt())
        return if (clip.quarterTurns % 2 == 0) FrameSize(width, height) else FrameSize(height, width)
    }

    /**
     * The clip's crop as it lies on the picture the user sees (flipped and turned): the part
     * kept, as fractions of that picture before cropping.
     */
    fun cropAsSeen(clip: Clip): CropRect = toSeen(clip.crop, clip)

    /** The crop to store for a clip so that [seen], measured on the picture as shown, is what is kept. */
    fun cropInFile(seen: CropRect, clip: Clip): CropRect {
        var rect = seen
        // Back through the turn, anticlockwise: a point (x, y) came from (y, 1 - x).
        repeat(clip.quarterTurns % 4) { rect = rect(rect.top, 1 - rect.right, rect.bottom, 1 - rect.left) }
        return flipped(rect, clip)
    }

    private fun toSeen(crop: CropRect, clip: Clip): CropRect {
        var rect = flipped(crop, clip)
        // One quarter turn clockwise takes a point (x, y) to (1 - y, x).
        repeat(clip.quarterTurns % 4) { rect = rect(1 - rect.bottom, rect.left, 1 - rect.top, rect.right) }
        return rect
    }

    private fun flipped(crop: CropRect, clip: Clip): CropRect = rect(
        if (clip.flipHorizontal) 1 - crop.right else crop.left,
        if (clip.flipVertical) 1 - crop.bottom else crop.top,
        if (clip.flipHorizontal) 1 - crop.left else crop.right,
        if (clip.flipVertical) 1 - crop.top else crop.bottom,
    )

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = CropRect(left, top, right, bottom)

    /** What has been done to a clip, in a few words for a list; empty for a clip as it is in its file. */
    fun summary(clip: Clip): String {
        val parts = ArrayList<String>()
        if (clip.speed != 1f) parts += "${number(clip.speed)}× speed"
        if (clip.volume != 1f) parts += "volume ${(clip.volume * 100).roundToInt()} %"
        if (clip.fadeInMs > 0 || clip.fadeOutMs > 0) parts += "fades"
        if (clip.quarterTurns != 0) parts += "turned"
        if (clip.flipHorizontal || clip.flipVertical) parts += "mirrored"
        if (clip.crop != CropRect.FULL) parts += "cropped"
        if (clip.texts.isNotEmpty()) parts += if (clip.texts.size == 1) "1 text" else "${clip.texts.size} texts"
        when (clip.transitionAfter.kind) {
            TransitionKind.CUT -> Unit
            TransitionKind.FADE_BLACK -> parts += "then fades through black"
            TransitionKind.FADE_WHITE -> parts += "then fades through white"
        }
        return parts.joinToString(" · ")
    }

    /** 2, 1.5 or 0.25: a factor without needless zeros. */
    fun number(value: Float): String {
        val hundredths = (value * 100).roundToInt()
        return when {
            hundredths % 100 == 0 -> (hundredths / 100).toString()
            hundredths % 10 == 0 -> "${hundredths / 100}.${hundredths % 100 / 10}"
            else -> "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
        }
    }

    /** True when the picture is exactly the source's. */
    fun isUntouched(clip: Clip): Boolean =
        clip.quarterTurns == 0 && !clip.flipHorizontal && !clip.flipVertical && clip.crop == CropRect.FULL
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
    val durationMs: Long get() = audioEdit?.outputDurationMs ?: clips.sumOf { it.durationMs }

    val isExportable: Boolean
        get() = if (audioEdit != null) {
            clips.isNotEmpty() && audioEdit.frames > 0
        } else {
            clips.isNotEmpty() && clips.all { it.sourceSpanMs >= ProjectEditor.MIN_CLIP_MS }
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
    const val MAX_VOLUME = 2f
    const val MIN_SPEED = 0.25f
    const val MAX_SPEED = 4f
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
        update(project, clipId) { clip ->
            val timed = sanitize(clip.copy(startMs = startMs, endMs = endMs, texts = emptyList()))
            // A text stays over the picture it was put on: when the clip's start moves, its times move the other way.
            val shift = ((timed.startMs - clip.startMs) / clip.speed.toDouble()).roundToLong()
            sanitize(timed.copy(texts = clip.texts.map { it.copy(fromMs = it.fromMs - shift, toMs = it.toMs - shift) }))
        }

    fun setMuted(project: Project, clipId: String, muted: Boolean): Project =
        update(project, clipId) { it.copy(muted = muted) }

    /** Sets a clip's loudness, held between silent and [MAX_VOLUME]. */
    fun setVolume(project: Project, clipId: String, volume: Float): Project =
        if (volume.isNaN()) project else update(project, clipId) { sanitize(it.copy(volume = volume)) }

    /**
     * Sets how long a clip's sound rises at its start and falls at its end. The two never
     * overlap: the fade in is kept and the fade out gets what is left of the clip.
     */
    fun setFades(project: Project, clipId: String, fadeInMs: Long, fadeOutMs: Long): Project =
        update(project, clipId) { sanitize(it.copy(fadeInMs = fadeInMs, fadeOutMs = fadeOutMs)) }

    /** Sets how fast a clip plays, between [MIN_SPEED] and [MAX_SPEED]. Its fades are refitted to its new length. */
    fun setSpeed(project: Project, clipId: String, speed: Float): Project =
        if (speed.isNaN()) {
            project
        } else {
            update(project, clipId) { clip ->
                val before = clip.durationMs
                val sped = sanitize(clip.copy(speed = speed, texts = emptyList()))
                val after = sped.durationMs
                // A text keeps to the same part of the clip, which is now shorter or longer.
                sanitize(sped.copy(texts = clip.texts.map { it.copy(fromMs = it.fromMs * after / before, toMs = it.toMs.coerceAtMost(before) * after / before) }))
            }
        }

    /** Turns a clip's picture by [quarterTurns] quarter turns clockwise (negative for the other way). */
    fun rotate(project: Project, clipId: String, quarterTurns: Int): Project =
        update(project, clipId) { sanitize(it.copy(quarterTurns = it.quarterTurns + quarterTurns % 4)) }

    fun setFlip(project: Project, clipId: String, horizontal: Boolean, vertical: Boolean): Project =
        update(project, clipId) { it.copy(flipHorizontal = horizontal, flipVertical = vertical) }

    /**
     * Mirrors the picture as it is seen: left to right ([horizontal]) or top to bottom.
     * Flips are stored for the picture before its turn, so on a picture lying on its side
     * the other one is changed.
     */
    fun flipAsSeen(project: Project, clipId: String, horizontal: Boolean): Project =
        update(project, clipId) {
            val inFileHorizontal = horizontal == (it.quarterTurns % 2 == 0)
            if (inFileHorizontal) it.copy(flipHorizontal = !it.flipHorizontal) else it.copy(flipVertical = !it.flipVertical)
        }

    /** Sets the part of the picture that is kept, held inside the picture and no smaller than [CropRect.MIN_SIDE]. */
    fun setCrop(project: Project, clipId: String, crop: CropRect): Project =
        update(project, clipId) { sanitize(it.copy(crop = crop)) }

    /** Sets the crop from [seen], the part to keep measured on the picture as it is shown (flipped and turned). */
    fun setCropAsSeen(project: Project, clipId: String, seen: CropRect): Project =
        update(project, clipId) { sanitize(it.copy(crop = ClipLook.cropInFile(sanitize(seen), it))) }

    /**
     * Sets how the picture gets from a clip to the one after it (or, after the last clip, how
     * the project ends). The transition belongs to the clip and moves with it.
     */
    fun setTransitionAfter(project: Project, clipId: String, kind: TransitionKind, durationMs: Long): Project =
        update(project, clipId) { it.copy(transitionAfter = sanitize(Transition(kind, durationMs))) }

    /** Puts new words on a clip, shown for the whole of it until changed. Nothing happens for empty words or a full clip. */
    fun addText(project: Project, clipId: String, textId: String, words: String): Project =
        if (words.isBlank()) {
            project
        } else {
            update(project, clipId) {
                if (it.texts.size >= ClipText.MAX_PER_CLIP) it else sanitize(it.copy(texts = it.texts + ClipText(id = textId, words = words)))
            }
        }

    /** Changes one text of a clip. A change that would empty its words is not made; removing is [removeText]. */
    fun changeText(project: Project, clipId: String, textId: String, change: (ClipText) -> ClipText): Project =
        update(project, clipId) { clip ->
            val index = clip.texts.indexOfFirst { it.id == textId }
            val changed = if (index < 0) null else change(clip.texts[index]).copy(id = textId)
            if (changed == null || changed.words.isBlank()) {
                clip
            } else {
                sanitize(clip.copy(texts = clip.texts.toMutableList().also { it[index] = changed }))
            }
        }

    fun removeText(project: Project, clipId: String, textId: String): Project =
        update(project, clipId) { clip -> clip.copy(texts = clip.texts.filterNot { it.id == textId }) }

    /** Puts a clip's picture back as it is in the file: no crop, turn or flip. Sound and speed are kept. */
    fun resetLook(project: Project, clipId: String): Project =
        update(project, clipId) { it.copy(quarterTurns = 0, flipHorizontal = false, flipVertical = false, crop = CropRect.FULL) }

    /** Cuts a clip in two at [atSourceMs], a time in its source. Nothing changes unless the cut is inside the clip. */
    fun splitClip(project: Project, clipId: String, atSourceMs: Long, newId: String): Project {
        val index = project.clips.indexOfFirst { it.id == clipId }
        if (index < 0) return project
        val clip = project.clips[index]
        if (atSourceMs < clip.startMs + MIN_CLIP_MS || atSourceMs > clip.endMs - MIN_CLIP_MS) return project
        val clips = project.clips.toMutableList()
        // A fade belongs to an end of the clip, so none is left at the cut.
        // A text goes with the piece it starts in, and ends at the cut if it ran past it.
        val cutAt = ((atSourceMs - clip.startMs) / clip.speed.toDouble()).roundToLong()
        val (inFirst, inSecond) = clip.texts.partition { it.fromMs < cutAt }
        // The new join is a straight cut; the clip's transition stays at its end, with the second piece.
        clips[index] = sanitize(
            clip.copy(endMs = atSourceMs, fadeOutMs = 0, transitionAfter = Transition.CUT, texts = inFirst.map { it.copy(toMs = it.toMs.coerceAtMost(cutAt)) }),
        )
        clips.add(
            index + 1,
            sanitize(clip.copy(id = newId, startMs = atSourceMs, fadeInMs = 0, texts = inSecond.map { it.copy(fromMs = it.fromMs - cutAt, toMs = it.toMs - cutAt) })),
        )
        return project.copy(clips = clips)
    }

    /** Which clip is at [timelineMs], and where in its source; null outside the project. */
    fun locate(project: Project, timelineMs: Long): ClipPosition? {
        if (timelineMs < 0) return null
        var clipStart = 0L
        project.clips.forEachIndexed { index, clip ->
            if (timelineMs < clipStart + clip.durationMs) {
                val into = timelineMs - clipStart
                val inSource = if (clip.speed == 1f) into else (into * clip.speed.toDouble()).toLong()
                return ClipPosition(index, (clip.startMs + inSource).coerceAtMost(clip.endMs))
            }
            clipStart += clip.durationMs
        }
        return null
    }

    /**
     * Brings a clip's times back inside its source and every setting back inside its range.
     * Used on every edit and when a file is loaded.
     */
    fun sanitize(clip: Clip): Clip {
        val source = clip.sourceDurationMs.coerceAtLeast(MIN_CLIP_MS)
        val start = clip.startMs.coerceIn(0, source - MIN_CLIP_MS)
        val end = clip.endMs.coerceIn(start + MIN_CLIP_MS, source)
        val speed = if (clip.speed.isNaN()) 1f else clip.speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val timed = clip.copy(startMs = start, endMs = end, speed = speed)
        val length = timed.durationMs
        val fadeIn = clip.fadeInMs.coerceIn(0, length)
        val repaired = timed.copy(
            volume = if (clip.volume.isNaN()) 1f else clip.volume.coerceIn(0f, MAX_VOLUME),
            fadeInMs = fadeIn,
            fadeOutMs = clip.fadeOutMs.coerceIn(0, length - fadeIn),
            quarterTurns = ((clip.quarterTurns % 4) + 4) % 4,
            crop = sanitize(clip.crop),
            transitionAfter = sanitize(clip.transitionAfter),
            texts = clip.texts.filter { it.words.isNotBlank() }.take(ClipText.MAX_PER_CLIP).map { ClipTexts.sanitize(it, length) },
        )
        return if (repaired == clip) clip else repaired
    }

    /** A cut has no length; any other transition lasts between [Transition.MIN_MS] and [Transition.MAX_MS]. */
    fun sanitize(transition: Transition): Transition = when {
        transition.kind == TransitionKind.CUT -> Transition.CUT
        transition.durationMs in Transition.MIN_MS..Transition.MAX_MS -> transition
        else -> transition.copy(durationMs = transition.durationMs.coerceIn(Transition.MIN_MS, Transition.MAX_MS))
    }

    /** Holds a crop inside the picture; one that is too small is widened, moving in from an edge if it must. */
    fun sanitize(crop: CropRect): CropRect {
        fun side(from: Float, to: Float): Pair<Float, Float> {
            if (from.isNaN() || to.isNaN()) return 0f to 1f
            var low = from.coerceIn(0f, 1f)
            var high = to.coerceIn(0f, 1f)
            if (high - low < CropRect.MIN_SIDE) {
                high = low + CropRect.MIN_SIDE
                if (high > 1f) {
                    high = 1f
                    low = 1f - CropRect.MIN_SIDE
                }
            }
            return low to high
        }
        val (left, right) = side(crop.left, crop.right)
        val (top, bottom) = side(crop.top, crop.bottom)
        return if (left == crop.left && right == crop.right && top == crop.top && bottom == crop.bottom) crop else CropRect(left, top, right, bottom)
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
