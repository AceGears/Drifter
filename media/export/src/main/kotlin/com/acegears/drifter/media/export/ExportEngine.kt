package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaCodec
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.Timeline
import com.acegears.drifter.core.common.Transitions
import com.acegears.drifter.core.common.VideoCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExportOutcome {
    /** [note] is something the user should know about a file that was made all the same; empty when there is nothing. */
    data class Done(val sizeBytes: Long, val durationMs: Long, val note: String = "") : ExportOutcome

    /** [message] says what went wrong in words for the user. */
    /**
     * [message] is for the user. [technical] is what the encoder library said (its error's
     * name and causes), for tests and for whoever looks into a failure; it is not shown,
     * stored or logged.
     */
    data class Failed(val message: String, val technical: String = "") : ExportOutcome
}

/**
 * Turns a project into one media file with Media3's Transformer: the clips in order, each cut
 * to its used part, given its own speed, loudness, crop, flips and turn, resized and
 * re-encoded as the project's export settings ask. Several
 * clips are fitted into one picture size (see [ExportPlan.canvas]). Sources are
 * opened for reading only; the result goes to the path it is given. Nothing is added to the
 * picture or the sound: no logo, no watermark.
 *
 * Picture and sound are always encoded anew, also where nothing was changed: a bit rate is
 * asked for in every export, and that alone makes Transformer encode (read in Media3 1.11.2:
 * `DefaultEncoderFactory.audioNeedsEncoding` and `videoNeedsEncoding`). Nothing is copied
 * as it is in the source.
 *
 * The sound is followed by a little silence ([TailSilenceProcessor]), because before Android
 * 16 the phone's AAC encoder keeps the last of what it was given to itself.
 */
class ExportEngine @Inject constructor(@param:ApplicationContext private val context: Context) {

