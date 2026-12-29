package com.acegears.drifter.media.export

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.acegears.drifter.core.common.PcmSource
import com.acegears.drifter.core.common.PeakBuilder
import com.acegears.drifter.core.common.WaveformPeaks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A sound decoded to plain samples in Drifter's working storage, with its outline for drawing. */
class DecodedAudio(val file: File, val sampleRate: Int, val channels: Int, val frames: Long, val peaks: WaveformPeaks) {
    /** A reader over the samples. Each user (player, exporter, analysis) opens its own. */
    fun openSource(): FilePcmSource = FilePcmSource(file, channels, frames, dataOffset = 0)
}

sealed interface DecodeResult {
    data class Ok(val audio: DecodedAudio) : DecodeResult
    data class Failed(val message: String) : DecodeResult
}

/** Reads 16-bit samples from a file through a memory map. Close it when done. Not for two threads at once. */
class FilePcmSource(file: File, override val channels: Int, override val frames: Long, dataOffset: Long) : PcmSource, AutoCloseable {
    private val access = RandomAccessFile(file, "r")
    private val shorts: ShortBuffer = access.channel
        .map(FileChannel.MapMode.READ_ONLY, dataOffset, frames * channels * 2)
        .order(ByteOrder.LITTLE_ENDIAN)
        .asShortBuffer()

    override fun read(frame: Long, count: Int, into: ShortArray) {
        val first = frame.coerceIn(0, frames)
        val available = (frames - first).coerceAtMost(count.toLong()).toInt()
        shorts.position((first * channels).toInt())
        shorts.get(into, 0, available * channels)
        // Asked for more than exists (it should not happen): the rest is silence, not old data.
        if (available < count) into.fill(0, available * channels, count * channels)
    }

    override fun close() = access.close()
}

/**
 * Decodes sound files to samples the editor can cut up, once per file, into the app's cache.
 * The original file is only read. Android may clear the cache when storage is short; the
 * file is then simply decoded again.
 */
