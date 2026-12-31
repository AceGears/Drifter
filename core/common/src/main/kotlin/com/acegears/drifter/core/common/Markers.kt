package com.acegears.drifter.core.common

/**
 * A named place in an edited sound, in frames of the edited sound. A marker belongs to the
 * sound that begins at it: it moves when something before it is cut away or put in, and
 * goes when that sound itself is cut away. One at the very end marks the end.
 */
data class AudioMarker(val frame: Long, val label: String)

/** The rules markers follow; `AudioEditor` applies them with each change of an edit's length. */
object Markers {
    const val LABEL_MAX = 40
    const val MAX = 100

    /** A name as it is kept: without line breaks or runs of spaces, no longer than [LABEL_MAX]. */
    fun tidyLabel(typed: String): String = typed.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(LABEL_MAX).trim()

    /** Markers as an edit [frames] long keeps them: inside the sound, in its order, one to a place, [MAX] at most. */
    fun tidy(markers: List<AudioMarker>, frames: Long): List<AudioMarker> =
        markers.map { it.copy(frame = it.frame.coerceIn(0, frames.coerceAtLeast(0))) }.sortedBy { it.frame }.distinctBy { it.frame }.take(MAX)

    /** Why a marker cannot be added at [frame], in words; null when it can. */
    fun refusal(edit: AudioEdit, frame: Long): String? {
        val place = frame.coerceIn(0, edit.frames)
        edit.markers.firstOrNull { it.frame == place }?.let { return "There is already a marker here: ${title(it, edit.sampleRate)}." }
        if (edit.markers.size >= MAX) return "A sound can have $MAX markers. Remove one to add another."
        return null
    }

    /** After the frames from [from] up to [to] were cut away: their markers are gone, later ones have moved up. */
    fun afterDelete(markers: List<AudioMarker>, from: Long, to: Long): List<AudioMarker> =
        markers.mapNotNull { marker ->
            when {
                marker.frame < from -> marker
                marker.frame < to -> null
                else -> marker.copy(frame = marker.frame - (to - from))
            }
        }

    /** After [frames] frames were put in at [at]: the markers from there on have moved with their sound. */
    fun afterInsert(markers: List<AudioMarker>, at: Long, frames: Long): List<AudioMarker> =
        markers.map { if (it.frame >= at) it.copy(frame = it.frame + frames) else it }

    /** After the stretch from [from] to [to] was turned round: the markers inside are mirrored; one at its start stays. */
    fun afterReverse(markers: List<AudioMarker>, from: Long, to: Long): List<AudioMarker> =
        markers.map { if (it.frame > from && it.frame < to) it.copy(frame = from + to - it.frame) else it }

    /** The nearest marker before [frame], or null. */
    fun before(markers: List<AudioMarker>, frame: Long): AudioMarker? = markers.filter { it.frame < frame }.maxByOrNull { it.frame }

    /** The nearest marker after [frame], or null. */
    fun after(markers: List<AudioMarker>, frame: Long): AudioMarker? = markers.filter { it.frame > frame }.minByOrNull { it.frame }

    /** What a marker is called on screen: its name, or its place. */
    fun title(marker: AudioMarker, sampleRate: Int): String = marker.label.ifEmpty { "At ${place(marker.frame, sampleRate)}" }

    /** What a screen reader is told: the name and the place. */
    fun spoken(marker: AudioMarker, sampleRate: Int): String {
        val place = place(marker.frame, sampleRate)
        return if (marker.label.isEmpty()) "Marker at $place" else "${marker.label}, at $place"
    }

    /** "1:05.3": minutes, seconds and tenths, as the editor says a place. */
    fun place(frame: Long, sampleRate: Int): String {
        val tenths = if (sampleRate <= 0) 0 else frame.coerceAtLeast(0) * 10 / sampleRate
        return "${TimeFormat.duration(tenths * 100)}.${tenths % 10}"
    }
}
