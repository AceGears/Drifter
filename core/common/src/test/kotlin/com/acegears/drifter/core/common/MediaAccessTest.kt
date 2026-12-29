package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaAccessTest {
    private val video = "android.permission.READ_MEDIA_VIDEO"
    private val selected = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    private val storage = "android.permission.READ_EXTERNAL_STORAGE"

    @Test fun whatIsAskedForFollowsTheAndroidVersion() {
        assertEquals(listOf(storage), MediaAccess.videoPermissions(sdk = 26))
        assertEquals(listOf(storage), MediaAccess.videoPermissions(sdk = 32))
        assertEquals(listOf(video), MediaAccess.videoPermissions(sdk = 33))
        // From Android 14 the user may pick some videos instead of allowing all.
        assertEquals(listOf(video, selected), MediaAccess.videoPermissions(sdk = 34))
        assertEquals(listOf(video, selected), MediaAccess.videoPermissions(sdk = 37))
    }

    @Test fun allowingEverythingIsFullAccessOnEveryVersion() {
        for (sdk in listOf(26, 33, 34, 37)) {
            val granted = MediaAccess.videoPermissions(sdk).take(1).toSet()
            assertEquals(MediaAccess.ALL, MediaAccess.ofVideos(sdk, granted))
        }
    }

    @Test fun choosingSomeVideosIsPartialAccessFromAndroid14() {
        assertEquals(MediaAccess.SELECTED, MediaAccess.ofVideos(34, setOf(selected)))
        assertEquals(MediaAccess.SELECTED, MediaAccess.ofVideos(36, setOf(selected)))
        // Both granted is everything: the full permission wins.
        assertEquals(MediaAccess.ALL, MediaAccess.ofVideos(34, setOf(video, selected)))
    }

    @Test fun nothingGrantedOrTheWrongPermissionIsNoAccess() {
        assertEquals(MediaAccess.NONE, MediaAccess.ofVideos(34, emptySet()))
        assertEquals(MediaAccess.NONE, MediaAccess.ofVideos(33, emptySet()))
        // Before Android 14 there is no such thing as a selection.
        assertEquals(MediaAccess.NONE, MediaAccess.ofVideos(33, setOf(selected)))
        // The old storage permission means nothing on Android 13 and later.
        assertEquals(MediaAccess.NONE, MediaAccess.ofVideos(33, setOf(storage)))
        assertEquals(MediaAccess.NONE, MediaAccess.ofVideos(26, setOf(video)))
    }
}
