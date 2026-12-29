package com.acegears.drifter.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlacTest {
    /** The start of a FLAC file as an encoder that does not know the length writes it: 44.1 kHz, stereo, 16 bits, no total. */
    private fun header(): ByteArray {
        val bytes = ByteArray(42)
        "fLaC".forEachIndexed { index, letter -> bytes[index] = letter.code.toByte() }
        bytes[4] = 0x80.toByte() // the last metadata block, of kind 0: the stream's description
        bytes[7] = 34
        // Block sizes of 4096.
        bytes[8] = 0x10
        bytes[10] = 0x10
        // 44100 Hz in twenty bits, then channels - 1 in three, then bits per sample - 1 in five.
        bytes[18] = 0x0A
        bytes[19] = 0xC4.toByte()
        bytes[20] = 0x42
        bytes[21] = 0xF0.toByte()
        return bytes
    }

    @Test fun theDescriptionIsRead() {
        val info = Flac.describe(header())
        assertEquals(FlacInfo(sampleRate = 44_100, channels = 2, bitsPerSample = 16, totalFrames = 0), info)
    }

    @Test fun theLengthIsWrittenInWithoutDisturbingItsNeighbours() {
        val bytes = header()
        assertTrue(Flac.setTotalFrames(bytes, 123_456_789))
        assertEquals(FlacInfo(44_100, 2, 16, 123_456_789), Flac.describe(bytes))
        // Everything outside the length's thirty-six bits is as it was.
        val untouched = header()
        for (index in bytes.indices) if (index !in 21..25) assertEquals("byte $index", untouched[index], bytes[index])
        assertEquals(0xF0.toByte(), (bytes[21].toInt() and 0xF0).toByte())
    }

    @Test fun aLengthLongerThanThirtyTwoBitsFits() {
        val bytes = header()
        val long = (1L shl 35) + 7
        assertTrue(Flac.setTotalFrames(bytes, long))
        assertEquals(long, Flac.describe(bytes)!!.totalFrames)
        // More than the format can say is not written at all.
        assertFalse(Flac.setTotalFrames(header(), 1L shl 36))
        assertFalse(Flac.setTotalFrames(header(), -1))
    }

    @Test fun somethingThatIsNotTheStartOfAFlacFileIsLeftAlone() {
        val notFlac = header().also { it[0] = 'R'.code.toByte() }
        val before = notFlac.copyOf()
        assertFalse(Flac.setTotalFrames(notFlac, 1_000))
        assertArrayEquals(before, notFlac)
        assertNull(Flac.describe(notFlac))
        assertNull(Flac.describe(ByteArray(10)))
        // A first block that is not the stream's description.
        val otherBlock = header().also { it[4] = 0x04 }
        assertFalse(Flac.setTotalFrames(otherBlock, 1_000))
        assertNull(Flac.describe(otherBlock))
    }

    @Test fun aFlacExportIsEstimatedSmallerThanWavAndLargerThanNothing() {
        val edit = AudioEditor.initial(44_100, 2, 44_100L * 60)
        val project = Project(
            id = "p",
            name = "Song",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("s", "content://media/audio/1", "song.mp3", 60_000, 0, 60_000)),
            audioEdit = edit,
        )
        val wav = ExportPlan.estimateBytes(project.copy(audio = AudioExportSettings(format = AudioFormat.WAV)))
        val flac = ExportPlan.estimateBytes(project.copy(audio = AudioExportSettings(format = AudioFormat.FLAC)))
        assertTrue("flac $flac against wav $wav", flac in wav * 4 / 10..wav * 8 / 10)
        assertEquals("flac", AudioFormat.FLAC.extension)
        assertEquals("audio/flac", AudioFormat.FLAC.mimeType)
    }
}
