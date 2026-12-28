@file:OptIn(UnstableApi::class)

package com.acegears.drifter.media.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.acegears.drifter.core.model.Track

internal const val EXTRA_DURATION_MS = "com.acegears.drifter.DURATION_MS"

/**
 * Builds the Media3 item for a track. The media id is the library track id. The URI is also
 * put in the request metadata because a controller's items lose their local configuration on
 * the way to the session; the service restores it from there.
 */
fun Track.toMediaItem(): MediaItem {
    val contentUri = Uri.parse(uri)
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist.ifEmpty { null })
        .setAlbumTitle(album.ifEmpty { null })
        .setAlbumArtist(albumArtist.ifEmpty { null })
        .setGenre(genre.ifEmpty { null })
        .setArtworkUri(if (artworkUri.isEmpty()) null else Uri.parse(artworkUri))
        .setTrackNumber(trackNumber.takeIf { it > 0 })
        .setDiscNumber(discNumber.takeIf { it > 0 })
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .setExtras(Bundle().apply { putLong(EXTRA_DURATION_MS, durationMs) })
        .build()
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(contentUri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(contentUri).build())
        .setMediaMetadata(metadata)
        .build()
}

internal val MediaItem.trackId: Long get() = mediaId.toLongOrNull() ?: -1L

internal val MediaItem.knownDurationMs: Long get() = mediaMetadata.extras?.getLong(EXTRA_DURATION_MS, 0L) ?: 0L
