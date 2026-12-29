package com.acegears.drifter.media.export

import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipLook
import com.acegears.drifter.core.common.ClipSound
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.FrameSize
import com.acegears.drifter.core.common.Project
import kotlin.math.min

/**
 * A project's clips as Media3 describes edited media. The export and the editor's preview
 * both build their clips here, so that what is previewed is what is exported: the same cut,
 * speed, loudness, crop, flips and turn, in the same order.
 */
internal object ProjectComposition {

    /**
     * One clip. [canvas] is the picture size every clip is fitted into, or null when the clip
     * keeps its own. [forPlayer] adds the source's length, which a player must be told and
     * an export reads from the file.
     */
    fun edited(
        clip: Clip,
        project: Project,
        audioOnly: Boolean,
        silenceAll: Boolean,
        canvas: FrameSize?,
        forPlayer: Boolean = false,
    ): EditedMediaItem {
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
        if (forPlayer) edited.setDurationUs(clip.sourceDurationMs.coerceAtLeast(1) * 1000)
        // The sound's speed changes with the picture's; its pitch rises and falls with it.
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

    /**
     * The whole project for the editor's preview, every clip fitted into [frame]. The export's
     * choices of file (sound only, no sound, size, codec) do not apply: a preview always has
     * the picture, and the sound of every clip that is not muted.
     */
    fun preview(project: Project, frame: FrameSize): Composition {
        val carriesSound = project.clips.any { !it.muted }
        val tracks = if (carriesSound) setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO) else setOf(C.TRACK_TYPE_VIDEO)
        val sequence = EditedMediaItemSequence.Builder(tracks)
        project.clips.forEach { clip ->
            sequence.addItem(edited(clip, project, audioOnly = false, silenceAll = false, canvas = frame, forPlayer = true))
        }
        val composition = Composition.Builder(sequence.build())
        // As in a joined export: bright (HDR) pictures are brought to the standard range.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            composition.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        }
        return composition.build()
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
}
