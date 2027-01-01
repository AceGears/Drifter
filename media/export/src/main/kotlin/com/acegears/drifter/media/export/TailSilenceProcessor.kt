package com.acegears.drifter.media.export

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Hands on the sound it is given unchanged and, once that sound has ended, [frames] of silence
 * after it.
 *
 * It is the last thing a Video Editor export's sound passes before the phone's AAC encoder,
 * for the reason [M4A_TAIL_FRAMES] gives: before Android 16 that encoder keeps what is still
 * inside it when it is told the sound has ended, and the last 23 to 70 ms of every export's
 * sound were missing. With silence behind the sound, what is kept back is silence.
 *
 * The silence is a buffer of its own, handed out only when the one before it has been asked
 * for again: the end may be signalled while the last sound handed out has not been taken up
 * yet, and the base class would write into that very buffer. The end is signalled more than
 * once (Media3's pipeline says it on every pass); the silence is given once.
 *
 * It does not say that it makes the sound longer (`getDurationAfterProcessorApplied` is left
 * as it is): Media3 takes a processor that changes a length for a change of speed, and refuses
 * one beside a clip's own speed.
 */
internal class TailSilenceProcessor(private val frames: Int = M4A_TAIL_FRAMES) : BaseAudioProcessor() {
    private var bytesPerFrame = 0
    private var endSeen = false
    private var tail: ByteBuffer? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Silence is zeros in 16-bit sound, which is what Transformer works in. Any other kind is
        // left alone: the processor then takes no part, and the export is as it was without it.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        bytesPerFrame = inputAudioFormat.bytesPerFrame
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val byteCount = inputBuffer.remaining()
        if (byteCount == 0) return
        replaceOutputBuffer(byteCount).put(inputBuffer).flip()
    }

    override fun onQueueEndOfStream() {
        if (endSeen) return
        endSeen = true
        // A new direct buffer is all zeros.
        tail = ByteBuffer.allocateDirect(frames * bytesPerFrame).order(ByteOrder.nativeOrder())
    }

    override fun getOutput(): ByteBuffer {
        val sound = super.getOutput()
        if (sound.hasRemaining()) return sound
        val silence = tail ?: return sound
        tail = null
        return silence
    }

    override fun isEnded(): Boolean = tail == null && super.isEnded()

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = forget()

    override fun onReset() = forget()

    private fun forget() {
        endSeen = false
        tail = null
    }
}
