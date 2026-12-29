package com.acegears.drifter.core.common

import java.nio.charset.Charset

/** Reads lyrics stored inside audio files. */
object EmbeddedLyrics {

    /**
     * Decodes the body of an ID3v2 `USLT` (unsynchronised lyrics) frame: one encoding byte,
     * a three-letter language, a terminated description, then the text. Returns null when
     * the frame is malformed or holds no text.
     */
    fun parseUslt(body: ByteArray): String? {
        if (body.size < HEADER_SIZE + 1) return null
        val charset: Charset
        val wide: Boolean
        when (body[0].toInt()) {
            0 -> { charset = Charsets.ISO_8859_1; wide = false }
            1 -> { charset = Charsets.UTF_16; wide = true }
            2 -> { charset = Charsets.UTF_16BE; wide = true }
            3 -> { charset = Charsets.UTF_8; wide = false }
            else -> return null
        }
        val textStart = endOfDescription(body, wide) ?: return null
        val text = String(body, textStart, body.size - textStart, charset).trim { it == '\u0000' || it.isWhitespace() }
        return text.ifEmpty { null }
    }

    /** Index just past the description's terminator, or null if there is none. */
    private fun endOfDescription(body: ByteArray, wide: Boolean): Int? {
        var index = HEADER_SIZE
        if (wide) {
            while (index + 1 < body.size) {
                if (body[index].toInt() == 0 && body[index + 1].toInt() == 0) return index + 2
                index += 2
            }
        } else {
            while (index < body.size) {
                if (body[index].toInt() == 0) return index + 1
                index++
            }
        }
        return null
    }

    private const val HEADER_SIZE = 4
}
