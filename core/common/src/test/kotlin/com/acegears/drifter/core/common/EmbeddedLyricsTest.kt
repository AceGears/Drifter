package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmbeddedLyricsTest {
    private fun frame(encoding: Int, descriptor: ByteArray, text: ByteArray): ByteArray =
        byteArrayOf(encoding.toByte()) + "eng".toByteArray(Charsets.ISO_8859_1) + descriptor + text

    @Test fun latin1WithEmptyDescriptor() {
        val bytes = frame(0, byteArrayOf(0), "Olá\nline two".toByteArray(Charsets.ISO_8859_1))
        assertEquals("Olá\nline two", EmbeddedLyrics.parseUslt(bytes))
    }

    @Test fun utf8WithDescriptorAndTrailingNull() {
        val bytes = frame(3, "desc".toByteArray() + 0, "[00:01.00]日本語".toByteArray() + 0)
        assertEquals("[00:01.00]日本語", EmbeddedLyrics.parseUslt(bytes))
    }

    @Test fun utf16WithByteOrderMarks() {
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val descriptor = bom + "d".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0)
        val text = bom + "Łyrics ♪".toByteArray(Charsets.UTF_16LE)
        assertEquals("Łyrics ♪", EmbeddedLyrics.parseUslt(frame(1, descriptor, text)))
    }

    @Test fun utf16BigEndianWithoutMark() {
        val text = "big endian".toByteArray(Charsets.UTF_16BE)
        assertEquals("big endian", EmbeddedLyrics.parseUslt(frame(2, byteArrayOf(0, 0), text)))
    }

    @Test fun brokenOrEmptyFramesGiveNull() {
        assertNull(EmbeddedLyrics.parseUslt(byteArrayOf()))
        assertNull(EmbeddedLyrics.parseUslt(byteArrayOf(0, 'e'.code.toByte(), 'n'.code.toByte())))
        assertNull(EmbeddedLyrics.parseUslt(frame(0, "no terminator".toByteArray(), byteArrayOf())))
        assertNull(EmbeddedLyrics.parseUslt(frame(0, byteArrayOf(0), "   \n ".toByteArray())))
        assertNull(EmbeddedLyrics.parseUslt(frame(9, byteArrayOf(0), "x".toByteArray())))
    }
}
