package com.acegears.drifter.core.common

import kotlin.math.abs

/**
 * A place in a track that the listener asked to keep, with a name if one was given. It is
 * the listener's own (kept by the track's id, like favourites); the music file is not
 * touched.
 */
data class Bookmark(val id: Long, val trackId: Long, val positionMs: Long, val label: String, val createdAtMs: Long)

object Bookmarks {
    const val LABEL_MAX = 60
    const val MAX_PER_TRACK = 50

    /** Two bookmarks nearer than this are the same place to a listener. */
    private const val SAME_PLACE_MS = 1_000L

    /** A name as it is kept: without line breaks or runs of spaces, no longer than [LABEL_MAX]. */
    fun tidyLabel(typed: String): String = typed.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(LABEL_MAX).trim()

    /** The place kept for [positionMs] in a track [durationMs] long; a length that is not known (0 or less) limits nothing. */
    fun place(positionMs: Long, durationMs: Long): Long {
        val from = positionMs.coerceAtLeast(0)
        return if (durationMs > 0) from.coerceAtMost(durationMs) else from
    }

    /** What a bookmark is called on screen: its name, or its place. */
    fun title(bookmark: Bookmark): String = bookmark.label.ifEmpty { "At ${TimeFormat.duration(bookmark.positionMs)}" }

    /** What a screen reader is told: the name and the place. */
    fun spoken(bookmark: Bookmark): String {
        val place = TimeFormat.duration(bookmark.positionMs)
        return if (bookmark.label.isEmpty()) "Bookmark at $place" else "${bookmark.label}, at $place"
    }

    /** In the track's order; at one place the older first. */
    fun ordered(bookmarks: List<Bookmark>): List<Bookmark> = bookmarks.sortedWith(compareBy({ it.positionMs }, { it.createdAtMs }, { it.id }))

    /** Why a bookmark cannot be added at [positionMs] to a track that has [existing], in words; null when it can. */
    fun refusal(existing: List<Bookmark>, positionMs: Long): String? {
        existing.firstOrNull { abs(it.positionMs - positionMs) < SAME_PLACE_MS }?.let { return "There is already a bookmark here: ${title(it)}." }
        if (existing.size >= MAX_PER_TRACK) return "A track can have $MAX_PER_TRACK bookmarks. Remove one to add another."
        return null
    }
}
