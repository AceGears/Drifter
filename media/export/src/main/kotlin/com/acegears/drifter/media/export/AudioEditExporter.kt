package com.acegears.drifter.media.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.EditOutput
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.Flac
import com.acegears.drifter.core.common.FlacInfo
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.SoundStream
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundCover
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.mp3.Mp3Encoder
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Writes a Music Editor project to a sound file: the edited sound is rendered sample by
 * sample from the decoded source and saved as WAV exactly, packed without loss as FLAC, or
 * encoded as AAC in an M4A file, the last two by the phone's own encoders. The source file
 * is only read.
 */
/**
 * The silence fed to the AAC encoder after a sound's end, in frames: the 2048 it holds back, up to 1023
 * that fill its last block of 1024, and a block to spare.
 */
internal const val M4A_TAIL_FRAMES = 4096

class AudioEditExporter @Inject constructor(private val pcm: PcmStore) {

    /**
     * Writes the project's edited sound to [output]. [cover] is the project's cover picture
     * when it has one; it goes into every kind of file but WAV, which has no place for one.
     */
    suspend fun run(project: Project, output: File, cover: SoundCover? = null, onProgress: (Int) -> Unit): ExportOutcome {
        val edit = project.audioEdit ?: return ExportOutcome.Failed("This project has no sound edit to export.")
        // A file type that cannot hold this sound is refused before anything is decoded.
        ExportPlan.audioRefusal(project)?.let { return ExportOutcome.Failed(it) }
        // A project is tied to the exact samples it was made from, of every file in it.
        val decoded = when (val opened = pcm.openEdit(AudioSources.of(project), edit.sampleRate, edit.channels, edit.under?.part)) {
            is EditSoundResult.Failed -> return ExportOutcome.Failed(opened.message)
            is EditSoundResult.Ok -> opened.sound
        }
        return withContext(Dispatchers.Default) {
            val opened = try {
                decoded.openSource()
            } catch (_: IOException) {
                // The decoded copy was cleared from working storage a moment ago.
                return@withContext ExportOutcome.Failed("The sound's working copy is gone. Open the project again and export once more.")
            }
            opened.use { source ->
                // The edit as it is heard: its pieces put together, then brought to its tempo and pitch.
                val renderer = EditOutput(edit, source, source.under)
                try {
                    var note = ""
                    when (project.audio.format) {
                        // A sound's details (title, artist, album) go into every kind of file.
                        AudioFormat.WAV -> writeWav(renderer, edit.sampleRate, edit.channels, project.audio.tags, output, onProgress)
                        AudioFormat.M4A -> {
                            writeM4a(renderer, edit.sampleRate, edit.channels, project.audio.bitrateKbps * 1000, output, onProgress)
                            // The phone's own writer has no place for details: they go into its finished file. The
                            // sound is what was asked for, so a file they cannot be put into is kept as it is.
                            if (!M4aDetails.write(output, project.audio.tags, cover)) note = if (cover == null) DETAILS_LEFT_OUT else DETAILS_AND_COVER_LEFT_OUT
                        }
                        AudioFormat.FLAC -> {
                            writeFlac(renderer, edit.sampleRate, edit.channels, output, onProgress)
                            FlacDetails.write(output, project.audio.tags, cover)
                        }
                        AudioFormat.MP3 -> writeMp3(renderer, edit.sampleRate, edit.channels, ExportPlan.fitBitrate(AudioFormat.MP3, project.audio.bitrateKbps), project.audio.tags, cover, output, onProgress)
                    }
                    ExportOutcome.Done(output.length(), edit.outputDurationMs, note)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    ExportOutcome.Failed("The file could not be written. Check that there is free storage.")
                } catch (error: IllegalStateException) {
                    // The reason goes with the outcome for tests and diagnosis; it is not shown, stored or logged.
                    ExportOutcome.Failed("${encoderName(project.audio.format)} encoder could not encode this sound. Try WAV instead.", error.message.orEmpty())
                } catch (error: IllegalArgumentException) {
                    ExportOutcome.Failed("${encoderName(project.audio.format)} encoder does not accept this sample rate. Try WAV instead.", error.message.orEmpty())
                }
            }
        }
    }

