package com.acegears.drifter.core.testing

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.acegears.drifter.core.common.Flac
import com.acegears.drifter.core.common.FlacInfo
import com.acegears.drifter.core.common.Wav
import java.io.ByteArrayOutputStream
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
        // A picture has no length; its place in the answer is filled with its size.
        val length = if (mimeType.startsWith("image/")) MediaStore.MediaColumns.SIZE else MediaStore.MediaColumns.DURATION
        val columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, length, MediaStore.MediaColumns.SIZE)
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
        } else if (mimeType.startsWith("image/")) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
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
     * A FLAC file holding [samples] exactly (blocks of 1024 frames, not compressed, which every
     * decoder reads), with [tags] ("NAME" to "value") as its comments when there are any. It
     * is how a test gets a music file that carries tags: nothing on a phone writes one.
     * [id3] ("NAME" to "value") is written in front of the file as an ID3 tag of the kind MP3
     * files carry (version 2.3, one TXXX entry each), which tagging programs also put there.
     */
    fun writeFlac(
        file: File,
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        tags: List<Pair<String, String>> = emptyList(),
        id3: List<Pair<String, String>> = emptyList(),
    ) {
        val frames = samples.size / channels
        val block = 1024
        val out = ByteArrayOutputStream(samples.size * 2 + 4096)
        if (id3.isNotEmpty()) {
            val entries = ByteArrayOutputStream()
            for ((name, value) in id3) {
                // Text kind 0 (Latin-1), the name, a zero, the value.
                val body = byteArrayOf(0) + name.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0) + value.toByteArray(Charsets.ISO_8859_1)
                entries.write("TXXX".toByteArray(Charsets.ISO_8859_1))
                repeat(4) { entries.write(body.size shr (8 * (3 - it))) }
                entries.write(0)
                entries.write(0)
                entries.write(body)
            }
            out.write("ID3".toByteArray(Charsets.ISO_8859_1))
            out.write(3)
            out.write(0)
            out.write(0)
            // The tag's length in four groups of seven bits.
            repeat(4) { out.write((entries.size() shr (7 * (3 - it))) and 0x7F) }
            out.write(entries.toByteArray())
        }
        // The opening up to and including the stream's description; then the comments; then the closing padding block.
        val opening = Flac.header(FlacInfo(sampleRate, channels, 16, frames.toLong()), block)
        out.write(opening, 0, Flac.HEADER_BYTES)
        if (tags.isNotEmpty()) {
            val body = ByteArrayOutputStream()
            fun number(value: Int) = repeat(4) { body.write(value shr (8 * it)) }
            fun text(value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                number(bytes.size)
                body.write(bytes)
            }
            text("Drifter test")
            number(tags.size)
            for ((name, value) in tags) text("$name=$value")
            out.write(4) // kind 4: comments; not the last block
            out.write(body.size() shr 16)
            out.write(body.size() shr 8)
            out.write(body.size())
            out.write(body.toByteArray())
        }
        out.write(opening, Flac.HEADER_BYTES, opening.size - Flac.HEADER_BYTES)
        var at = 0
        var number = 0L
        while (at < frames) {
            val count = minOf(block, frames - at)
            out.write(Flac.plainFrame(samples.copyOfRange(at * channels, (at + count) * channels), count, channels, sampleRate, number))
            at += count
            number++
        }
        file.writeBytes(out.toByteArray())
    }

    /**
     * An MP3 file of silence: [frames] frames of 26 ms each (44.1 kHz, 128 kbit/s), every one a
     * frame heading with nothing after it, which a decoder plays as silence. Nothing on a phone
     * makes an MP3, and this is the kind of file most music is. In front of it, when either is
     * given, an ID3 tag (version 2.3) with [title] and with [picture] (an encoded picture of
     * the kind [pictureType] names) as the file's cover.
     */
    fun writeSilentMp3(file: File, frames: Int, title: String? = null, picture: ByteArray? = null, pictureType: String = "image/png") {
        val out = ByteArrayOutputStream(frames * MP3_FRAME_BYTES + (picture?.size ?: 0) + 256)
        val entries = ByteArrayOutputStream()
        fun entry(name: String, body: ByteArray) {
            entries.write(name.toByteArray(Charsets.ISO_8859_1))
            repeat(4) { entries.write(body.size shr (8 * (3 - it))) }
            entries.write(0)
            entries.write(0)
            entries.write(body)
        }
        // Text kind 0 (Latin-1), then the words.
        if (title != null) entry("TIT2", byteArrayOf(0) + title.toByteArray(Charsets.ISO_8859_1))
        // Text kind 0, the picture's kind, a zero, 3 for "front cover", an empty description, the picture.
        if (picture != null) entry("APIC", byteArrayOf(0) + pictureType.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 3, 0) + picture)
        if (entries.size() > 0) {
            out.write("ID3".toByteArray(Charsets.ISO_8859_1))
            out.write(3)
            out.write(0)
            out.write(0)
            // The tag's length in four groups of seven bits.
            repeat(4) { out.write((entries.size() shr (7 * (3 - it))) and 0x7F) }
            out.write(entries.toByteArray())
        }
        // MPEG 1 layer III, 128 kbit/s, 44.1 kHz, two channels; all else zero: no sound in the frame.
        val frame = ByteArray(MP3_FRAME_BYTES)
        frame[0] = 0xFF.toByte()
        frame[1] = 0xFB.toByte()
        frame[2] = 0x90.toByte()
        frame[3] = 0x64
        repeat(frames) { out.write(frame) }
        file.writeBytes(out.toByteArray())
    }

    /** The length of an MP3 frame at 128 kbit/s and 44.1 kHz without padding. */
    private const val MP3_FRAME_BYTES = 417

    /**
     * Encodes a plain moving-brightness picture with the device's own H.264 encoder into an
     * MP4 without sound. Returns false when this device (or emulator) has no encoder that
     * takes frames from memory, so a test can say so instead of failing for the wrong reason.
     *
     * With [quadrants] the picture does not move: its four quarters have four brightnesses
     * ([QUADRANTS]: top left darkest, then top right, bottom left, bottom right), so that a
     * test can tell which way up and which way round a picture has ended.
     */
    fun writeVideo(file: File, width: Int, height: Int, frames: Int, framesPerSecond: Int = 30, quadrants: Boolean = false): Boolean {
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
                                val buffer = part.buffer
                                if (plane == 0 && quadrants) {
                                    for (y in 0 until height) {
                                        for (x in 0 until width) {
                                            val quarter = (if (y < height / 2) 0 else 2) + (if (x < width / 2) 0 else 1)
                                            buffer.put(y * part.rowStride + x * part.pixelStride, QUADRANTS[quarter].toByte())
                                        }
                                    }
                                } else {
                                    val value = if (plane == 0) brightness else 128.toByte()
                                    while (buffer.hasRemaining()) buffer.put(value)
                                }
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

    /** The brightness of the four quarters of a [writeVideo] picture made with quadrants: top left, top right, bottom left, bottom right. */
    val QUADRANTS = intArrayOf(40, 100, 160, 220)

    /**
     * The brightness (0 to 255) at the middle of each quarter of the frame nearest [atMs]
     * (the middle of [file] when not given), in the same order as [QUADRANTS], as a player would show it (a turn recorded
     * in the file is applied). Null when the device cannot give a frame.
     */
    fun quarterBrightness(file: File, atMs: Long? = null): IntArray? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            val lengthMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            val frame = retriever.getFrameAtTime((atMs ?: lengthMs / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
            val result = IntArray(4)
            for (quarter in 0 until 4) {
                val x = frame.width * (if (quarter % 2 == 0) 1 else 3) / 4
                val y = frame.height * (if (quarter < 2) 1 else 3) / 4
                val pixel = frame.getPixel(x, y)
                result[quarter] = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
            }
            frame.recycle()
            return result
        } catch (_: RuntimeException) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: java.io.IOException) {
                // Newer Android declares this; there is nothing left to do with the retriever.
            }
        }
    }

    /**
     * The mean brightness (0 to 255) of a part of the frame nearest [atMs]: the rectangle
     * whose middle is at ([x], [y]) and which reaches [reach] of the frame's width and
     * height to each side, all as fractions of the frame. Null when the device gives no frame.
     */
    fun areaBrightness(file: File, atMs: Long, x: Float, y: Float, reach: Float): Int? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            val frame = retriever.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
            val left = ((x - reach) * frame.width).toInt().coerceIn(0, frame.width - 1)
            val right = ((x + reach) * frame.width).toInt().coerceIn(left + 1, frame.width)
            val top = ((y - reach) * frame.height).toInt().coerceIn(0, frame.height - 1)
            val bottom = ((y + reach) * frame.height).toInt().coerceIn(top + 1, frame.height)
            var sum = 0L
            for (row in top until bottom) {
                for (column in left until right) {
                    val pixel = frame.getPixel(column, row)
                    sum += (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
                }
            }
            val count = (right - left) * (bottom - top)
            frame.recycle()
            return (sum / count).toInt()
        } catch (_: RuntimeException) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: java.io.IOException) {
                // Newer Android declares this; there is nothing left to do with the retriever.
            }
        }
    }

    /** The size a player shows [format]'s picture at: a quarter turn recorded in the file swaps the sides. */
    fun shownSize(format: MediaFormat): Pair<Int, Int> {
        val width = format.getInteger(MediaFormat.KEY_WIDTH)
        val height = format.getInteger(MediaFormat.KEY_HEIGHT)
        val turn = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
        return if (turn % 180 == 0) width to height else height to width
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
