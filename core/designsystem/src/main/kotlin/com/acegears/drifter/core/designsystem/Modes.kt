package com.acegears.drifter.core.designsystem

import androidx.compose.ui.graphics.vector.ImageVector
import com.acegears.drifter.core.model.AppMode

/** Display name of a primary mode. */
val AppMode.label: String
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> "Music Player"
        AppMode.MUSIC_EDITOR -> "Music Editor"
        AppMode.VIDEO_PLAYER -> "Video Player"
        AppMode.VIDEO_EDITOR -> "Video Editor"
    }

/** Short label used under the navigation icons. */
val AppMode.shortLabel: String
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> "Music"
        AppMode.MUSIC_EDITOR -> "Audio edit"
        AppMode.VIDEO_PLAYER -> "Video"
        AppMode.VIDEO_EDITOR -> "Video edit"
    }

val AppMode.icon: ImageVector
    get() = when (this) {
        AppMode.MUSIC_PLAYER -> DrifterIcons.ModeMusic
        AppMode.MUSIC_EDITOR -> DrifterIcons.ModeMusicEdit
        AppMode.VIDEO_PLAYER -> DrifterIcons.ModeVideo
        AppMode.VIDEO_EDITOR -> DrifterIcons.ModeVideoEdit
    }
