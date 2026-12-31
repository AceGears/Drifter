package com.acegears.drifter.core.designsystem

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.Uri as CoilUri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.acegears.drifter.core.common.TrackArtwork
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

/**
 * Reads the picture behind an artwork address ([TrackArtwork]). It is the one place a
 * track's cover is taken from its file: the screens come here through the image loader
 * ([installArtworkLoader]) and the widget comes here itself.
 */
object ArtworkSource {
    /**
     * The picture at [address], still encoded, or null when there is none.
     *
     * For a track: the cover in its own file. A file without one gets its album's picture
     * only if the file itself names an album: without an album tag Android makes one album
     * of a whole folder, and its picture is some other song's. The file is only read.
     * Opens a file: not for the main thread.
     */
    fun read(context: Context, address: String): ByteArray? {
        if (address.isEmpty()) return null
        val trackId = TrackArtwork.trackId(address)
        if (trackId != null) {
            val own = ownCover(context, trackId)
            if (own.picture != null) return own.picture
            if (own.wasRead && !own.namesAlbum) return null
        }
        return stream(context, TrackArtwork.albumOf(address))
    }

    private class Own(val picture: ByteArray?, val wasRead: Boolean, val namesAlbum: Boolean)

    private fun ownCover(context: Context, trackId: Long): Own {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId))
            Own(
                picture = retriever.embeddedPicture,
                wasRead = true,
                namesAlbum = !retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).isNullOrBlank(),
            )
        } catch (_: RuntimeException) {
            // What the retriever throws for a file it cannot open or read (a missing file and
            // a refused one among them). Nothing is known of the file: the album's picture stands in.
            Own(picture = null, wasRead = false, namesAlbum = false)
        } finally {
            try {
                retriever.release()
            } catch (_: IOException) {
                // Nothing to do: what there was to read is read.
            }
        }
    }

    private fun stream(context: Context, address: String): ByteArray? {
        if (address.isEmpty()) return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(address))?.use { it.readBytes() }
        } catch (_: IOException) {
            // Android has no picture for this album.
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** Gives the image loader a track's address ([TrackArtwork.ofTrack]) as the picture [ArtworkSource] reads for it. */
internal class TrackArtFetcher(private val address: String, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val picture = withContext(Dispatchers.IO) { ArtworkSource.read(options.context, address) }
            ?: throw FileNotFoundException("this track has no picture")
        return SourceFetchResult(
            source = ImageSource(source = Buffer().write(picture), fileSystem = options.fileSystem),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<CoilUri> {
        override fun create(data: CoilUri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val address = data.toString()
            return if (TrackArtwork.trackId(address) != null) TrackArtFetcher(address, options) else null
        }
    }
}

/**
 * Makes the app's one image loader read a track's picture from the track's own file. Called
 * once, when the app starts, before anything asks for a picture.
 */
fun installArtworkLoader() {
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components { add(TrackArtFetcher.Factory()) }
            .build()
    }
}
