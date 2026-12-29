package com.acegears.drifter.media.export

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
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
import com.acegears.drifter.core.common.VideoCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExportOutcome {
    data class Done(val sizeBytes: Long, val durationMs: Long) : ExportOutcome

    /** [message] says what went wrong in words for the user. */
    data class Failed(val message: String) : ExportOutcome
}

/**
 * Turns a project into one media file with Media3's Transformer: the clips in order, each cut
 * to its used part, resized and re-encoded as the project's export settings ask. Sources are
 * opened for reading only; the result goes to the path it is given. Nothing is added to the
 * picture or the sound: no logo, no watermark.
 *
 * Where a track needs no change (same codec, same size, no cut), Transformer copies it
 * without re-encoding.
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
            val finished = CompletableDeferred<ExportOutcome>()
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finished.complete(ExportOutcome.Done(exportResult.fileSizeBytes, exportResult.durationMs))
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    finished.complete(ExportOutcome.Failed(describe(exportException)))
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
                transformer.start(composition(project, audioOnly), output.absolutePath)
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

    private fun composition(project: Project, audioOnly: Boolean): Composition {
        val silenceAll = !audioOnly && !project.video.includeAudio
        val someMuted = !audioOnly && !silenceAll && project.clips.any { it.muted }
        val items = project.clips.map { clip ->
            val media = MediaItem.Builder().setUri(clip.sourceUri)
            // Only a clip that is really cut gets a cut; an untouched clip can then be copied as it is.
            if (clip.startMs > 0 || clip.endMs < clip.sourceDurationMs) {
                media.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.startMs)
                        .setEndPositionMs(if (clip.endMs >= clip.sourceDurationMs) C.TIME_END_OF_SOURCE else clip.endMs)
                        .build(),
                )
            }
            val edited = EditedMediaItem.Builder(media.build())
            if (audioOnly) {
                edited.setRemoveVideo(true)
            } else {
                if (silenceAll || clip.muted) edited.setRemoveAudio(true)
                val shortSide = project.video.shortSide
                if (shortSide > 0 && shortSide < min(clip.width, clip.height)) {
                    edited.setEffects(Effects(emptyList(), listOf<Effect>(Presentation.createForShortSide(shortSide))))
                }
            }
            edited.build()
        }
        val sequence = EditedMediaItemSequence.Builder(items)
        // A muted clip among clips with sound: the sequence must still carry one audio track,
        // so silence is generated for the muted ones.
        if (someMuted && project.clips.any { !it.muted }) sequence.experimentalSetForceAudioTrack(true)
        return Composition.Builder(sequence.build()).build()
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
