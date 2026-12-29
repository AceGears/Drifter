package com.acegears.drifter.core.common

/** How much of the phone's video library Drifter has been allowed to see. */
enum class MediaAccess {
    NONE,

    /** Android 14 and later: only the videos the user picked in Android's own chooser. */
    SELECTED,
    ALL,
    ;

    companion object {
        // Spelled out: this module knows nothing of Android, and the names are part of its contract.
        private const val READ_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
        private const val READ_VIDEO = "android.permission.READ_MEDIA_VIDEO"
        private const val READ_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        private const val ANDROID_13 = 33
        private const val ANDROID_14 = 34

        /**
         * What to ask Android for, full access first. From Android 14 the second one is
         * what lets the user choose some videos instead; asking again with both shows
         * Android's chooser again.
         */
        fun videoPermissions(sdk: Int): List<String> = when {
            sdk >= ANDROID_14 -> listOf(READ_VIDEO, READ_SELECTED)
            sdk >= ANDROID_13 -> listOf(READ_VIDEO)
            else -> listOf(READ_STORAGE)
        }

        /** The access that the [granted] permissions amount to on Android version [sdk]. */
        fun ofVideos(sdk: Int, granted: Set<String>): MediaAccess = when {
            videoPermissions(sdk).first() in granted -> ALL
            sdk >= ANDROID_14 && READ_SELECTED in granted -> SELECTED
            else -> NONE
        }
    }
}
