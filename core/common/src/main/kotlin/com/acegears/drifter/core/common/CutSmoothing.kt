package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Takes the click out of a cut. Where one piece of an edit ends and the next begins, the
 * last few thousandths of a second of the first are crossed over into what the source holds
 * just before the second (just after it, for a piece played backwards; nothing, for silence
 * or the source's own edge), at the second piece's starting loudness. The edit keeps its
 * length, the second piece is untouched, and pieces that continue each other come out
 * exactly as they were, because what precedes the second one is then the first.
 */
internal class CutSmoother(private val edit: AudioEdit, private val source: PcmSource) {
    private val channels = edit.channels
    private val reach = max(1, edit.sampleRate * SMOOTH_MS / 1000)
    private val starts = LongArray(edit.segments.size + 1).also { starts ->
        edit.segments.forEachIndexed { index, segment -> starts[index + 1] = starts[index] + segment.frames }
    }
    private var before = ShortArray(0)
    private val one = ShortArray(channels)

    /** Smooths the joins that fall in the [count] frames from [from] that are already rendered into [out]. */
    fun apply(from: Long, count: Int, out: ShortArray) {
        val to = from + count
        for (index in 1 until edit.segments.size) {
            val join = starts[index]
            val length = min(reach.toLong(), edit.segments[index - 1].frames).toInt()
            val first = max(join - length, from)
            val last = min(join, to)
            if (last <= first) continue
            val next = edit.segments[index]
            val frames = (last - first).toInt()
            leadIn(next, (join - first).toInt(), frames)
            for (i in 0 until frames) {
                // How far the crossing has got at this frame: never quite none, never quite all.
                val back = (join - first).toInt() - i
                val weight = (length - back + 1).toFloat() / (length + 1)
                val target = ((first - from).toInt() + i) * channels
                for (c in 0 until channels) {
                    val mixed = out[target + c] * (1 - weight) + before[i * channels + c] * next.ampStart * weight
                    out[target + c] = mixed.roundToInt().coerceIn(-32768, 32767).toShort()
                }
            }
        }
    }

    /**
     * Fills [before] with [frames] frames of what the source holds leading up to [next]'s first
     * frame, starting [back] frames ahead of it, in the order they would be heard.
     */
    private fun leadIn(next: AudioSegment, back: Int, frames: Int) {
        val samples = frames * channels
        if (before.size < samples) before = ShortArray(samples)
        before.fill(0, 0, samples)
        if (next.silence) return
        for (i in 0 until frames) {
            val distance = back - i
            // Forwards: the frames before its start. Backwards: the frames after its end, nearest last.
            val frame = if (next.reversed) next.sourceEnd - 1 + distance else next.sourceStart - distance
            if (frame < 0 || frame >= edit.sourceFrames) continue
            source.read(frame, 1, one)
            for (c in 0 until channels) before[i * channels + c] = one[c]
        }
    }

    private companion object {
        const val SMOOTH_MS = 5
    }
}
