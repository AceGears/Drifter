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

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun anOpeningCanBeWrittenForAnEncoderThatGivesNone() {
        val info = FlacInfo(44_100, 2, 16, 0)
        val made = Flac.header(info, 4_096)
        assertEquals(Flac.HEADER_BYTES + 4, made.size)
        assertEquals("fLaC", String(made, 0, 4, Charsets.US_ASCII))
        // The stream's description, 34 bytes, and not the last block: Android 8.0 knows a FLAC
        // file by exactly these eight bytes, the cleared top bit among them.
        assertArrayEquals(bytes(0, 0, 0, 34), made.copyOfRange(4, 8))
        // The last block is therefore an empty one of padding.
        assertArrayEquals(bytes(0x81, 0, 0, 0), made.copyOfRange(42, 46))
        // Every block of the sound is 4096 frames (the last may be shorter); frame sizes and the check sum are left unknown.
        assertArrayEquals(bytes(0x10, 0x00, 0x10, 0x00, 0, 0, 0, 0, 0, 0), made.copyOfRange(8, 18))
        assertTrue(made.copyOfRange(26, 42).all { it == 0.toByte() })
        assertEquals(info, Flac.describe(made))
        assertTrue(Flac.setTotalFrames(made, 22_050))
        assertEquals(info.copy(totalFrames = 22_050), Flac.describe(made))
        assertEquals(FlacInfo(48_000, 1, 16, 0), Flac.describe(Flac.header(FlacInfo(48_000, 1, 16, 0), 1_152)))
    }

    @Test fun aBareDescriptionIsWrappedIntoAnOpening() {
        val description = Flac.header(FlacInfo(44_100, 2, 16, 0), 4_096).copyOfRange(8, 42)
        assertArrayEquals(Flac.header(FlacInfo(44_100, 2, 16, 0), 4_096), Flac.wrap(description))
        // Anything of another length is not a description.
        assertNull(Flac.wrap(ByteArray(33)))
    }

    @Test fun aFramesBlockSizeIsReadFromItsStart() {
        // Sync, fixed blocks; the block size is the high half of the third byte.
        assertEquals(4_096, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0xC9, 0x18, 0x00, 0x55)))
        assertEquals(1_152, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x39, 0x18, 0x00, 0x55)))
        assertEquals(192, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x19, 0x18, 0x00, 0x55)))
        assertEquals(256, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x89, 0x18, 0x00, 0x55)))
        // Sizes written out after the frame's number, which may itself be several bytes.
        assertEquals(256, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x69, 0x18, 0x00, 0xFF, 0x55)))
        assertEquals(0x1233 + 1, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x79, 0x18, 0x00, 0x12, 0x33, 0x55)))
        assertEquals(100, Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x69, 0x18, 0xC2, 0x80, 99, 0x55)))
        // A frame of blocks that vary in size is still a frame.
        assertEquals(4_096, Flac.frameBlockSize(bytes(0xFF, 0xF9, 0xC9, 0x18, 0x00, 0x55)))
    }

    @Test fun whatIsNotAFrameHasNoBlockSize() {
        assertNull(Flac.frameBlockSize(bytes(0x66, 0x4C, 0x61, 0x43, 0x80, 0)))
        assertNull(Flac.frameBlockSize(bytes(0xFF, 0xF8, 0xC9)))
        // A size the format keeps back, and one that is cut off before it is said.
        assertNull(Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x09, 0x18, 0x00, 0x55)))
        assertNull(Flac.frameBlockSize(bytes(0xFF, 0xF8, 0x79, 0x18, 0x00, 0x12)))
        assertNull(Flac.frameBlockSize(ByteArray(0)))
    }

    @Test fun theCheckSumsAreTheFormatsOwn() {
        // The usual check values for "123456789": CRC-8 (x^8+x^2+x+1) and CRC-16 (x^16+x^15+x^2+1), both from nothing, top bit first.
        val digits = "123456789".toByteArray(Charsets.US_ASCII)
        assertEquals(0xF4, Flac.crc8(digits, digits.size))
        assertEquals(0xFEE8, Flac.crc16(digits, digits.size))
    }

    @Test fun aLastBlockCanBeWrittenAsItIs() {
        // Three frames of stereo, as the 6th block (number 5) of a 44.1 kHz stream.
        val samples = shortArrayOf(1, -1, 256, -256, 32767, -32768)
        val frame = Flac.plainFrame(samples, frames = 3, channels = 2, sampleRate = 44_100, number = 5)
        // Heading: sync, fixed blocks; size written out in 16 bits (7) and 44.1 kHz (9); two channels apart (1), 16 bits (4 << 1).
        assertArrayEquals(bytes(0xFF, 0xF8, 0x79, 0x18, 5, 0x00, 0x02), frame.copyOfRange(0, 7))
        assertEquals(Flac.crc8(frame, 7), frame[7].toInt() and 0xFF)
        assertEquals(3, Flac.frameBlockSize(frame))
        // Each channel: a heading saying "as it is", then its samples, high byte first.
        assertArrayEquals(bytes(0x02, 0x00, 0x01, 0x01, 0x00, 0x7F, 0xFF), frame.copyOfRange(8, 15))
        assertArrayEquals(bytes(0x02, 0xFF, 0xFF, 0xFF, 0x00, 0x80, 0x00), frame.copyOfRange(15, 22))
        // And the check sum of all of it.
        assertEquals(24, frame.size)
        assertEquals(Flac.crc16(frame, 22), ((frame[22].toInt() and 0xFF) shl 8) or (frame[23].toInt() and 0xFF))
    }

    @Test fun aLastBlocksNumberAndRateAreWrittenTheFormatsWay() {
        // A number past 127 takes two bytes; a rate without a code of its own is left to the opening block.
        val frame = Flac.plainFrame(shortArrayOf(7), frames = 1, channels = 1, sampleRate = 11_025, number = 200)
        assertArrayEquals(bytes(0xFF, 0xF8, 0x70, 0x08, 0xC3, 0x88, 0x00, 0x00), frame.copyOfRange(0, 8))
        assertEquals(1, Flac.frameBlockSize(frame))
        assertEquals(8 + 1 + 1 + 2 + 2, frame.size)
        assertEquals(0x7A, Flac.plainFrame(shortArrayOf(7), 1, 1, 48_000, 0)[2].toInt() and 0xFF)
    }
}
