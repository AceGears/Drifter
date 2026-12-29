package com.acegears.drifter.media.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import com.acegears.drifter.core.common.ClipText
import kotlin.math.ceil
import kotlin.math.min

/**
 * Draws one of a clip's texts over the picture, in an export and in the preview. The words
 * are drawn once, at the size the frame turns out to have (a line's height is a fraction of
 * the frame's), with a soft edge of the opposite brightness so that they can be read on any
 * picture. Outside its time the text is there but wholly transparent.
 *
 * [clipStartUs] is where the clip starts in the project, because the time an effect is given
 * is the time in the whole project and a text's times are counted from its clip's start.
 * The words are the user's own: they are drawn, never logged.
 */
internal class ClipTextOverlay(private val text: ClipText, private val clipStartUs: Long) : BitmapOverlay() {
    private var frame = Size(0, 0)
    private var drawn: Bitmap? = null

    // Media3 places an overlay by a point of the frame measured from its middle, y upwards.
    private val anchorX = (text.x * 2 - 1).coerceIn(-1f, 1f)
    private val anchorY = (1 - text.y * 2).coerceIn(-1f, 1f)
    private val shown: OverlaySettings = StaticOverlaySettings.Builder().setBackgroundFrameAnchor(anchorX, anchorY).build()
    private val hidden: OverlaySettings = StaticOverlaySettings.Builder().setBackgroundFrameAnchor(anchorX, anchorY).setAlphaScale(0f).build()

    override fun configure(videoSize: Size) {
        if (videoSize != frame) {
            frame = videoSize
            drawn = null
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap = drawn ?: draw().also { drawn = it }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (text.showsAtUs(presentationTimeUs - clipStartUs)) shown else hidden

    override fun release() {
        super.release()
        drawn = null
    }

    private fun draw(): Bitmap {
        val frameWidth = if (frame.width > 0) frame.width else FALLBACK_WIDTH
        val frameHeight = if (frame.height > 0) frame.height else FALLBACK_HEIGHT
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = (text.size * frameHeight).coerceAtLeast(MIN_TEXT_PX)
            color = text.colour
            val dark = Color.luminance(text.colour) < DARK_BELOW
            setShadowLayer(textSize * EDGE, 0f, 0f, if (dark) EDGE_FOR_DARK else EDGE_FOR_LIGHT)
        }
        // Lines the user made are kept; a line too long for the frame is wrapped inside it.
        val widest = text.words.lines().maxOf { paint.measureText(it) }
        val width = min(ceil(widest).toInt() + 1, (frameWidth * WIDEST_PART_OF_FRAME).toInt()).coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text.words, 0, text.words.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        // Room for the soft edge all round.
        val margin = ceil(paint.textSize * EDGE * 2).toInt()
        val bitmap = Bitmap.createBitmap(layout.width + margin * 2, layout.height + margin * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(margin.toFloat(), margin.toFloat())
        layout.draw(canvas)
        return bitmap
    }

    private companion object {
        const val FALLBACK_WIDTH = 1280
        const val FALLBACK_HEIGHT = 720
        const val MIN_TEXT_PX = 4f
        const val WIDEST_PART_OF_FRAME = 0.94f
        const val EDGE = 0.1f
        const val DARK_BELOW = 0.3f
        const val EDGE_FOR_LIGHT = 0xC0000000.toInt()
        const val EDGE_FOR_DARK = 0xC0FFFFFF.toInt()
    }
}
