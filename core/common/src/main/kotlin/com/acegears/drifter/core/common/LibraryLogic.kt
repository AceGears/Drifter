package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Track

/** The cheap fingerprint used to decide whether a stored track row is stale. */
data class TrackStamp(val id: Long, val dateModifiedSec: Long, val sizeBytes: Long)

data class LibraryDiff(
    val toUpsert: List<Track>,
    val toDeleteIds: List<Long>,
    val unchanged: Int,
)

/** Works out the smallest set of writes that brings the stored library in line with a scan. */
object LibraryDiffer {
    fun diff(existing: Collection<TrackStamp>, scanned: List<Track>): LibraryDiff {
        val known = existing.associateBy { it.id }
        val latest = LinkedHashMap<Long, Track>(scanned.size)
        for (track in scanned) {
            latest.remove(track.id)
            latest[track.id] = track
        }
        val upserts = ArrayList<Track>()
        var unchanged = 0
        for (track in latest.values) {
            val stamp = known[track.id]
            if (stamp != null && stamp.dateModifiedSec == track.dateModifiedSec && stamp.sizeBytes == track.sizeBytes) {
                unchanged++
            } else {
                upserts += track
            }
        }
        val deletes = existing.asSequence().map { it.id }.filter { it !in latest }.toList()
        return LibraryDiff(upserts, deletes, unchanged)
    }
}

/** Decides whether a folder lies inside one of the user's excluded folders. */
object FolderFilter {
    fun isExcluded(folderPath: String, excludedRoots: Collection<String>): Boolean {
        val path = normalize(folderPath)
        if (path.isEmpty()) return false
        return excludedRoots.any { raw ->
            val root = normalize(raw)
            root.isNotEmpty() && (path == root || path.startsWith("$root/"))
        }
    }

    /** Shared storage is case-insensitive, so comparison is too. */
    fun normalize(path: String): String = path.trim().replace('\\', '/').trimEnd('/').lowercase()
}

object SortKeys {
    private val articles = listOf("the ", "an ", "a ")

    /** Lower-cased key that ignores leading punctuation and a leading English article. */
    fun sortKey(text: String): String {
        val base = text.trim().lowercase().dropWhile { !it.isLetterOrDigit() }
        for (article in articles) {
            if (base.startsWith(article) && base.length > article.length) {
                return base.substring(article.length).trimStart()
            }
        }
        return base
    }

    /** Case-insensitive order in which digit runs compare by numeric value ("2" before "10"). */
    val NATURAL: Comparator<String> = Comparator { a, b -> compareNatural(a, b) }

    private fun compareNatural(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val endA = digitRunEnd(a, i)
                val endB = digitRunEnd(b, j)
                val numA = a.substring(i, endA).trimStart('0')
                val numB = b.substring(j, endB).trimStart('0')
                if (numA.length != numB.length) return numA.length - numB.length
                val byDigits = numA.compareTo(numB)
                if (byDigits != 0) return byDigits
                i = endA
                j = endB
            } else {
                val byChar = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (byChar != 0) return byChar
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    private fun digitRunEnd(text: String, start: Int): Int {
        var end = start
        while (end < text.length && text[end].isDigit()) end++
        return end
    }
}

/** Finds tracks that are probably the same recording stored more than once. */
object DuplicateFinder {
    fun find(tracks: List<Track>, toleranceMs: Long = 2_000): List<List<Track>> {
        val groups = ArrayList<List<Track>>()
        tracks.groupBy { key(it) }.values.forEach { sameName ->
            if (sameName.size < 2) return@forEach
            val ordered = sameName.sortedWith(compareBy<Track> { it.durationMs }.thenBy { it.id })
            var cluster = ArrayList<Track>()
            for (track in ordered) {
                if (cluster.isNotEmpty() && track.durationMs - cluster.last().durationMs > toleranceMs) {
                    if (cluster.size > 1) groups += cluster.sortedBy { it.id }
                    cluster = ArrayList()
                }
                cluster += track
            }
            if (cluster.size > 1) groups += cluster.sortedBy { it.id }
        }
        return groups.sortedBy { it.first().id }
    }

    private fun key(track: Track): String {
        val name = track.title.ifBlank { track.fileName }
        return normalize(name) + '\u0000' + normalize(track.artist)
    }

    private fun normalize(text: String): String = text.trim().lowercase().replace(Regex("\\s+"), " ")
}

object TimeFormat {
    /** `m:ss`, or `h:mm:ss` from one hour up. Negative input shows as zero. */
    fun duration(ms: Long): String {
        val totalSeconds = (if (ms < 0) 0 else ms) / 1_000
        val hours = totalSeconds / 3_600
        val minutes = (totalSeconds % 3_600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "$hours:${two(minutes)}:${two(seconds)}"
        } else {
            "$minutes:${two(seconds)}"
        }
    }

    private fun two(value: Long): String = if (value < 10) "0$value" else value.toString()
}
