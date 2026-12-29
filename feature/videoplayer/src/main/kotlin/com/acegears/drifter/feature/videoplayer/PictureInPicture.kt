package com.acegears.drifter.feature.videoplayer

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the activity is currently shown as a picture-in-picture window. Set by the activity. */
@Singleton
class PictureInPictureState @Inject constructor() {
    val active = MutableStateFlow(false)

    /**
     * Where the video is in the window, in pixels, while the player shows it. Android grows
     * and shrinks the floating window out of and into this rectangle instead of the whole
     * screen. Null when no video is shown.
     */
    @Volatile var sourceRect: Rect? = null
}

/** Picture-in-picture for the video player: the small floating window Android provides. */
object VideoPip {
    /** Sent by the play/pause button drawn on the floating window. Delivered inside this app only. */
    const val ACTION_TOGGLE_PLAYBACK = "com.acegears.drifter.video.action.PIP_TOGGLE_PLAYBACK"

    fun isSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /**
     * What the floating window looks like: the video's proportions and one play/pause button.
     * With [autoEnter] (Android 12 and later) the system shrinks the player into the window
     * by itself when the user goes home.
     */
    fun params(
        context: Context,
        width: Int,
        height: Int,
        isPlaying: Boolean,
        autoEnter: Boolean,
        sourceRect: Rect? = null,
    ): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
        if (sourceRect != null && !sourceRect.isEmpty) builder.setSourceRectHint(sourceRect)
        if (width > 0 && height > 0) {
            // Android refuses windows more elongated than about 2.39:1.
            val ratio = (width.toFloat() / height).coerceIn(MIN_RATIO, MAX_RATIO)
            builder.setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        }
        val toggle = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_TOGGLE_PLAYBACK).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val label = if (isPlaying) "Pause" else "Play"
        val icon = Icon.createWithResource(context, if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        builder.setActions(listOf(RemoteAction(icon, label, label, toggle)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    /** Shrinks the activity into the floating window. False when the device or its settings refuse. */
    fun enter(activity: Activity, width: Int, height: Int, isPlaying: Boolean, sourceRect: Rect? = null): Boolean {
        if (!isSupported(activity)) return false
        return try {
            activity.enterPictureInPictureMode(params(activity, width, height, isPlaying, autoEnter = false, sourceRect = sourceRect))
        } catch (_: IllegalStateException) {
            // Picture-in-picture switched off for Drifter in system settings, or the activity is not resumed.
            false
        }
    }

    private const val MIN_RATIO = 1f / 2.35f
    private const val MAX_RATIO = 2.35f
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
