package com.acegears.drifter.media.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.acegears.drifter.core.common.BrowseCategory
import com.acegears.drifter.core.common.BrowseIds
import com.acegears.drifter.core.common.BrowseNode
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.media.library.MusicRepository
import kotlinx.coroutines.flow.first

/**
 * The library as a tree for media browsers such as Android Auto:
 * root → Tracks / Albums / Artists / Playlists / Favorites / Recently played → tracks.
 */
internal class LibraryBrowser(private val repository: MusicRepository) {

    fun root(): MediaItem = folder(BrowseIds.ROOT, "Drifter", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** The children of [parentId], or null if it is not a folder of this tree. */
    suspend fun children(parentId: String): List<MediaItem>? = when (val node = BrowseIds.parse(parentId)) {
        BrowseNode.Root -> BrowseCategory.entries.map { category ->
            folder(BrowseIds.category(category), category.title, folderType(category))
        }
        is BrowseNode.Category -> when (node.category) {
            BrowseCategory.ALBUMS -> repository.albums().first().map { album ->
                folder(
                    id = BrowseIds.album(album.id),
                    title = album.title.ifEmpty { "Unknown album" },
                    type = MediaMetadata.MEDIA_TYPE_ALBUM,
                    subtitle = album.artist,
                    artworkUri = album.artworkUri,
                )
            }
            BrowseCategory.ARTISTS -> repository.artists().first().map { artist ->
                folder(BrowseIds.artist(artist.name), artist.name.ifEmpty { "Unknown artist" }, MediaMetadata.MEDIA_TYPE_ARTIST)
            }
            BrowseCategory.PLAYLISTS -> repository.playlists().first().map { playlist ->
                folder(BrowseIds.playlist(playlist.id), playlist.name, MediaMetadata.MEDIA_TYPE_PLAYLIST)
            }
            else -> tracksOf(parentId)?.map { it.toMediaItem() }
        }
        is BrowseNode.Album, is BrowseNode.Artist, is BrowseNode.Playlist -> tracksOf(parentId)?.map { it.toMediaItem() }
        is BrowseNode.Track, null -> null
    }

    /** The tracks directly inside [parentId], or null if that folder does not hold tracks. */
    suspend fun tracksOf(parentId: String): List<Track>? = when (val node = BrowseIds.parse(parentId)) {
        is BrowseNode.Category -> when (node.category) {
            BrowseCategory.TRACKS -> repository.tracks().first()
            BrowseCategory.FAVORITES -> repository.favorites().first()
            BrowseCategory.RECENT -> repository.recentlyPlayed().first()
            else -> null
        }
        is BrowseNode.Album -> repository.tracksFor(CollectionRef(CollectionKind.ALBUM, node.id.toString(), "")).first()
        is BrowseNode.Artist -> repository.tracksFor(CollectionRef(CollectionKind.ARTIST, node.name, "")).first()
        is BrowseNode.Playlist -> repository.tracksFor(CollectionRef(CollectionKind.PLAYLIST, node.id.toString(), "")).first()
        else -> null
    }

    suspend fun item(mediaId: String): MediaItem? = when (val node = BrowseIds.parse(mediaId)) {
        BrowseNode.Root -> root()
        is BrowseNode.Track -> repository.tracksByIds(listOf(node.id)).firstOrNull()?.toMediaItem()
        is BrowseNode.Category -> folder(mediaId, node.category.title, folderType(node.category))
        else -> null
    }

    private fun folderType(category: BrowseCategory): Int = when (category) {
        BrowseCategory.ALBUMS -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
        BrowseCategory.ARTISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
        BrowseCategory.PLAYLISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
        else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
    }

    private fun folder(id: String, title: String, type: Int, subtitle: String = "", artworkUri: String = ""): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(subtitle.ifEmpty { null })
                    .setArtworkUri(if (artworkUri.isEmpty()) null else Uri.parse(artworkUri))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(type)
                    .build(),
            )
            .build()
}
