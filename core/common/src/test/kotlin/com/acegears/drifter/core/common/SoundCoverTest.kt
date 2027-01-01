package com.acegears.drifter.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCoverTest {
    private fun segment(marker: Int, body: ByteArray) =
        byteArrayOf(0xFF.toByte(), marker.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body

    /** The heading that says a picture's size: bits a part, height, width, how many parts, three bytes a part. */
    private fun size(marker: Int, width: Int, height: Int, parts: Int = 3, bits: Int = 8) = segment(
        marker,
        byteArrayOf(bits.toByte(), (height shr 8).toByte(), height.toByte(), (width shr 8).toByte(), width.toByte(), parts.toByte()) + ByteArray(parts * 3),
    )

    private val start = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val end = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private val maker = segment(0xE0, "JFIF".toByteArray(Charsets.US_ASCII) + ByteArray(10))

    @Test fun aJpegsSizeIsReadFromItsOwnHeading() {
        val bytes = start + maker + size(0xC0, 600, 400) + end
        val cover = SoundCovers.of(bytes)!!
        assertEquals(600, cover.width)
        assertEquals(400, cover.height)
        // Three parts of eight bits: twenty-four bits a point.
        assertEquals(24, cover.depth)
        assertArrayEquals(bytes, cover.jpeg)
    }

    @Test fun everyKindOfJpegSaysItsSizeTheSameWay() {
        // One that builds up in passes, one in greys, one of more than 255 either way.
        assertEquals(1_000 to 750, SoundCovers.of(start + maker + size(0xC2, 1_000, 750) + end)!!.let { it.width to it.height })
        assertEquals(8, SoundCovers.of(start + maker + size(0xC0, 64, 64, parts = 1) + end)!!.depth)
        assertEquals(3_000 to 2_000, SoundCovers.of(start + size(0xC1, 3_000, 2_000) + end)!!.let { it.width to it.height })
    }

    @Test fun whatStandsBeforeTheSizeIsSteppedOverByItsLength() {
        // Tables, whose bytes may look like a heading of their own, and bytes of all ones that only fill.
        val tables = segment(0xDB, ByteArray(65) { 0xFF.toByte() }) + segment(0xC4, byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, 0, 9, 0, 9, 3) + ByteArray(20))
        val filled = byteArrayOf(0xFF.toByte(), 0xFF.toByte()) + size(0xC0, 320, 240)
        val cover = SoundCovers.of(start + maker + tables + filled + end)!!
        assertEquals(320 to 240, cover.width to cover.height)
    }

    @Test fun whatIsNoJpegOrDoesNotSayItsSizeIsNoCover() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) + ByteArray(40)
        assertNull(SoundCovers.of(png))
        assertNull(SoundCovers.of(ByteArray(0)))
        assertNull(SoundCovers.of(start))
        // It ends, or its sound-like data begins, before any size was said.
        assertNull(SoundCovers.of(start + maker + end))
        assertNull(SoundCovers.of(start + maker + segment(0xDA, ByteArray(10)) + size(0xC0, 10, 10) + end))
        // Cut short inside the heading, a length that runs past the end, a length that cannot be.
        val whole = start + maker + size(0xC0, 600, 400) + end
        assertNull(SoundCovers.of(whole.copyOf(start.size + maker.size + 7)))
        assertNull(SoundCovers.of(start + byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x7F, 0) + size(0xC0, 10, 10)))
        assertNull(SoundCovers.of(start + byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0, 1) + size(0xC0, 10, 10)))
        // Not a marker where one must stand.
        assertNull(SoundCovers.of(start + byteArrayOf(0x12, 0x34) + size(0xC0, 10, 10)))
        // A size of nothing.
        assertNull(SoundCovers.of(start + size(0xC0, 0, 400) + end))
        assertNull(SoundCovers.of(start + size(0xC0, 600, 0) + end))
    }

    @Test fun aChosenPictureIsBroughtToACoversSizeAndNeverMadeLarger() {
        // The longer side to a thousand points, the other in proportion.
        assertEquals(1_000 to 667, SoundCovers.fitted(3_000, 2_000))
        assertEquals(667 to 1_000, SoundCovers.fitted(2_000, 3_000))
        assertEquals(1_000 to 1_000, SoundCovers.fitted(4_000, 4_000))
        // One that is small enough stays as it is.
        assertEquals(1_000 to 400, SoundCovers.fitted(1_000, 400))
        assertEquals(300 to 200, SoundCovers.fitted(300, 200))
        // A sliver keeps a point of its short side, and nothing has no size.
        assertEquals(1_000 to 1, SoundCovers.fitted(20_000, 3))
        assertEquals(0 to 0, SoundCovers.fitted(0, 10))
        assertEquals(0 to 0, SoundCovers.fitted(10, -1))
    }

    @Test fun aPictureTooLargeToCarryIsNoCover() {
        val heading = start + size(0xC0, 600, 400)
        assertNotNull(SoundCovers.of(heading + ByteArray(SoundCovers.MAX_BYTES - heading.size)))
        assertNull(SoundCovers.of(heading + ByteArray(SoundCovers.MAX_BYTES - heading.size + 1)))
    }
}
