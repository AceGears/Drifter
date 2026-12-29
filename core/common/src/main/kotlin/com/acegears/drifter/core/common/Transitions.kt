package com.acegears.drifter.core.common

import kotlin.math.min

/** The ways the picture can get from one clip to the next. */
enum class TransitionKind(val label: String) {
    CUT("Cut"),
    FADE_BLACK("Fade through black"),
    FADE_WHITE("Fade through white"),
}

/**
 * How the picture gets from a clip to the one after it. [durationMs] is the whole of it: at
 * a join, half is the end of one clip and half the start of the next; after the last clip
 * all of it is the end of the project.
 */
data class Transition(val kind: TransitionKind = TransitionKind.CUT, val durationMs: Long = 0) {
    companion object {
        val CUT = Transition()
        const val MIN_MS = 200L
        const val MAX_MS = 4_000L
    }
}

/** How far a frame has gone into a colour: 0 is the picture alone, 1 the colour alone. */
data class Shade(val amount: Float, val white: Boolean) {
    companion object {
        val NONE = Shade(0f, white = false)
    }
}

/**
 * What the transitions round one clip do to its picture: it comes out of a colour for
 * [inMs] at its start and goes into one for [outMs] at its end.
 */
data class PictureFade(val inMs: Long = 0, val inWhite: Boolean = false, val outMs: Long = 0, val outWhite: Boolean = false) {
    val isNone: Boolean get() = inMs <= 0 && outMs <= 0

    /**
     * The shade of the frame [intoClipUs] after the clip's start on the timeline, in a clip
     * [lengthUs] long. A frame a little before the start or after the end takes the nearest
     * edge's shade: an export's clock can be a frame out.
     */
    fun shadeAt(intoClipUs: Long, lengthUs: Long): Shade {
        val into = intoClipUs.coerceIn(0, lengthUs.coerceAtLeast(0))
        val fadeIn = inMs * 1000
        val fadeOut = outMs * 1000
        return when {
            fadeIn > 0 && into < fadeIn -> Shade(1f - into.toFloat() / fadeIn, inWhite)
            fadeOut > 0 && into > lengthUs - fadeOut -> Shade(((into - (lengthUs - fadeOut)).toFloat() / fadeOut).coerceAtMost(1f), outWhite)
            else -> Shade.NONE
        }
    }

    companion object {
        val NONE = PictureFade()
    }
}

/** What a project's transitions mean for each of its clips. */
object Transitions {
    /**
     * For every clip, in order, the fade at its start and at its end. A side of a transition
     * never takes more than half of the clip it is on, so a clip's two fades cannot meet.
     */
    fun pictureFades(project: Project): List<PictureFade> {
        val clips = project.clips
        // The time each transition takes on either side of its join.
        val sides = clips.indices.map { index ->
            val transition = clips[index].transitionAfter
            when {
                transition.kind == TransitionKind.CUT -> 0L
                index == clips.lastIndex -> min(transition.durationMs, clips[index].durationMs / 2)
                else -> min(transition.durationMs / 2, min(clips[index].durationMs, clips[index + 1].durationMs) / 2)
            }
        }
        return clips.indices.map { index ->
            val fadeIn = if (index > 0) sides[index - 1] else 0L
            val fadeOut = sides[index]
            PictureFade(
                inMs = fadeIn,
                inWhite = fadeIn > 0 && clips[index - 1].transitionAfter.kind == TransitionKind.FADE_WHITE,
                outMs = fadeOut,
                outWhite = fadeOut > 0 && clips[index].transitionAfter.kind == TransitionKind.FADE_WHITE,
            )
        }
    }
}
