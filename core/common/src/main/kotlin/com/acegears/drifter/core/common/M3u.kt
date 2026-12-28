package com.acegears.drifter.core.common

data class M3uEntry(val location: String, val durationSec: Int?, val title: String?)

/** Lenient reader and writer for M3U / M3U8 playlists. Never throws on bad input. */
object M3u {
    private const val EXTINF = "#EXTINF:"
    private val windowsDrive = Regex("^[A-Za-z]:/.*")

    fun parse(text: String): List<M3uEntry> {
        val entries = ArrayList<M3uEntry>()
        var pendingDuration: Int? = null
        var pendingTitle: String? = null
        for (raw in text.removePrefix("\uFEFF").split("\r\n", "\n", "\r")) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith(EXTINF, ignoreCase = true) -> {
                    val info = line.substring(EXTINF.length)
                    val comma = info.indexOf(',')
                    val head = if (comma >= 0) info.substring(0, comma) else info
                    pendingDuration = head.trim().takeWhile { !it.isWhitespace() }.toIntOrNull()?.takeIf { it >= 0 }
                    pendingTitle = if (comma >= 0) info.substring(comma + 1).trim().ifEmpty { null } else null
                }
                line.startsWith("#") -> Unit
                else -> {
                    entries += M3uEntry(line, pendingDuration, pendingTitle)
                    pendingDuration = null
                    pendingTitle = null
                }
            }
        }
        return entries
    }

    fun write(entries: List<M3uEntry>): String = buildString {
        append("#EXTM3U\n")
        for (entry in entries) {
            if (entry.durationSec != null || entry.title != null) {
                append(EXTINF).append(entry.durationSec ?: -1).append(',').append(entry.title.orEmpty()).append('\n')
            }
            append(entry.location).append('\n')
        }
    }

    /**
     * Turns a playlist line into an absolute path where that is possible. Relative paths are
     * resolved against [baseDir]; `file://` URLs become paths; other URLs and Windows drive
     * paths are returned unchanged apart from slash direction.
     */
    fun resolve(baseDir: String, location: String): String {
        val trimmed = location.trim()
        if (trimmed.startsWith("file://", ignoreCase = true)) {
            return normalize(percentDecode(trimmed.substring("file://".length)))
        }
        if (trimmed.contains("://")) return trimmed
        val slashed = trimmed.replace('\\', '/')
        return when {
            windowsDrive.matches(slashed) -> slashed
            slashed.startsWith("/") -> normalize(slashed)
            else -> normalize(baseDir.replace('\\', '/').trimEnd('/') + "/" + slashed)
        }
    }

    private fun normalize(path: String): String {
        val parts = ArrayList<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts += segment
            }
        }
        return "/" + parts.joinToString("/")
    }

    private fun percentDecode(text: String): String {
        if ('%' !in text) return text
        val bytes = ArrayList<Byte>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val hex = if (c == '%' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                bytes += hex.toByte()
                i += 3
            } else {
                c.toString().toByteArray(Charsets.UTF_8).forEach { bytes += it }
                i++
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
