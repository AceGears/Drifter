package com.acegears.drifter.media.export

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The processor that puts silence after an export's sound, by itself: what it is handed comes
 * out unchanged, the silence comes once however often the end is said, and sound that was
 * handed out and not read yet is not written over when the end is said (Media3's pipeline says
 * the end on every pass, and may say it while the last output is still waiting to be read).
 */
@RunWith(AndroidJUnit4::class)
class TailSilenceProcessorTest {
    private val stereo = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)

    @Test
    fun silenceFollowsTheSoundOnceAndNothingHandedOutIsWrittenOver() {
        val processor = TailSilenceProcessor(frames = 100)
        assertEquals(stereo, processor.configure(stereo))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive())

        val sound = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
        repeat(16) { sound.put((it + 1).toByte()) }
        sound.flip()
        processor.queueInput(sound)
        assertFalse("all of the input was taken", sound.hasRemaining())
        val handed = processor.getOutput()
        assertEquals(16, handed.remaining())

        // The end is said while what was handed out has not been read, and said again.
        processor.queueEndOfStream()
        processor.queueEndOfStream()
        assertFalse("ended before the silence was given", processor.isEnded())
        val read = ByteArray(16)
        handed.get(read)
        assertArrayEquals(ByteArray(16) { (it + 1).toByte() }, read)

        val silence = processor.getOutput()
        assertEquals(100 * stereo.bytesPerFrame, silence.remaining())
        val zeros = ByteArray(silence.remaining())
        silence.get(zeros)
        assertTrue("the silence is not silent", zeros.all { it == 0.toByte() })
        assertTrue(processor.isEnded())
        processor.queueEndOfStream()
        assertFalse("silence was given a second time", processor.getOutput().hasRemaining())
        assertTrue(processor.isEnded())
    }

    @Test
    fun aNewStreamGetsItsOwnSilence() {
        val processor = TailSilenceProcessor(frames = 10)
        processor.configure(stereo)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.queueEndOfStream()
        // Flushed before the silence was asked for: it is gone, and the next end brings it again.
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertFalse(processor.getOutput().hasRemaining())
        assertFalse(processor.isEnded())
        processor.queueEndOfStream()
        assertEquals(10 * stereo.bytesPerFrame, processor.getOutput().remaining())
        assertTrue(processor.isEnded())
    }

    @Test
    fun soundOfAKindItDoesNotKnowIsLeftToPassItBy() {
        val processor = TailSilenceProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertFalse(processor.isActive())
    }
}
