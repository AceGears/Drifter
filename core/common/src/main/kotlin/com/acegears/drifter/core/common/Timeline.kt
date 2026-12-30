package com.acegears.drifter.core.common

import kotlin.math.abs

/**
 * Where things are on a video project's timeline. The timeline is the clips played one after
 * another, so a clip starts where the ones before it end. Times are milliseconds.
 */
object Timeline {
    /** The time each clip starts at. */
    fun starts(project: Project): List<Long> {
        var at = 0L
        return project.clips.map { clip -> at.also { at += clip.durationMs } }
    }

    fun startOf(project: Project, clipId: String): Long? {
        val index = project.clips.indexOfFirst { it.id == clipId }
        return if (index < 0) null else starts(project)[index]
    }

    /** The timeline time of [sourceMs] in the clip at [clipIndex], held inside the part that clip uses. */
    fun toTimeline(project: Project, clipIndex: Int, sourceMs: Long): Long {
        val clip = project.clips.getOrNull(clipIndex) ?: return 0
        val inSource = sourceMs.coerceIn(clip.startMs, clip.endMs) - clip.startMs
        val inClip = if (clip.speed == 1f) inSource else (inSource / clip.speed.toDouble()).toLong()
        return starts(project)[clipIndex] + inClip.coerceAtMost(clip.durationMs)
    }

    /** The clip playing at [timelineMs]; the very end belongs to the last clip. -1 for an empty project. */
    fun clipIndexAt(project: Project, timelineMs: Long): Int {
        if (project.clips.isEmpty()) return -1
        return ProjectEditor.locate(project, timelineMs.coerceAtLeast(0))?.clipIndex ?: project.clips.lastIndex
    }

    /** Cuts the clip under [timelineMs] in two. Nothing changes on a join, too near one, or outside the project. */
    fun split(project: Project, timelineMs: Long, newId: String): Project {
        val place = ProjectEditor.locate(project, timelineMs) ?: return project
        return ProjectEditor.splitClip(project, project.clips[place.clipIndex].id, place.sourceMs, newId)
    }

    /** Moves a clip [places] earlier (negative) or later. Nothing changes at either end. */
    fun moveBy(project: Project, clipId: String, places: Int): Project {
        val from = project.clips.indexOfFirst { it.id == clipId }
        if (from < 0) return project
        return ProjectEditor.moveClip(project, clipId, (from + places).coerceIn(0, project.clips.lastIndex))
    }

    /** Adds [clips] after the clip [afterClipId], or at the end when there is no such clip. */
    fun insertAfter(project: Project, afterClipId: String?, clips: List<Clip>): Project {
        if (clips.isEmpty()) return project
        val after = project.clips.indexOfFirst { it.id == afterClipId }
        val at = if (after < 0) project.clips.size else after + 1
        val all = project.clips.toMutableList()
        all.addAll(at, clips.map(ProjectEditor::sanitize))
        return project.copy(clips = all)
    }

    /** [timelineMs], or the start, end or join between clips that is within [withinMs] of it. */
    fun snap(project: Project, timelineMs: Long, withinMs: Long): Long {
        val edges = starts(project) + project.durationMs
        val nearest = edges.minByOrNull { abs(it - timelineMs) } ?: return timelineMs
        return if (abs(nearest - timelineMs) <= withinMs) nearest else timelineMs
    }
}

/**
 * How the timeline is drawn: one block per clip, as wide as the clip is long, but never
 * narrower than a finger can hit. Because of that minimum, time and distance are matched
 * block by block rather than by one scale.
 */
object TimelineLayout {
    fun widths(project: Project, pxPerSecond: Float, minPx: Float): List<Float> =
        project.clips.map { (it.durationMs * pxPerSecond / 1000f).coerceAtLeast(minPx) }

    /** How far along the row [timelineMs] is. */
    fun xOf(project: Project, widths: List<Float>, timelineMs: Long): Float {
        var x = 0f
        var start = 0L
        project.clips.forEachIndexed { index, clip ->
            val width = widths.getOrElse(index) { 0f }
            if (timelineMs < start + clip.durationMs) {
                val into = (timelineMs - start).coerceAtLeast(0)
                return x + if (clip.durationMs > 0) width * into / clip.durationMs else 0f
            }
            x += width
            start += clip.durationMs
        }
        return x
    }

    /**
     * The blocks to draw, [first] to [last], and the width of the row left out [before] and
     * [after] them: what is drawn and what is left out add up to the whole row, so nothing
     * about places and scrolling changes when the rest is not drawn.
     */
    data class InView(val first: Int, val last: Int, val before: Float, val after: Float)

    /**
     * Which blocks lie in the part of the row that is on screen ([scrollPx] to [scrollPx] +
     * [viewportPx]) or within [marginPx] of it. A block that only touches the edge is not in
     * it. A row scrolled past its end still has its last block drawn; an empty row has none.
     */
    fun inView(widths: List<Float>, scrollPx: Float, viewportPx: Float, marginPx: Float): InView {
        if (widths.isEmpty()) return InView(0, -1, 0f, 0f)
        val from = scrollPx - marginPx
        val to = scrollPx + viewportPx + marginPx
        var first = -1
        var last = -1
        var before = 0f
        var left = 0f
        widths.forEachIndexed { index, width ->
            val right = left + width
            if (right > from && left < to) {
                if (first < 0) {
                    first = index
                    before = left
                }
                last = index
            }
            left = right
        }
        if (first < 0) {
            // Nothing is in view: the row is shorter than where it is scrolled to.
            first = widths.lastIndex
            last = widths.lastIndex
            before = left - widths.last()
        }
        var drawn = 0f
        for (index in first..last) drawn += widths[index]
        return InView(first, last, before, (left - before - drawn).coerceAtLeast(0f))
    }

    /** The time at distance [x] along the row. */
    fun timeAt(project: Project, widths: List<Float>, x: Float): Long {
        if (x <= 0f) return 0
        var left = 0f
        var start = 0L
        project.clips.forEachIndexed { index, clip ->
            val width = widths.getOrElse(index) { 0f }
            if (x < left + width && width > 0f) return start + ((x - left) / width * clip.durationMs).toLong()
            left += width
            start += clip.durationMs
        }
        return start
    }
}
