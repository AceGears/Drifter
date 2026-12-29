package com.acegears.drifter.core.testing

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.acegears.drifter.core.common.Wav
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Media files made on the spot for the tests, so that none has to be shipped or downloaded. */
object TestMedia {

    /** A fresh path in the app's cache for a file a test is about to make. */
    fun scratch(context: Context, name: String): File {
        val directory = File(context.cacheDir, "test-media").apply { mkdirs() }
        return File(directory, name).also { it.delete() }
    }

    /**
     * Puts [file] into the phone's shared media library, as a file the user had copied there
     * would be, and returns its address. [relativePath] is for example "Music/DrifterTest".
     * Needs no permission: an app may always add files of its own.
     */
    fun addToLibrary(context: Context, file: File, displayName: String, mimeType: String, relativePath: String): Uri {
        val resolver = context.contentResolver
        val collection = collectionFor(mimeType)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(collection, values)) { "the media library refused the file" }
        checkNotNull(resolver.openOutputStream(uri)) { "the new library entry could not be written" }.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
        // Publishing the entry is what makes Android read its length and tags.
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    /**
     * Removes this app's own files under [relativePath] whose names start with [namePrefix].
     * The prefix is required so that a test run on a real phone can never remove anything
     * but what the tests made.
     */
    fun removeFromLibrary(context: Context, mimeType: String, relativePath: String, namePrefix: String) {
        require(namePrefix.length >= 8) { "a name prefix too short to be safe" }
        context.contentResolver.delete(
            collectionFor(mimeType),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf(relativePath.trimEnd('/') + "/%", "$namePrefix%"),
        )
    }

    /** A file in the shared media library, as Android describes it. */
    data class LibraryFile(val name: String, val durationMs: Long, val sizeBytes: Long)

    /** The files under [relativePath] whose names start with [namePrefix]. */
    fun findInLibrary(context: Context, mimeType: String, relativePath: String, namePrefix: String): List<LibraryFile> {
        val columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.SIZE)
        val found = ArrayList<LibraryFile>()
        context.contentResolver.query(
            collectionFor(mimeType),
            columns,
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf(relativePath.trimEnd('/') + "/%", "$namePrefix%"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) found += LibraryFile(cursor.getString(0).orEmpty(), cursor.getLong(1), cursor.getLong(2))
        }
        return found
    }

    /**
     * Leaves a text file in Download/DrifterTest for whoever runs the tests to read
     * afterwards (the emulator script prints it): findings that are worth knowing but are
     * not failures.
     */
    fun writeReport(context: Context, name: String, text: String) {
        // The shared Downloads collection came with Android 10; before it there is no report.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        resolver.delete(downloads, "${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(name))
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/DrifterTest")
        }
        val uri = checkNotNull(resolver.insert(downloads, values)) { "the report could not be created" }
        checkNotNull(resolver.openOutputStream(uri)) { "the report could not be written" }.use { it.write(text.toByteArray()) }
    }

    private fun collectionFor(mimeType: String): Uri =
        if (mimeType.startsWith("video/")) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }

    /** One second is [sampleRate] frames; the left channel is a tone, the right the same tone at half the level. */
    fun toneSamples(frames: Int, sampleRate: Int, channels: Int, hertz: Double = 440.0): ShortArray {
        val samples = ShortArray(frames * channels)
        for (frame in 0 until frames) {
            val value = sin(2 * PI * hertz * frame / sampleRate) * 16_000
            for (channel in 0 until channels) samples[frame * channels + channel] = (value / (channel + 1)).toInt().toShort()
        }
        return samples
    }

    fun writeWav(file: File, samples: ShortArray, sampleRate: Int, channels: Int) {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.asShortBuffer().put(samples)
        file.outputStream().use { out ->
            out.write(Wav.header(sampleRate, channels, samples.size * 2L))
            out.write(data.array())
        }
    }

    /**
     * Encodes a plain moving-brightness picture with the device's own H.264 encoder into an
     * MP4 without sound. Returns false when this device (or emulator) has no encoder that
     * takes frames from memory, so a test can say so instead of failing for the wrong reason.
     */
    fun writeVideo(file: File, width: Int, height: Int, frames: Int, framesPerSecond: Int = 30): Boolean {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, framesPerSecond)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also { it.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        } catch (_: Exception) {
            return false
        }
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        try {
            encoder.start()
            val info = MediaCodec.BufferInfo()
            var queued = 0
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone) {
                if (!inputDone) {
                    val index = encoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        if (queued == frames) {
                            encoder.queueInputBuffer(index, 0, 0, queued * 1_000_000L / framesPerSecond, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val image = encoder.getInputImage(index) ?: return false
                            val brightness = (40 + 170 * queued / frames).toByte()
                            image.planes.forEachIndexed { plane, part ->
                                val value = if (plane == 0) brightness else 128.toByte()
                                val buffer = part.buffer
                                while (buffer.hasRemaining()) buffer.put(value)
                            }
                            encoder.queueInputBuffer(index, 0, width * height * 3 / 2, queued * 1_000_000L / framesPerSecond, 0)
                            queued++
                        }
                    }
                }
                val index = encoder.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        started = true
                    }
                    index >= 0 -> {
                        idle = 0
                        val buffer = encoder.getOutputBuffer(index)
                        val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (buffer != null && info.size > 0 && !isConfig && started) muxer.writeSampleData(track, buffer, info)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        encoder.releaseOutputBuffer(index, false)
                    }
                    // Ten seconds without anything coming out: the encoder is stuck.
                    ++idle > 1_000 -> return false
                }
            }
            return started
        } finally {
            try {
                encoder.stop()
            } catch (_: IllegalStateException) {
                // Already failed; there is nothing to stop.
            }
            encoder.release()
            try {
                if (started) muxer.stop()
            } catch (_: IllegalStateException) {
                // Nothing was written.
            }
            muxer.release()
        }
    }

    /** What a file holds, as a player would find it. */
    class Described(val mimes: List<String>, val formats: List<MediaFormat>) {
        fun format(prefix: String): MediaFormat? = formats.firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(prefix) }
    }

    fun describe(file: File): Described {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val formats = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            return Described(formats.map { it.getString(MediaFormat.KEY_MIME).orEmpty() }, formats)
        } finally {
            extractor.release()
        }
    }
}