    /** Saves rendered sound as a plain 16-bit WAV file. */
    suspend fun writeWav(renderer: SoundStream, sampleRate: Int, channels: Int, tags: SoundTags, output: File, onProgress: (Int) -> Unit) {
        val total = renderer.frames
        val block = ShortArray(BLOCK_FRAMES * channels)
        val bytes = ByteArray(block.size * 2)
        // The sound's details follow the sound, as a list the file's heading counts in.
        val details = SoundTagWriter.wavInfo(tags)
        BufferedOutputStream(FileOutputStream(output), 1 shl 16).use { out ->
            out.write(Wav.header(sampleRate, channels, total * channels * 2, details.size))
            var position = 0L
            while (position < total) {
                currentCoroutineContext().ensureActive()
                val got = renderer.render(position, min(BLOCK_FRAMES.toLong(), total - position).toInt(), block)
                if (got <= 0) break
                for (i in 0 until got * channels) {
                    bytes[i * 2] = block[i].toByte()
                    bytes[i * 2 + 1] = (block[i].toInt() shr 8).toByte()
                }
                out.write(bytes, 0, got * channels * 2)
                position += got
                onProgress((position * 100 / total).toInt())
            }
            out.write(details)
        }
    }

    /**
     * Saves rendered sound as an MP3 file with Drifter's own encoder (`Mp3Encoder`, pure code:
     * no encoder of the phone's is used, Android has none for MP3). The file is a little
     * longer than the sound: a decoder gives it [Mp3Encoder.DELAY] samples late, and it ends
     * on a whole frame.
     */
    suspend fun writeMp3(renderer: SoundStream, sampleRate: Int, channels: Int, bitrateKbps: Int, tags: SoundTags, cover: SoundCover?, output: File, onProgress: (Int) -> Unit) {
        val total = renderer.frames
        val encoder = Mp3Encoder(sampleRate, channels, bitrateKbps)
        val block = ShortArray(BLOCK_FRAMES * channels)
        BufferedOutputStream(FileOutputStream(output), 1 shl 16).use { out ->
            // The sound's details and its cover come first, as a tag every player skips or reads.
            out.write(SoundTagWriter.id3(tags, cover))
            val write: (ByteArray, Int) -> Unit = { bytes, count -> out.write(bytes, 0, count) }
            var position = 0L
            while (position < total) {
                currentCoroutineContext().ensureActive()
                val got = renderer.render(position, min(BLOCK_FRAMES.toLong(), total - position).toInt(), block)
                if (got <= 0) break
                encoder.encode(block, got, write)
                position += got
                onProgress((position * 100 / total).toInt())
            }
            encoder.finish(write)
        }
    }

