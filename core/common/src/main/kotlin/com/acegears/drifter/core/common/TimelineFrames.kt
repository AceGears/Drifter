package com.acegears.drifter.core.common

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where the playhead of a video project goes when it is moved by one picture. The pictures
 * are those of the clips' own files: a clip that plays faster shows each for a shorter time
 * on the timeline, a clip that begins inside a frame begins with the rest of that frame,
 * and at a join the next picture is the next clip's first. Times are timeline milliseconds,
 * and a place handed back lies just inside the frame meant, as [FrameStep]'s do.
 */
object TimelineFrames {
    /**
     * The place of the picture after the one at [timelineMs]; in the last picture and at
     * the very end, the last picture's beginning. [rateOf] is a clip's file's frame rate
     * (what does not make sense counts as thirty a second, see [FrameStep.rate]).
     */
    fun forward(project: Project, timelineMs: Long, rateOf: (Clip) -> Float): Long {
        val grid = Grid.at(project, timelineMs, rateOf) ?: return 0
        var next = grid.frame + 1
        // Frames shorter than a millisecond share places: the step is to the first one further on.
        while (next <= grid.last && grid.place(next) <= grid.at) next++
        if (next <= grid.last) return grid.place(next)
        val starts = Timeline.starts(project)
        if (grid.clipIndex < project.clips.lastIndex) return starts[grid.clipIndex + 1]
        return grid.place(grid.last)
    }

    /**
     * The place of the picture before the one at [timelineMs]: across a join the last
     * picture of the clip before, at the project's first picture its start.
     */
    fun back(project: Project, timelineMs: Long, rateOf: (Clip) -> Float): Long {
        val grid = Grid.at(project, timelineMs, rateOf) ?: return 0
        var before = grid.frame - 1
        while (before > grid.first && grid.place(before) >= grid.at) before--
        if (before >= grid.first && grid.place(before) < grid.at) return grid.place(before)
        if (grid.clipIndex == 0) return 0
        val earlier = Grid.of(project, grid.clipIndex - 1, rateOf)
        return earlier.place(earlier.last)
    }

    /** One clip's frames laid on the timeline, and where [at] is among them. */
    private class Grid(
        val clipIndex: Int,
        val clip: Clip,
        val start: Long,
        val rate: Double,
        val at: Long,
    ) {
        private val speed: Double = if (clip.speed.isNaN() || clip.speed <= 0f) 1.0 else clip.speed.toDouble()

        /** The file's frame the clip's used part begins in, and the one its last instant is in. */
        val first: Long = floor(clip.startMs * rate / 1000.0 + EDGE).toLong()
        val last: Long = (ceil(clip.endMs * rate / 1000.0 - EDGE).toLong() - 1).coerceAtLeast(first)

        /** The file's frame shown at [at]. */
        val frame: Long
            get() {
                val inFile = clip.startMs + (at - start) * speed
                return floor(inFile * rate / 1000.0 + EDGE).toLong().coerceIn(first, last)
            }

        /** The timeline time just inside the file's frame [index], kept inside the clip. */
        fun place(index: Long): Long {
            val inClip = ceil((index * 1000.0 / rate - clip.startMs) / speed - 1e-9).toLong()
            return start + inClip.coerceIn(0, (clip.durationMs - 1).coerceAtLeast(0))
        }

        companion object {
            private const val EDGE = 1e-6

            fun of(project: Project, clipIndex: Int, rateOf: (Clip) -> Float, at: Long? = null): Grid {
                val clip = project.clips[clipIndex]
                val start = Timeline.starts(project)[clipIndex]
                return Grid(clipIndex, clip, start, FrameStep.rate(rateOf(clip)).toDouble(), at ?: start)
            }

            /** The clip playing at [timelineMs], which is held inside the project; null for a project without clips. */
            fun at(project: Project, timelineMs: Long, rateOf: (Clip) -> Float): Grid? {
                if (project.clips.isEmpty()) return null
                val at = timelineMs.coerceIn(0, project.durationMs)
                // A join belongs to the clip after it, the very end to the last clip.
                val index = Timeline.starts(project).indexOfLast { it <= at }.coerceAtLeast(0)
                return of(project, index, rateOf, at)
            }
        }
    }
}
