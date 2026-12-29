package com.acegears.drifter.media.export

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipSound
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Applies one clip's volume and fades to its sound during an export. The loudness at each
 * sample is [ClipSound.gainAtUs], the same rule the tests and the preview use.
 *
 * Transformer hands a clip's processors sound that is already cut to the clip, 16-bit, and
 * at the clip's speed, so the samples counted here are time on the timeline from the clip's
 * start. A sample made louder than the format can hold is held at the limit, not wrapped
 * round (which Media3's own GainProcessor does above a gain of one).
 */
internal class ClipGainProcessor(private val clip: Clip) : BaseAudioProcessor() {
    private val lengthUs = clip.durationMs * 1000
    private var frame = 0L
    private var sampleRate = 0
    private var channels = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val byteCount = inputBuffer.remaining()
        if (byteCount == 0) return
        val output = replaceOutputBuffer(byteCount)
        val frames = byteCount / 2 / channels
        repeat(frames) {
            // Sound may run a few samples past the clip's nominal end; it keeps the end's loudness.
            val atUs = (frame * 1_000_000L / sampleRate).coerceAtMost(lengthUs)
            val gain = ClipSound.gainAtUs(clip, atUs)
            repeat(channels) {
                output.putShort((inputBuffer.getShort() * gain).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            frame++
        }
        output.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        frame = if (sampleRate > 0) streamMetadata.positionOffsetUs * sampleRate / 1_000_000L else 0
    }

    override fun onReset() {
        frame = 0
    }
}

/** One speed for the whole of a clip. */
internal data class ConstantSpeed(val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed

    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}