    /**
     * Encodes rendered sound as AAC-LC and wraps it in an MP4 container (an .m4a file).
     *
     * [M4A_TAIL_FRAMES] of silence are fed after the sound: the phone's encoder holds the sound back by
     * 2048 frames and, before Android 16, does not hand over what is still inside it when it is told
     * the sound has ended. Without the silence the last 23 to 70 ms of every file were missing.
     */
    suspend fun writeM4a(renderer: SoundStream, sampleRate: Int, channels: Int, bitrate: Int, output: File, onProgress: (Int) -> Unit) {
        val total = renderer.frames
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BLOCK_FRAMES * channels * 2)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxing = false
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val block = ShortArray(BLOCK_FRAMES * channels)
            val info = MediaCodec.BufferInfo()
            var position = 0L
            var tail = 0
            var inputDone = false
            var outputDone = false
            var track = -1
            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val index = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = encoder.getInputBuffer(index)!!
                        buffer.clear()
                        val room = min(BLOCK_FRAMES, buffer.capacity() / (channels * 2))
                        val got = if (position < total) renderer.render(position, min(room.toLong(), total - position).toInt(), block) else 0
                        val time = (position + tail) * 1_000_000 / sampleRate
                        if (got > 0) {
                            buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(block, 0, got * channels)
                            encoder.queueInputBuffer(index, 0, got * channels * 2, time, 0)
                            position += got
                            onProgress((position * 100 / total).toInt())
                        } else if (tail < M4A_TAIL_FRAMES) {
                            // The silence that pushes the sound's end out of the encoder.
                            val silent = min(room, M4A_TAIL_FRAMES - tail)
                            block.fill(0, 0, silent * channels)
                            buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(block, 0, silent * channels)
                            encoder.queueInputBuffer(index, 0, silent * channels * 2, time, 0)
                            tail += silent
                        } else {
                            encoder.queueInputBuffer(index, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxing = true
                } else if (index >= 0) {
                    // The encoder's set-up data is already in the track's format; it is not a sample.
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxing) muxer.writeSampleData(track, encoder.getOutputBuffer(index)!!, info)
                    encoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        } finally {
            try {
                encoder.stop()
            } catch (_: IllegalStateException) {
                // It never started, or already failed.
            }
            encoder.release()
            try {
                if (muxing) muxer.stop()
            } catch (_: IllegalStateException) {
                // Nothing was written; the caller removes the empty file.
            }
            muxer.release()
        }
    }

    /**
     * Packs rendered sound as FLAC with the phone's encoder and writes it as a .flac file:
     * the stream's opening block as the encoder gives it, then its frames. The encoder
     * writes as it goes and so leaves the sound's length out of that block; it is written
     * in afterwards, so that a player can show how long the file is.
     */
    suspend fun writeFlac(renderer: SoundStream, sampleRate: Int, channels: Int, output: File, onProgress: (Int) -> Unit) {
        val total = renderer.frames
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, FLAC_LEVEL)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BLOCK_FRAMES * channels * 2)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC)
        var opened = false
        // Android 8.0's encoder gives the sound alone, a block at a time, and never its last, shorter
        // block. What it gives is counted, and what it leaves out is written here at the end.
        var ownOpening = false
        var blockSize = 0
        var blocks = 0L
        var encodedFrames = 0L
        val unencoded = Unencoded(channels)
        try {
            BufferedOutputStream(FileOutputStream(output), 1 shl 16).use { out ->
                // The opening block comes once, as set-up data: in the output format, as a buffer, or both.
                fun open(data: ByteBuffer?) {
                    if (opened || data == null || data.remaining() == 0) return
                    val bytes = ByteArray(data.remaining()).also { data.duplicate().get(it) }
                    // The description alone is given its letters and headings; a whole opening is written as it is.
                    out.write(Flac.wrap(bytes) ?: bytes)
                    opened = true
                    unencoded.clear()
                }
                encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()
                val block = ShortArray(BLOCK_FRAMES * channels)
                val info = MediaCodec.BufferInfo()
                var position = 0L
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val index = encoder.dequeueInputBuffer(TIMEOUT_US)
                        if (index >= 0) {
                            val buffer = encoder.getInputBuffer(index)!!
                            buffer.clear()
                            val room = min(BLOCK_FRAMES, buffer.capacity() / (channels * 2))
                            val got = if (position < total) renderer.render(position, min(room.toLong(), total - position).toInt(), block) else 0
                            val time = position * 1_000_000 / sampleRate
                            if (got <= 0) {
                                encoder.queueInputBuffer(index, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(block, 0, got * channels)
                                encoder.queueInputBuffer(index, 0, got * channels * 2, time, 0)
                                position += got
                                if (!opened || ownOpening) unencoded.add(block, got)
                                onProgress((position * 100 / total).toInt())
                            }
                        }
                    }
                    val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outputFormat = encoder.outputFormat
                        if (outputFormat.containsKey(CSD_0)) open(outputFormat.getByteBuffer(CSD_0))
                    } else if (index >= 0) {
                        val data = encoder.getOutputBuffer(index)!!
                        data.position(info.offset)
                        data.limit(info.offset + info.size)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            open(data)
                        } else if (info.size > 0) {
                            val bytes = ByteArray(info.size)
                            data.get(bytes)
                            // An encoder may hand its opening block over as ordinary data, at the front of what it writes.
                            if (!opened && bytes.size >= 4 && bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()) {
                                opened = true
                                unencoded.clear()
                            }
                            if (!opened) {
                                // Android 8.0's encoder gives the sound alone. The opening is then written here,
                                // from what the first frame says of itself; a file without one nothing can read.
                                val first = Flac.frameBlockSize(bytes)
                                check(first != null) { "The FLAC encoder began with neither an opening block nor a frame (${bytes.take(4).joinToString(" ") { "%02X".format(it) }})" }
                                out.write(Flac.header(FlacInfo(sampleRate, channels, 16, 0), first))
                                opened = true
                                ownOpening = true
                                blockSize = first
                            }
                            if (ownOpening) {
                                val size = Flac.frameBlockSize(bytes)
                                check(size != null) { "The FLAC encoder gave something that is not a frame" }
                                blocks++
                                encodedFrames += size
                                unencoded.keepLast(position - encodedFrames)
                            }
                            out.write(bytes)
                        }
                        encoder.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
                if (ownOpening) {
                    // The end of the sound that never came back, as blocks written as they are: exact, only not compressed.
                    var left = total - encodedFrames
                    check(left >= 0) { "The FLAC encoder gave more sound than it was given" }
                    val tail = if (left > 0) unencoded.last(left) else null
                    check(left == 0L || tail != null) { "The FLAC encoder left out $left frames, more than were kept to write" }
                    var at = 0
                    while (left > 0 && tail != null) {
                        val count = min(left, blockSize.toLong()).toInt()
                        out.write(Flac.plainFrame(tail.copyOfRange(at * channels, (at + count) * channels), count, channels, sampleRate, blocks++))
                        at += count
                        left -= count
                    }
                }
            }
        } finally {
            try {
                encoder.stop()
            } catch (_: IllegalStateException) {
                // It never started, or already failed.
            }
            encoder.release()
        }
        RandomAccessFile(output, "rw").use { file ->
            val header = ByteArray(Flac.HEADER_BYTES)
            check(file.length() >= header.size) { "The FLAC encoder wrote nothing" }
            file.readFully(header)
            check(Flac.setTotalFrames(header, total)) { "The FLAC encoder's opening block is not one" }
            file.seek(0)
            file.write(header)
        }
    }

    /** Sound given to an encoder that has not come back as a frame yet: the end of it, if the encoder leaves that out. */
    private class Unencoded(private val channels: Int) {
        private val held = ArrayDeque<ShortArray>()
        private var frames = 0L

        fun add(samples: ShortArray, count: Int) {
            held.addLast(samples.copyOf(count * channels))
            frames += count
        }

        /** Lets go of everything but the last [count] frames (whole pieces are kept). */
        fun keepLast(count: Long) {
            while (held.isNotEmpty() && frames - held.first().size / channels >= count) frames -= held.removeFirst().size / channels
        }

        fun clear() {
            held.clear()
            frames = 0
        }

        /** The last [count] frames, or null when fewer are held. */
        fun last(count: Long): ShortArray? {
            if (count > frames) return null
            val all = ShortArray((frames * channels).toInt())
            var at = 0
            for (piece in held) {
                piece.copyInto(all, at)
                at += piece.size
            }
            return all.copyOfRange(all.size - (count * channels).toInt(), all.size)
        }
    }

    private fun encoderName(format: AudioFormat): String = when (format) {
        AudioFormat.FLAC -> "This phone's FLAC"
        AudioFormat.MP3 -> "Drifter's MP3"
        else -> "This phone's AAC"
    }

    private companion object {
        const val BLOCK_FRAMES = 4096
        const val TIMEOUT_US = 10_000L
        const val FLAC_LEVEL = 5
        const val CSD_0 = "csd-0"

        /** Said with a finished M4A export whose file could not be given its details. */
        const val DETAILS_LEFT_OUT = "Its title, artist and album could not be put into the file."
        const val DETAILS_AND_COVER_LEFT_OUT = "Its title, artist, album and cover picture could not be put into the file."
    }
}
