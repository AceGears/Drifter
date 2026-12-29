package com.acegears.drifter.core.common

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** One piece of subtitle text and the time it is on screen. [endMs] is exclusive. */
data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

enum class SubtitleFormat { SRT, VTT, ASS, MICRODVD }

/**
 * Reads subtitle files into plain timed text. Styling inside the files (fonts, colours,
 * positions, karaoke) is dropped: Drifter draws all subtitles in the style the user set.
 */
object SubtitleParser {
    private val timestamp = Regex("""(?:(\d+):)?(\d{1,2}):(\d{1,2})[,.](\d{1,3})""")
    private val angleTag = Regex("<[^>]*>")
    private val braceBlock = Regex("""\{[^}]*\}""")
    private val assDrawing = Regex("""\{[^}]*\\p[1-9]""")
    private val microDvdLine = Regex("""^\{(\d+)\}\{(\d+)\}(.*)$""")
    private val microDvdStart = Regex("""^\uFEFF?\s*\{\d+\}\{\d+\}""")

    /** Works out the format from the file name, then from the content; null when it is not one Drifter reads. */
    fun detect(fileName: String, content: String): SubtitleFormat? {
        val head = content.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "srt" -> return SubtitleFormat.SRT
            "vtt" -> return SubtitleFormat.VTT
            "ass", "ssa" -> return SubtitleFormat.ASS
            // ".sub" is also used for image subtitles, which are not text.
            "sub" -> return if (microDvdStart.containsMatchIn(content)) SubtitleFormat.MICRODVD else null
        }
        return when {
            head.startsWith("WEBVTT") -> SubtitleFormat.VTT
            head.startsWith("[Script Info]") || content.contains("[Events]") -> SubtitleFormat.ASS
            microDvdStart.containsMatchIn(content) -> SubtitleFormat.MICRODVD
            content.contains("-->") -> SubtitleFormat.SRT
            else -> null
        }
    }

    /** Cues sorted by start time. Blocks that cannot be read are skipped, never fatal. */
    fun parse(content: String, format: SubtitleFormat, framesPerSecond: Double = 23.976): List<SubtitleCue> {
        val text = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val cues = when (format) {
            SubtitleFormat.SRT -> parseBlocks(text, decodeEntities = false)
            SubtitleFormat.VTT -> parseBlocks(text, decodeEntities = true)
            SubtitleFormat.ASS -> parseAss(text)
            SubtitleFormat.MICRODVD -> parseMicroDvd(text, framesPerSecond)
        }
        return cues.sortedBy { it.startMs }
    }

    // SRT and WebVTT share a shape: blocks separated by blank lines, one line with "-->".
    private fun parseBlocks(text: String, decodeEntities: Boolean): List<SubtitleCue> {
        val cues = ArrayList<SubtitleCue>()
        for (block in text.split(Regex("\n[ \t]*\n"))) {
            val lines = block.split('\n')
            val timeIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeIndex < 0) continue
            val times = timestamp.findAll(lines[timeIndex]).map(::toMs).toList()
            if (times.size < 2 || times[1] <= times[0]) continue
            var body = lines.drop(timeIndex + 1).joinToString("\n")
            body = braceBlock.replace(angleTag.replace(body, ""), "")
            if (decodeEntities) {
                body = body.replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")
            }
            body = body.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            if (body.isNotEmpty()) cues += SubtitleCue(times[0], times[1], body)
        }
        return cues
    }

    private fun parseAss(text: String): List<SubtitleCue> {
        // The usual field order, used when a file has no Format line in [Events].
        var fieldCount = 10
        var startIndex = 1
        var endIndex = 2
        var textIndex = 9
        var inEvents = false
        val cues = ArrayList<SubtitleCue>()
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue
            if (line.startsWith("Format:")) {
                val fields = line.removePrefix("Format:").split(',').map { it.trim().lowercase() }
                if ("start" in fields && "end" in fields && "text" in fields) {
                    fieldCount = fields.size
                    startIndex = fields.indexOf("start")
                    endIndex = fields.indexOf("end")
                    textIndex = fields.indexOf("text")
                }
                continue
            }
            if (!line.startsWith("Dialogue:")) continue
            val parts = line.removePrefix("Dialogue:").trim().split(",", limit = fieldCount)
            if (parts.size <= maxOf(startIndex, endIndex, textIndex)) continue
            val start = timestamp.find(parts[startIndex])?.let(::toMs) ?: continue
            val end = timestamp.find(parts[endIndex])?.let(::toMs) ?: continue
            val rawText = parts[textIndex]
            // Vector drawings are shapes, not words.
            if (end <= start || assDrawing.containsMatchIn(rawText)) continue
            val body = braceBlock.replace(rawText, "")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            if (body.isNotEmpty()) cues += SubtitleCue(start, end, body)
        }
        return cues
    }

    private fun parseMicroDvd(text: String, framesPerSecond: Double): List<SubtitleCue> {
        var fps = if (framesPerSecond > 0) framesPerSecond else 23.976
        val cues = ArrayList<SubtitleCue>()
        for (raw in text.split('\n')) {
            val match = microDvdLine.find(raw.trim()) ?: continue
            val startFrame = match.groupValues[1].toLong()
            val endFrame = match.groupValues[2].toLong()
            val body = match.groupValues[3]
            // By convention a first line {1}{1}25.000 states the frame rate.
            if (startFrame == 1L && endFrame == 1L) {
                body.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { fps = it }
                continue
            }
            if (endFrame <= startFrame) continue
            val shown = braceBlock.replace(body, "").split('|').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            if (shown.isNotEmpty()) {
                cues += SubtitleCue((startFrame * 1000 / fps).toLong(), (endFrame * 1000 / fps).toLong(), shown)
            }
        }
        return cues
    }

    private fun toMs(match: MatchResult): Long {
        val (hours, minutes, seconds, fraction) = match.destructured
        val millis = fraction.padEnd(3, '0').toLong()
        return ((hours.toLongOrNull() ?: 0) * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000 + millis
    }
}