@Singleton
class PcmStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val directory = File(context.cacheDir, "pcm")
    private val lock = Mutex()

    /** Returns the decoded form of [uri], decoding it first if needed. [onProgress] gets 0 to 1. */
    suspend fun open(uri: String, onProgress: (Float) -> Unit = {}): DecodeResult = lock.withLock {
        withContext(Dispatchers.IO) {
            val key = key(uri)
            load(key)?.let { return@withContext DecodeResult.Ok(it) }
            try {
                decode(Uri.parse(uri), key, onProgress)
            } catch (_: IOException) {
                DecodeResult.Failed("The file could not be read. It may have been moved or deleted.")
            } catch (_: SecurityException) {
                DecodeResult.Failed("Drifter no longer has access to this file.")
            } catch (cancelled: CancellationException) {
                // A cancellation is an IllegalStateException by inheritance; it must not be mistaken for a decoder failure.
                throw cancelled
            } catch (_: IllegalStateException) {
                // MediaCodec reports a decoder that failed part-way like this.
                DecodeResult.Failed("This file's sound could not be decoded on this device.")
            } catch (_: IllegalArgumentException) {
                DecodeResult.Failed("This file's sound format is not supported on this device.")
            }
        }
    }

    suspend fun bytes(): Long = withContext(Dispatchers.IO) { directory.listFiles().orEmpty().sumOf { it.length() } }

    /** Deletes every decoded copy. Sources and projects are untouched; sounds are decoded again when next opened. */
    suspend fun clear(): Long = lock.withLock {
        withContext(Dispatchers.IO) {
            var freed = 0L
            for (file in directory.listFiles().orEmpty()) {
                val size = file.length()
                if (file.delete()) freed += size
            }
            freed
        }
    }

    private fun key(uri: String): String {
        // The file's length is part of the key, so a file replaced by another under the same address is decoded afresh.
        val length = try {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { it.length } ?: -1
        } catch (_: IOException) {
            -1
        } catch (_: SecurityException) {
            -1
        }
        val digest = MessageDigest.getInstance("SHA-256").digest("$uri|$length".toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun load(key: String): DecodedAudio? {
        val pcm = File(directory, "$key.pcm")
        val meta = File(directory, "$key.meta")
        val peaksFile = File(directory, "$key.peaks")
        if (!pcm.isFile || !meta.isFile || !peaksFile.isFile) return null
        return try {
            val parts = meta.readText().trim().split(' ').map { it.toLong() }
            val (rate, channels, frames, bucket) = parts
            if (parts.size != 4 || pcm.length() != frames * channels * 2) return null
            val bytes = peaksFile.readBytes()
            val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val count = shorts.remaining() / 2
            val min = ShortArray(count).also { shorts.get(it) }
            val max = ShortArray(count).also { shorts.get(it) }
            DecodedAudio(pcm, rate.toInt(), channels.toInt(), frames, WaveformPeaks(bucket.toInt(), min, max))
        } catch (_: IOException) {
            null
        } catch (_: NumberFormatException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    private suspend fun decode(uri: Uri, key: String, onProgress: (Float) -> Unit): DecodeResult {
        directory.mkdirs()
        val temp = File(directory, "$key.pcm.tmp")
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return DecodeResult.Failed("This file has no sound in it.")
            val input = extractor.getTrackFormat(track)
            val durationUs = if (input.containsKey(MediaFormat.KEY_DURATION)) input.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs > MAX_DURATION_US) {
                return DecodeResult.Failed("This sound is longer than ${MAX_DURATION_US / 60_000_000} minutes, the most the editor can open for now.")
            }
            // Decoded sound is far larger than the file: about 10 MB a minute for CD-quality stereo.
            val needed = durationUs / 1_000_000 * 48_000 * 4 + SPACE_MARGIN
            if (directory.usableSpace < needed) return DecodeResult.Failed("Not enough free storage to open this sound for editing.")
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(input, null, null, 0)
            decoder.start()

            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var sourceChannels = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            var channels = sourceChannels.coerceAtMost(2)
            var peaks = PeakBuilder(channels, BUCKET_FRAMES)
            var frames = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var block = ShortArray(0)
            var bytes = ByteArray(0)
            BufferedOutputStream(FileOutputStream(temp), 1 shl 16).use { out ->
                while (!outputDone) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val format = decoder.outputFormat
                        rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        sourceChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        isFloat = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        if (frames == 0L) {
                            channels = sourceChannels.coerceAtMost(2)
                            peaks = PeakBuilder(channels, BUCKET_FRAMES)
                        }
                    } else if (index >= 0) {
                        if (info.size > 0) {
                            val buffer = decoder.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
                            buffer.position(info.offset).limit(info.offset + info.size)
                            val count = info.size / ((if (isFloat) 4 else 2) * sourceChannels)
                            if (block.size < count * channels) {
                                block = ShortArray(count * channels)
                                bytes = ByteArray(count * channels * 2)
                            }
                            // Surround sound is opened as its front left and right channels.
                            for (frame in 0 until count) {
                                for (c in 0 until sourceChannels) {
                                    val sample = if (isFloat) (buffer.float * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() else buffer.short
                                    if (c < channels) block[frame * channels + c] = sample
                                }
                            }
                            for (i in 0 until count * channels) {
                                bytes[i * 2] = block[i].toByte()
                                bytes[i * 2 + 1] = (block[i].toInt() shr 8).toByte()
                            }
                            out.write(bytes, 0, count * channels * 2)
                            peaks.add(block, count)
                            frames += count
                            if (durationUs > 0) onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                            if (frames > MAX_DURATION_US / 1_000_000 * rate) {
                                return DecodeResult.Failed("This sound is longer than the editor can open for now.")
                            }
                        }
                        decoder.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (frames == 0L) return DecodeResult.Failed("No sound could be decoded from this file.")
            val built = peaks.build()
            val peakBytes = ByteBuffer.allocate(built.buckets * 4).order(ByteOrder.LITTLE_ENDIAN)
            peakBytes.asShortBuffer().put(built.min).put(built.max)
            File(directory, "$key.peaks").writeBytes(peakBytes.array())
            File(directory, "$key.meta").writeText("$rate $channels $frames $BUCKET_FRAMES")
            val pcm = File(directory, "$key.pcm")
            pcm.delete()
            if (!temp.renameTo(pcm)) return DecodeResult.Failed("The decoded sound could not be stored.")
            return DecodeResult.Ok(DecodedAudio(pcm, rate, channels, frames, built))
        } finally {
            temp.delete()
            try {
                codec?.stop()
            } catch (_: IllegalStateException) {
                // It never started, or already failed; there is nothing to stop.
            }
            codec?.release()
            extractor.release()
        }
    }

    private companion object {
        const val BUCKET_FRAMES = 256
        const val TIMEOUT_US = 10_000L
        const val MAX_DURATION_US = 30L * 60 * 1_000_000
        const val SPACE_MARGIN = 32L * 1024 * 1024
    }
}
