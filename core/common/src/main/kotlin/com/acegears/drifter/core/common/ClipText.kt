package com.acegears.drifter.core.common

/**
 * Words drawn over a clip's picture. [fromMs] and [toMs] are times on the timeline counted
 * from the clip's start; [x] and [y] are where the middle of the words is, as fractions of
 * the frame from its top left corner; [size] is the height of a line as a fraction of the
 * frame's height; [colour] is 0xAARRGGBB.
 */
data class ClipText(
    val id: String,
    val words: String,
    val fromMs: Long = 0,
    val toMs: Long = Long.MAX_VALUE,
    val x: Float = 0.5f,
    val y: Float = DEFAULT_Y,
    val size: Float = DEFAULT_SIZE,
    val colour: Int = WHITE,
) {
    /** Whether the text is shown [intoClipUs] microseconds after its clip starts. */
    fun showsAtUs(intoClipUs: Long): Boolean = intoClipUs >= fromMs * 1000 && intoClipUs < toMs.coerceAtMost(Long.MAX_VALUE / 1000) * 1000

    companion object {
        const val MAX_WORDS = 200
        const val MAX_PER_CLIP = 8
        const val MIN_MS = 200L
        const val MIN_SIZE = 0.03f
        const val MAX_SIZE = 0.3f
        const val DEFAULT_SIZE = 0.08f
        const val DEFAULT_Y = 0.85f
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val YELLOW = 0xFFFFEB3B.toInt()
        const val RED = 0xFFE53935.toInt()
        const val GREEN = 0xFF43A047.toInt()
        const val BLUE = 0xFF1E88E5.toInt()

        /** The colours offered, each with its name. */
        val COLOURS: List<Pair<String, Int>> = listOf(
            "White" to WHITE,
            "Black" to BLACK,
            "Yellow" to YELLOW,
            "Red" to RED,
            "Green" to GREEN,
            "Blue" to BLUE,
        )
    }
}

object ClipTexts {
    /** Brings a text's words, times, place and size inside what a clip [clipMs] long allows. */
    fun sanitize(text: ClipText, clipMs: Long): ClipText {
        val shortest = ClipText.MIN_MS.coerceAtMost(clipMs.coerceAtLeast(1))
        val from = text.fromMs.coerceIn(0, (clipMs - shortest).coerceAtLeast(0))
        val repaired = text.copy(
            words = text.words.trim().take(ClipText.MAX_WORDS),
            fromMs = from,
            toMs = text.toMs.coerceIn(from + shortest, (from + shortest).coerceAtLeast(clipMs)),
            x = if (text.x.isNaN()) 0.5f else text.x.coerceIn(0f, 1f),
            y = if (text.y.isNaN()) ClipText.DEFAULT_Y else text.y.coerceIn(0f, 1f),
            size = if (text.size.isNaN()) ClipText.DEFAULT_SIZE else text.size.coerceIn(ClipText.MIN_SIZE, ClipText.MAX_SIZE),
        )
        return if (repaired == text) text else repaired
    }
}