/** Parsed subtitles, ready to answer "what is on screen now". */
class SubtitleTrack(cues: List<SubtitleCue>) {
    private val cues: List<SubtitleCue> = cues.sortedBy { it.startMs }

    val size: Int get() = cues.size

    /**
     * The cues showing at [positionMs]. A positive [delayMs] shows every cue that much later,
     * a negative one earlier.
     */
    fun activeAt(positionMs: Long, delayMs: Long = 0): List<SubtitleCue> {
        val time = positionMs - delayMs
        // First cue that starts after `time`; everything showing now starts before it.
        var low = 0
        var high = cues.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= time) low = mid + 1 else high = mid
        }
        val active = ArrayList<SubtitleCue>(2)
        var index = low - 1
        var looked = 0
        // Overlapping cues are rare and short; looking back a bounded distance finds them.
        while (index >= 0 && looked < LOOK_BACK) {
            if (cues[index].endMs > time) active += cues[index]
            index--
            looked++
        }
        active.reverse()
        return active
    }

    private companion object {
        const val LOOK_BACK = 40
    }
}

/** Turns the bytes of a subtitle file into text. */
object SubtitleText {
    /** Encodings offered when automatic detection gets a file wrong: label to charset name. */
    val CHARSETS: List<Pair<String, String>> = listOf(
        "UTF-8" to "UTF-8",
        "UTF-16" to "UTF-16",
        "Western European (Windows-1252)" to "windows-1252",
        "Central European (Windows-1250)" to "windows-1250",
        "Cyrillic (Windows-1251)" to "windows-1251",
        "Greek (Windows-1253)" to "windows-1253",
        "Turkish (Windows-1254)" to "windows-1254",
        "Hebrew (Windows-1255)" to "windows-1255",
        "Arabic (Windows-1256)" to "windows-1256",
        "Japanese (Shift_JIS)" to "Shift_JIS",
        "Chinese, simplified (GBK)" to "GBK",
        "Chinese, traditional (Big5)" to "Big5",
        "Korean (EUC-KR)" to "EUC-KR",
    )

    /**
     * With [charsetName] the file is read in that encoding. Without one (or with a name this
     * device does not know) the encoding is guessed: a byte-order mark decides; otherwise
     * UTF-8 if the bytes are valid UTF-8, else Western European.
     */
    fun decode(bytes: ByteArray, charsetName: String? = null): String {
        val chosen = charsetName?.let { name ->
            try {
                if (Charset.isSupported(name)) Charset.forName(name) else null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (chosen != null) return String(bytes, chosen).removePrefix("\uFEFF")
        return when {
            bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> strictUtf8(bytes) ?: String(bytes, fallback())
        }
    }

    private fun strictUtf8(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun fallback(): Charset =
        if (Charset.isSupported("windows-1252")) Charset.forName("windows-1252") else Charsets.ISO_8859_1

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }
}
