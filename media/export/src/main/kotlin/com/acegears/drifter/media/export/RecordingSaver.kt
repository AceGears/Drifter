package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioRenderer
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.WavInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Puts something Drifter recorded or generated where the user can find it: a sound in
 * Music/Drifter, a video in Movies/Drifter. What is saved is always a new file. The private
 * working copy is removed only once the result is safely somewhere else.
 */
@Singleton
class RecordingSaver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val output: MediaOutput,
    private val encoder: AudioEditExporter,
) {
    private val captures = File(context.filesDir, "captures")

    /** A new private file for a video that is about to be recorded. */
    fun newCaptureFile(prefix: String): File {
        captures.mkdirs()
        return File(captures, "$prefix-${System.currentTimeMillis()}.mp4")
    }

    /** "Screen 2026-12-29 05.03.36": a name for something made now. */
    fun stampedName(prefix: String): String =
        "$prefix " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())

    /**
     * Removes video recordings left behind when the app was killed mid-recording. Unlike a
     * sound recording, such a file has no index and cannot be played or repaired. Returns
     * how many were removed. Call once when the app starts.
     */
    suspend fun clearLeftovers(): Int = withContext(Dispatchers.IO) {
        captures.listFiles().orEmpty().count { it.delete() }
    }

    /** Saves a finished 16-bit WAV, as it is or encoded to M4A. The WAV is saved instead if this phone cannot encode it. */
    suspend fun saveSound(wav: File, info: WavInfo, name: String, asM4a: Boolean, bitrateKbps: Int): SavedRecording? {
        val frames = info.dataBytes / (info.channels * 2)
        val durationMs = frames * 1000 / info.sampleRate
        var toPublish = wav
        var extension = "wav"
        var mimeType = "audio/x-wav"
        if (asM4a) {
            // In the cache folder: if the app is killed mid-encode, Android clears it in time.
            val encoded = File(context.cacheDir, "encode-${wav.nameWithoutExtension}.tmp")
            val ok = withContext(Dispatchers.Default) {
                try {
                    FilePcmSource(wav, info.channels, frames, Wav.HEADER_BYTES.toLong()).use { source ->
                        val renderer = AudioRenderer(AudioEditor.initial(info.sampleRate, info.channels, frames), source)
                        encoder.writeM4a(renderer, info.sampleRate, info.channels, bitrateKbps * 1000, encoded) {}
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    false
                } catch (_: IllegalStateException) {
                    // The phone's AAC encoder failed.
                    false
                } catch (_: IllegalArgumentException) {
                    false
                }
            }
            // The recording matters more than its format.
            if (ok) {
                toPublish = encoded
                extension = "m4a"
                mimeType = "audio/mp4"
            } else {
                encoded.delete()
            }
        }
        val result = publish(toPublish, name, extension, mimeType, isVideo = false, durationMs = durationMs)
        withContext(Dispatchers.IO) {
            if (toPublish != wav) toPublish.delete()
            if (result != null) wav.delete()
        }
        return result
    }

    /** Saves a finished MP4 recording. */
    suspend fun saveVideo(mp4: File, name: String, durationMs: Long): SavedRecording? {
        val result = publish(mp4, name, "mp4", "video/mp4", isVideo = true, durationMs = durationMs)
        if (result != null) withContext(Dispatchers.IO) { mp4.delete() }
        return result
    }

    private suspend fun publish(file: File, name: String, extension: String, mimeType: String, isVideo: Boolean, durationMs: Long): SavedRecording? {
        val base = FileNames.sanitize(name)
        if (output.hasDefaultLocation) {
            return when (val published = output.publish(file, "$base.$extension", isVideo = isVideo, mimeType = mimeType, destination = null)) {
                is PublishResult.Saved -> SavedRecording(published.uri, published.name, output.defaultFolder(isVideo), durationMs, inLibrary = true)
                is PublishResult.Failed -> null
            }
        }
        // Before Android 10 an app cannot add to Music or Movies without a storage permission;
        // the file goes to Drifter's own folder on shared storage, which file managers show.
        return withContext(Dispatchers.IO) {
            val folder = context.getExternalFilesDir(if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC)
            val taken = folder?.list().orEmpty().toSet()
            val destination = folder?.let { File(it, FileNames.unique(base, extension, taken)) }
            try {
                if (destination == null) {
                    null
                } else {
                    file.copyTo(destination)
                    SavedRecording(Uri.fromFile(destination).toString(), destination.name, destination.parent.orEmpty(), durationMs, inLibrary = false)
                }
            } catch (_: IOException) {
                null
            }
        }
    }
}
