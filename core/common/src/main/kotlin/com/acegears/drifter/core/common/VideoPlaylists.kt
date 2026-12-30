package com.acegears.drifter.core.common

/**
 * The rules of a video playlist: a named list of videos in an order the user chose. It
 * holds the videos' ids only; a video that is no longer in the library (deleted, hidden, or
 * in a folder left out) stays in the list and is simply not shown until it is back.
 */
object VideoPlaylists {
    const val MAX_NAME = 60

    /** The name as it is kept: without spaces at its ends or runs of them inside; null when nothing is left. */
    fun cleanName(text: String): String? =
        text.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim().ifEmpty { null }

    /**
     * Why [text] cannot be a playlist's name, in words for the screen, or null when it can.
     * [taken] are the names in use; [own] is the name of the playlist being renamed, which
     * does not clash with itself.
     */
    fun nameProblem(text: String, taken: Collection<String>, own: String? = null): String? {
        val name = cleanName(text) ?: return "Give the playlist a name."
        val clash = taken.firstOrNull { it.equals(name, ignoreCase = true) && !it.equals(own, ignoreCase = true) }
        return if (clash != null) "There is already a playlist called $clash." else null
    }

    /** [ids] with [id] at the end; the same list when it is already in it. */
    fun add(ids: List<Long>, id: Long): List<Long> = if (id in ids) ids else ids + id

    /** [ids] without [id]; the same list when it was not in it. */
    fun remove(ids: List<Long>, id: Long): List<Long> = if (id in ids) ids - id else ids

    /** [ids] with [id] moved [by] places (negative is towards the start), stopping at the ends; the same list when nothing moves. */
    fun move(ids: List<Long>, id: Long, by: Int): List<Long> {
        val from = ids.indexOf(id)
        if (from < 0) return ids
        val to = (from + by).coerceIn(0, ids.lastIndex)
        if (to == from) return ids
        val moved = ids.toMutableList()
        moved.add(to, moved.removeAt(from))
        return moved
    }

    /** What [ids] stand for, in their order, leaving out those [byId] does not have. */
    fun <T> inOrder(ids: List<Long>, byId: Map<Long, T>): List<T> = ids.mapNotNull { byId[it] }

    /** "3 videos", and how many of them are not in the library now when some are not. */
    fun summary(total: Int, shown: Int): String {
        val count = when (total) {
            0 -> return "No videos"
            1 -> "1 video"
            else -> "$total videos"
        }
        val missing = total - shown
        return when {
            missing <= 0 -> count
            total == 1 -> "$count, not in the library now"
            else -> "$count, $missing not in the library now"
        }
    }
}
