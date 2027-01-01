package com.acegears.drifter.media.export

import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipLook
import com.acegears.drifter.core.common.ClipSound
import com.acegears.drifter.core.common.ClipText
import com.acegears.drifter.core.common.CropRect
import com.acegears.drifter.core.common.FrameSize
import com.acegears.drifter.core.common.PictureFade
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.Timeline
import com.acegears.drifter.core.common.Transitions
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
     * an export reads from the file. [fade] is what the transitions round the clip do to its
     * picture, and [startMs] where the clip starts on the timeline, which is the clock the
     * fade is drawn by. [soundTail] puts silence after the clip's sound for the encoder's sake
     * ([TailSilenceProcessor]): for a clip that is exported by itself, never for the preview.
     */
    fun edited(
        clip: Clip,
        project: Project,
        audioOnly: Boolean,
        silenceAll: Boolean,
        canvas: FrameSize?,
        forPlayer: Boolean = false,
        fade: PictureFade = PictureFade.NONE,
        startMs: Long = 0,
        soundTail: Boolean = false,
    ): EditedMediaItem {
        val media = MediaItem.Builder().setUri(clip.sourceUri)
        // Only a clip that is really cut gets a cut.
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
        val sound = ArrayList<AudioProcessor>()
        if (!silent) {
            if (!ClipSound.isUntouched(clip)) sound += ClipGainProcessor(clip)
            // Last: the silence follows the sound as it leaves the clip.
            if (soundTail) sound += TailSilenceProcessor()
        }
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
            // Last, so that the bars round a fitted picture go into the colour with it.
            if (!fade.isNone) picture += PictureFadeEffect(fade, startMs * 1000, clip.durationMs * 1000)
            // Over everything else, in the frame's own measure: a text is not faded by a transition.
            if (clip.texts.isNotEmpty()) {
                picture += OverlayEffect(clip.texts.map<ClipText, TextureOverlay> { ClipTextOverlay(it, startMs * 1000) })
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
        val fades = Transitions.pictureFades(project)
        val starts = Timeline.starts(project)
        project.clips.forEachIndexed { index, clip ->
            sequence.addItem(
                edited(clip, project, audioOnly = false, silenceAll = false, canvas = frame, forPlayer = true, fade = fades[index], startMs = starts[index]),
            )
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

/**
 * Draws a clip's transitions: every colour of a frame is scaled towards black, or moved
 * towards white, by the shade [PictureFade.shadeAt] gives for that moment.
 *
 * The time an effect is given is the frame's time in the whole project, in an export and in
 * the preview alike (checked in Media3 1.11.2: Transformer adds the length of the clips
 * before, and the player says its frames are "relative to the start of a composition"), so
 * the clip's own start, [startUs], is taken off first.
 */
internal class PictureFadeEffect(private val fade: PictureFade, private val startUs: Long, private val lengthUs: Long) : RgbMatrix {
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val shade = fade.shadeAt(presentationTimeUs - startUs, lengthUs)
        val keep = 1f - shade.amount
        val add = if (shade.white) shade.amount else 0f
        // Column by column, as OpenGL reads it: the last column is added to every colour.
        return floatArrayOf(
            keep, 0f, 0f, 0f,
            0f, keep, 0f, 0f,
            0f, 0f, keep, 0f,
            add, add, add, 1f,
        )
    }
}