    /**
     * Runs the export and returns how it ended. [onProgress] gets 0–100 while that is known.
     * Cancelling the calling coroutine stops the export.
     */
    suspend fun run(project: Project, output: File, onProgress: (Int) -> Unit): ExportOutcome =
        // Transformer must be created and driven from one thread with a looper: the main thread.
        withContext(Dispatchers.Main) {
            val audioOnly = project.output == ExportOutput.AUDIO_ONLY
            if (audioOnly && project.clips.all { it.muted }) {
                return@withContext ExportOutcome.Failed("Every clip is muted, so there is no sound to export.")
            }
            val finished = CompletableDeferred<ExportOutcome>()
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finished.complete(ExportOutcome.Done(exportResult.fileSizeBytes, exportResult.approximateDurationMs))
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    finished.complete(ExportOutcome.Failed(describe(exportException), technical(exportException)))
                }
            }
            val encoders = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(ExportPlan.videoBitrate(project)).build())
                .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(project.audio.bitrateKbps * 1000).build())
                // If the device's encoder cannot do exactly what is asked (size, bitrate), use the nearest it can.
                .setEnableFallback(true)
                .build()
            val builder = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoders)
                .addListener(listener)
            if (!audioOnly) {
                builder.setVideoMimeType(if (project.video.codec == VideoCodec.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            }
            val transformer = builder.build()
            try {
                begin(transformer, project, audioOnly, output.absolutePath)
            } catch (error: IllegalStateException) {
                return@withContext ExportOutcome.Failed("The export could not be started (${error.message ?: "unknown reason"}).")
            } catch (error: IllegalArgumentException) {
                return@withContext ExportOutcome.Failed("These clips cannot be combined into one file (${error.message ?: "unknown reason"}).")
            }
            coroutineScope {
                val ticker = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress.coerceIn(0, 100))
                        delay(PROGRESS_EVERY_MS)
                    }
                }
                try {
                    finished.await()
                } finally {
                    ticker.cancel()
                    // Reached by cancellation: stop the encoders. The caller removes the partial file.
                    if (!finished.isCompleted) transformer.cancel()
                }
            }
        }

    /**
     * Hands the project to Transformer. One clip is given as it is: its own tracks decide
     * what the file holds. Several clips are a sequence whose tracks are stated, so that a
     * clip without sound (muted, or a file that has none) becomes silence instead of failing
     * the join.
     *
     * Where the silence after the sound goes (read in Media3 1.11.2): one clip carries it
     * among its own sound processors, whose last output is taken up before the clip counts as
     * ended (`AudioGraphInput`); joined clips get it once, after all of them, through the
     * composition's processors, which the mixed sound passes last and whose end is the
     * sound's end (`AudioGraph`).
     */
    private fun begin(transformer: Transformer, project: Project, audioOnly: Boolean, path: String) {
        val silenceAll = !audioOnly && !project.video.includeAudio
        // Several clips, or a chosen shape: every clip is fitted into one picture size.
        val canvas = if (audioOnly) null else ExportPlan.canvas(project)
        val fades = Transitions.pictureFades(project)
        val starts = Timeline.starts(project)
        val single = project.clips.singleOrNull()
        if (single != null) {
            transformer.start(ProjectComposition.edited(single, project, audioOnly, silenceAll, canvas, fade = fades[0], soundTail = true), path)
            return
        }
        val carriesSound = !silenceAll && project.clips.any { !it.muted }
        val tracks = when {
            audioOnly -> setOf(C.TRACK_TYPE_AUDIO)
            carriesSound -> setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
            else -> setOf(C.TRACK_TYPE_VIDEO)
        }
        val sequence = EditedMediaItemSequence.Builder(tracks)
        project.clips.forEachIndexed { index, clip ->
            if (audioOnly && clip.muted) {
                // A muted clip in a sound-only export is that much silence.
                sequence.addGap(clip.durationMs * 1000)
            } else {
                sequence.addItem(ProjectComposition.edited(clip, project, audioOnly, silenceAll, canvas, fade = fades[index], startMs = starts[index]))
            }
        }
        val composition = Composition.Builder(sequence.build())
        if (C.TRACK_TYPE_AUDIO in tracks) composition.setEffects(Effects(listOf(TailSilenceProcessor()), emptyList()))
        // Joined clips must share one colour format. Bright (HDR) pictures are brought to the
        // standard range so that they can sit beside ordinary ones.
        if (!audioOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            composition.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        }
        transformer.start(composition.build(), path)
    }

    private fun technical(error: ExportException): String = buildString {
        append(error.errorCodeName)
        // For a codec failure the library's own message names the codec and the format.
        error.message?.let { append(" (").append(it.take(400)).append(')') }
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth < 4) {
            append(" <- ").append(cause.javaClass.simpleName)
            cause.message?.let { append(": ").append(it.take(160)) }
            if (cause is MediaCodec.CodecException) {
                append(" [code ").append(cause.errorCode)
                append(", ").append(cause.diagnosticInfo)
                if (cause.isTransient) append(", transient")
                if (cause.isRecoverable) append(", recoverable")
                append(']')
            }
            // Where it was thrown: class, function and line only, nothing of the user's.
            if (cause.cause == null || depth == 3) {
                cause.stackTrace.take(3).forEach { at ->
                    append(" @ ").append(at.className.substringAfterLast('.')).append('.').append(at.methodName).append(':').append(at.lineNumber)
                }
            }
            cause = cause.cause
            depth++
        }
    }

    private fun describe(error: ExportException): String = when (error.errorCode) {
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_NO_PERMISSION,
        ExportException.ERROR_CODE_IO_UNSPECIFIED,
        ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        -> "A source file could not be read. It may have been moved or deleted."
        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_DECODING_FAILED,
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> "This device cannot decode the picture or sound format of a source file."
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
        -> "This device's encoder could not produce this format or size. Try H.264, or a smaller size."
        ExportException.ERROR_CODE_MUXING_FAILED,
        ExportException.ERROR_CODE_MUXING_TIMEOUT,
        ExportException.ERROR_CODE_MUXING_APPEND,
        -> "The output file could not be written. Check that there is free storage."
        else -> "The export failed (${error.errorCodeName})."
    }

    private companion object {
        const val PROGRESS_EVERY_MS = 500L
    }
}
