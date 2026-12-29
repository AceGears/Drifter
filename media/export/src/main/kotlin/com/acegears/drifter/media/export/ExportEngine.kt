package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaCodec
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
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
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipLook
import com.acegears.drifter.core.common.ClipSound
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.FrameSize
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
     * what the file holds, and an untouched clip can be copied without re-encoding.
     * Several clips are a sequence whose tracks are stated, so that a clip without sound
     * (muted, or a file that has none) becomes silence instead of failing the join.
     */
    private fun begin(transformer: Transformer, project: Project, audioOnly: Boolean, path: String) {
        val silenceAll = !audioOnly && !project.video.includeAudio
        // Several clips, or a chosen shape: every clip is fitted into one picture size.
        val canvas = if (audioOnly) null else ExportPlan.canvas(project)
        val single = project.clips.singleOrNull()
        if (single != null) {
            transformer.start(edited(single, project, audioOnly, silenceAll, canvas), path)
            return
        }
        val carriesSound = !silenceAll && project.clips.any { !it.muted }
        val tracks = when {
            audioOnly -> setOf(C.TRACK_TYPE_AUDIO)
            carriesSound -> setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
            else -> setOf(C.TRACK_TYPE_VIDEO)
        }
        val sequence = EditedMediaItemSequence.Builder(tracks)
        project.clips.forEach { clip ->
            if (audioOnly && clip.muted) {
                // A muted clip in a sound-only export is that much silence.
                sequence.addGap(clip.durationMs * 1000)
            } else {
                sequence.addItem(edited(clip, project, audioOnly, silenceAll, canvas))
            }
        }
        val composition = Composition.Builder(sequence.build())
        // Joined clips must share one colour format. Bright (HDR) pictures are brought to the
        // standard range so that they can sit beside ordinary ones.
        if (!audioOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            composition.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        }
        transformer.start(composition.build(), path)
    }

    private fun edited(clip: Clip, project: Project, audioOnly: Boolean, silenceAll: Boolean, canvas: FrameSize?): EditedMediaItem {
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
        // Transformer changes the sound's speed with the picture's; its pitch rises and falls with it.
        if (clip.speed != 1f) edited.setSpeed(ConstantSpeed(clip.speed))
        val silent = clip.muted || (!audioOnly && silenceAll)
        val sound: List<AudioProcessor> = if (silent || ClipSound.isUntouched(clip)) emptyList() else listOf(ClipGainProcessor(clip))
        val picture = ArrayList<Effect>()
        if (audioOnly) {
            edited.setRemoveVideo(true)
        } else {
            if (silent) edited.setRemoveAudio(true)
            picture += look(clip)
            val shortSide = project.video.shortSide
            when {
                // Fitted whole inside the canvas: bars at the sides or top and bottom, nothing cropped.
                canvas != null -> picture += Presentation.createForWidthAndHeight(canvas.width, canvas.height, Presentation.LAYOUT_SCALE_TO_FIT)
                shortSide > 0 && shortSide < min(clip.width, clip.height) -> picture += Presentation.createForShortSide(shortSide)
            }
        }
        if (sound.isNotEmpty() || picture.isNotEmpty()) edited.setEffects(Effects(sound, picture))
        return edited.build()
    }

    /** A clip's own picture changes, in the order [ClipLook] fixes: crop, then flips, then the turn. */
    private fun look(clip: Clip): List<Effect> {
        val effects = ArrayList<Effect>()
        if (clip.crop != CropRect.FULL) {
            val edges = ClipLook.cropEdges(clip.crop)
            effects += Crop(edges.left, edges.right, edges.bottom, edges.top)
        }
        if (clip.quarterTurns != 0 || clip.flipHorizontal || clip.flipVertical) {
            // One transformation scales first and turns second; a flip is a scale of minus one.
            effects += ScaleAndRotateTransformation.Builder()
                .setScale(if (clip.flipHorizontal) -1f else 1f, if (clip.flipVertical) -1f else 1f)
                .setRotationDegrees(ClipLook.counterClockwiseDegrees(clip))
                .build()
        }
        return effects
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
