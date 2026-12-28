package com.acegears.drifter.core.common

/** One lyric line. [timeMs] is -1 for unsynchronised lyrics. */
data class LrcLine(val timeMs: Long, val text: String)

data class Lyrics(
    val lines: List<LrcLine>,
    val synced: Boolean,
    /** The file's `[offset:]` tag in milliseconds; positive shows lines earlier. */
    val offsetMs: Long,
    val tags: Map<String, String>,
) {
    /**
     * Index of the line that should be highlighted at [positionMs], or -1 before the first
     * line and for unsynchronised lyrics. [userOffsetMs] is the listener's own adjustment.
     */
    fun activeIndex(positionMs: Long, userOffsetMs: Long = 0): Int {
        if (!synced || lines.isEmpty()) return -1
        val time = positionMs + offsetMs + userOffsetMs
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= time) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    companion object {
        val EMPTY = Lyrics(emptyList(), synced = false, offsetMs = 0, tags = emptyMap())
    }
}

/**
 * Lenient parser for LRC lyrics (`[mm:ss.xx]text`, several stamps per line, id tags, the
 * `offset` tag, enhanced `<mm:ss.xx>` word stamps) that falls back to plain text when the
 * input has no time stamps. Never throws on bad input.
 */
object LrcParser {
    private val stamp = Regex("^(\\d{1,9}):(\\d{1,2})(?:[.:](\\d{1,3}))?$")
    private val wordStamp = Regex("<\\d{1,9}:\\d{1,2}(?:[.:]\\d{1,3})?>")
    private val idTag = Regex("^\\[([A-Za-z#][A-Za-z0-9_#]*):(.*)]$")

    fun parse(text: String): Lyrics {
        val timed = ArrayList<LrcLine>()
        val plain = ArrayList<String>()
        val tags = LinkedHashMap<String, String>()
        for (raw in text.removePrefix("\uFEFF").split("\r\n", "\n", "\r")) {
            val line = raw.trim()
            val times = ArrayList<Long>()
            var rest = line
            while (rest.startsWith("[")) {
                val close = rest.indexOf(']')
                if (close < 0) break
                val time = parseStamp(rest.substring(1, close)) ?: break
                times += time
                rest = rest.substring(close + 1).trimStart()
            }
            if (times.isNotEmpty()) {
                val words = wordStamp.replace(rest, "").trim()
                times.forEach { timed += LrcLine(it, words) }
                continue
            }
            val tag = idTag.matchEntire(line)
            if (tag != null) {
                tags[tag.groupValues[1].lowercase()] = tag.groupValues[2].trim()
            } else {
                plain += line
            }
        }
        val offset = tags["offset"]?.removePrefix("+")?.trim()?.toLongOrNull() ?: 0L
        if (timed.isNotEmpty()) {
            return Lyrics(timed.sortedBy { it.timeMs }, synced = true, offsetMs = offset, tags = tags)
        }
        val trimmed = plain.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
        return Lyrics(trimmed.map { LrcLine(-1, it) }, synced = false, offsetMs = offset, tags = tags)
    }

    private fun parseStamp(content: String): Long? {
        val match = stamp.matchEntire(content.trim()) ?: return null
        val minutes = match.groupValues[1].toLong()
        val seconds = match.groupValues[2].toLong()
        val fraction = match.groupValues[3]
        val millis = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.toLong()
        }
        return minutes * 60_000 + seconds * 1_000 + millis
    }
}
