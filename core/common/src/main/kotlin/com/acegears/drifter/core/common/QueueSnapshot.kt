package com.acegears.drifter.core.common

/**
 * What is needed to put the play queue back after the process is killed: the track ids in
 * queue order, which one was current, and how far into it playback was.
 */
data class QueueSnapshot(val ids: List<Long>, val index: Int, val positionMs: Long) {

    fun encode(): String = "$VERSION;$index;$positionMs;${ids.joinToString(",")}"

    /**
     * Drops tracks that no longer exist. The current track keeps its position if it survives;
     * otherwise the queue points at the next surviving track from its start. Returns null when
     * nothing is left.
     */
    fun retaining(existingIds: Set<Long>): QueueSnapshot? {
        val kept = ArrayList<Long>(ids.size)
        var keptBeforeCurrent = 0
        var currentSurvives = false
        ids.forEachIndexed { position, id ->
            if (id in existingIds) {
                if (position < index) keptBeforeCurrent++
                if (position == index) currentSurvives = true
                kept += id
            }
        }
        if (kept.isEmpty()) return null
        return if (currentSurvives) {
            QueueSnapshot(kept, keptBeforeCurrent, positionMs)
        } else {
            QueueSnapshot(kept, keptBeforeCurrent.coerceAtMost(kept.lastIndex), 0)
        }
    }

    companion object {
        private const val VERSION = "v1"

        /** Returns null for anything that is not a usable snapshot. */
        fun decode(text: String): QueueSnapshot? {
            val parts = text.split(';', limit = 4)
            if (parts.size != 4 || parts[0] != VERSION) return null
            val index = parts[1].trim().toIntOrNull() ?: return null
            val position = parts[2].trim().toLongOrNull() ?: return null
            val ids = parts[3].split(',').mapNotNull { it.trim().toLongOrNull() }
            if (ids.isEmpty()) return null
            return QueueSnapshot(ids, index.coerceIn(0, ids.lastIndex), position.coerceAtLeast(0))
        }
    }
}
