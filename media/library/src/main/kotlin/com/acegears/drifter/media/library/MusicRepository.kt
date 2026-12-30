package com.acegears.drifter.media.library

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.acegears.drifter.core.common.DuplicateFinder
import com.acegears.drifter.core.common.M3u
import com.acegears.drifter.core.common.M3uEntry
import com.acegears.drifter.core.common.PlaylistMatcher
import com.acegears.drifter.core.common.SortKeys
import com.acegears.drifter.core.common.TrackEdit
import com.acegears.drifter.core.common.TrackEdits
import com.acegears.drifter.core.database.AlbumEditEntity
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.FavoriteEntity
import com.acegears.drifter.core.database.HiddenTrackEntity
import com.acegears.drifter.core.database.PlaylistDao
import com.acegears.drifter.core.database.PlaylistEntity
import com.acegears.drifter.core.database.SearchHistoryEntity
import com.acegears.drifter.core.database.TrackDao
import com.acegears.drifter.core.database.TrackEditDao
import com.acegears.drifter.core.database.TrackEntity
import com.acegears.drifter.core.database.UserStateDao
import com.acegears.drifter.core.database.albumArtUri
import com.acegears.drifter.core.database.toEntity
import com.acegears.drifter.core.database.toModel
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Album
import com.acegears.drifter.core.model.Artist
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Folder
import com.acegears.drifter.core.model.Genre
import com.acegears.drifter.core.model.Playlist
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.core.model.TrackSort
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class PlaylistImportResult(val playlistId: Long, val name: String, val matched: Int, val missing: List<String>)

/** The single entry point the rest of the app uses for the music library. */
@Singleton
class MusicRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val source: MediaStoreAudioSource,
    private val syncer: LibrarySyncer,
    private val trackDao: TrackDao,
    private val userStateDao: UserStateDao,
    private val playlistDao: PlaylistDao,
    private val editDao: TrackEditDao,
    private val database: DrifterDatabase,
    private val preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val scanMutex = Mutex()
    private val watching = AtomicBoolean(false)
    private val storeChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    val requiredPermission: String get() = MediaStoreAudioSource.REQUIRED_PERMISSION

    fun hasPermission(): Boolean = source.hasPermission()

    // Scanning

    /** Scans now. Concurrent calls wait for the running scan instead of starting another. */
    suspend fun rescan() {
        scanMutex.withLock {
            _scanState.value = ScanState.Scanning
            _scanState.value = syncer.sync()
        }
    }

    /**
     * Starts reacting to changes: files added or removed on the device, and changes to the
     * excluded-folder and minimum-duration settings. Safe to call more than once.
     */
    fun startWatching() {
        if (!watching.compareAndSet(false, true)) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                storeChanges.tryEmit(Unit)
            }
        }
        context.contentResolver.registerContentObserver(source.collectionUri, true, observer)
        scope.launch {
            storeChanges.debounce(1_500).collect { if (source.hasPermission()) rescan() }
        }
        scope.launch {
            preferences.preferences
                .map { it.excludedFolders to it.minTrackDurationSec }
                .distinctUntilChanged()
                .drop(1)
                .collect { if (source.hasPermission()) rescan() }
        }
    }

    // Track lists

    fun tracks(): Flow<List<Track>> =
        combine(
            trackDao.observeVisible(),
            preferences.preferences.map { it.trackSort }.distinctUntilChanged(),
        ) { rows, sort -> sorted(rows.toModels(), sort) }.flowOn(Dispatchers.Default)

    fun favorites(): Flow<List<Track>> = trackDao.observeFavorites().asModels()

    fun favoriteIds(): Flow<Set<Long>> = userStateDao.observeFavoriteIds().map { it.toSet() }

    fun recentlyAdded(limit: Int = 100): Flow<List<Track>> = trackDao.observeRecentlyAdded(limit).asModels()

    fun recentlyPlayed(limit: Int = 100): Flow<List<Track>> = trackDao.observeRecentlyPlayed(limit).asModels()

    fun mostPlayed(limit: Int = 100): Flow<List<Track>> = trackDao.observeMostPlayed(limit).asModels()

    fun hiddenTracks(): Flow<List<Track>> = trackDao.observeHidden().asModels()

    fun trackCount(): Flow<Int> = trackDao.observeCount()

    fun tracksFor(ref: CollectionRef): Flow<List<Track>> = when (ref.kind) {
        CollectionKind.ALBUM -> trackDao.observeAlbumTracks(ref.key.toLongOrNull() ?: -1)
        CollectionKind.ARTIST -> trackDao.observeArtistTracks(ref.key)
        CollectionKind.GENRE -> trackDao.observeGenreTracks(ref.key)
        CollectionKind.FOLDER -> trackDao.observeFolderTracks(ref.key)
        CollectionKind.PLAYLIST -> playlistDao.observeTracks(ref.key.toLongOrNull() ?: -1)
    }.asModels()

    /** Tracks for [ids] in the same order, silently leaving out ids that no longer exist. */
    suspend fun tracksByIds(ids: List<Long>): List<Track> = withContext(Dispatchers.IO) {
        val found = HashMap<Long, Track>(ids.size)
        ids.distinct().chunked(CHUNK).forEach { chunk ->
            trackDao.byIds(chunk).forEach { found[it.id] = it.toModel() }
        }
        ids.mapNotNull { found[it] }
    }

    suspend fun existingIds(): Set<Long> = withContext(Dispatchers.IO) { trackDao.allIds().toSet() }

    // Groups

    fun albums(): Flow<List<Album>> = trackDao.observeAlbums().map { rows ->
        rows.map { Album(it.id, it.title, it.artist, it.trackCount, it.year, albumArtUri(it.id)) }
    }

    fun artists(): Flow<List<Artist>> = trackDao.observeArtists().map { rows ->
        rows.map { Artist(it.name, it.albumCount, it.trackCount) }
    }

    fun genres(): Flow<List<Genre>> = trackDao.observeGenres().map { rows ->
        rows.map { Genre(it.name, it.trackCount) }
    }

    fun folders(): Flow<List<Folder>> = trackDao.observeFolders().map { rows ->
        rows.map { Folder(it.name, it.trackCount) }
    }

    // Search

    fun search(query: String): Flow<List<Track>> {
        val term = query.trim()
        if (term.isEmpty()) return flowOf(emptyList())
        val escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return trackDao.observeSearch("%$escaped%").asModels()
    }

    fun searchHistory(): Flow<List<String>> = userStateDao.observeSearchHistory()

    suspend fun recordSearch(query: String) {
        val term = query.trim()
        if (term.isNotEmpty()) userStateDao.recordSearch(SearchHistoryEntity(term, System.currentTimeMillis()))
    }

    suspend fun clearSearchHistory() = userStateDao.clearSearchHistory()

    // User state

    suspend fun setFavorite(trackId: Long, favorite: Boolean) {
        if (favorite) {
            userStateDao.addFavorite(FavoriteEntity(trackId, System.currentTimeMillis()))
        } else {
            userStateDao.removeFavorite(trackId)
        }
    }

    /** Hides a track from every list inside Drifter. The file itself is not touched. */
    suspend fun setHidden(trackId: Long, hidden: Boolean) {
        if (hidden) userStateDao.hide(HiddenTrackEntity(trackId)) else userStateDao.unhide(trackId)
    }

    suspend fun recordPlayStarted(trackId: Long) = userStateDao.markStarted(trackId, System.currentTimeMillis())

    suspend fun recordPlayCompleted(trackId: Long) = userStateDao.markCompleted(trackId)

    suspend fun clearPlayHistory() = userStateDao.clearPlayHistory()

    // Edited details. The file is never written: the edit is kept beside the library and laid
    // over the file's own details wherever the track's row is written (here and in the syncer).

    /** What the file itself says about the track, read from Android's library now; null when it cannot be read. */
    suspend fun fileDetails(trackId: Long): Track? = source.loadOne(trackId)

    suspend fun trackEdit(trackId: Long): TrackEdit? = editDao.find(trackId)?.toModel()

    /**
     * Keeps [edit] for the track and shows it in every list; an empty edit puts the track
     * back to what its file says. False when the file cannot be read now, in which case
     * nothing is changed.
     */
    suspend fun setTrackEdit(trackId: Long, edit: TrackEdit): Boolean = withContext(Dispatchers.IO) {
        val file = source.loadOne(trackId) ?: return@withContext false
        database.withTransaction {
            if (edit.isEmpty) editDao.delete(trackId) else editDao.put(edit.toEntity(trackId))
            // Only a track that is in the library is rewritten: one left out by a setting stays out.
            if (trackDao.byIds(listOf(trackId)).isNotEmpty()) {
                trackDao.upsert(listOf(TrackEdits.apply(file, edit, editDao.albumTitle(file.albumId)).toEntity()))
            }
        }
        true
    }

    /** What the files of an album call it, read from Android's library now; null when it cannot be read or has no files. */
    suspend fun fileAlbumTitle(albumId: Long): String? = source.loadAlbum(albumId)?.firstOrNull()?.album

    suspend fun albumEdit(albumId: Long): String? = editDao.albumTitle(albumId)

    /**
     * Shows the whole album under [title] in every list; null puts it back to what its files
     * say. It stays the same album: its tracks, their order and its artwork are not touched,
     * and no file is written. False when the album's files cannot be read now, in which case
     * nothing is changed.
     */
    suspend fun setAlbumTitle(albumId: Long, title: String?): Boolean = withContext(Dispatchers.IO) {
        val files = source.loadAlbum(albumId)?.takeIf { it.isNotEmpty() } ?: return@withContext false
        database.withTransaction {
            if (title == null) editDao.deleteAlbum(albumId) else editDao.putAlbum(AlbumEditEntity(albumId, title))
            // Only tracks that are in the library are rewritten: one left out by a setting stays out.
            val listed = files.map { it.id }.chunked(CHUNK).flatMap { trackDao.byIds(it) }.mapTo(HashSet()) { it.id }
            val edits = editDao.all().associate { it.trackId to it.toModel() }
            files.filter { it.id in listed }.chunked(CHUNK).forEach { chunk ->
                trackDao.upsert(chunk.map { TrackEdits.apply(it, edits[it.id], title).toEntity() })
            }
        }
        true
    }

    suspend fun findDuplicates(): List<List<Track>> = withContext(Dispatchers.Default) {
        DuplicateFinder.find(trackDao.visible().toModels())
    }

    // Playlists

    fun playlists(): Flow<List<Playlist>> = playlistDao.observePlaylists().map { rows ->
        rows.map { Playlist(it.id, it.name, it.trackCount, it.createdAt, it.updatedAt) }
    }

    suspend fun createPlaylist(name: String): Long {
        val now = System.currentTimeMillis()
        return playlistDao.insert(PlaylistEntity(name = name.trim().ifEmpty { "Playlist" }, createdAtMs = now, updatedAtMs = now))
    }

    suspend fun renamePlaylist(playlistId: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) playlistDao.rename(playlistId, trimmed, System.currentTimeMillis())
    }

    /** Deletes the playlist only; its tracks stay in the library and on the device. */
    suspend fun deletePlaylist(playlistId: Long) = playlistDao.delete(playlistId)

    suspend fun addToPlaylist(playlistId: Long, trackIds: List<Long>) =
        playlistDao.appendTracks(playlistId, trackIds, System.currentTimeMillis())

    suspend fun removeFromPlaylist(playlistId: Long, trackId: Long) =
        playlistDao.removeTrack(playlistId, trackId, System.currentTimeMillis())

    /** Writes the playlist as M3U8 (UTF-8) to a document the user picked. */
    @Throws(IOException::class)
    suspend fun exportPlaylist(playlistId: Long, destination: Uri): Int = withContext(Dispatchers.IO) {
        val entries = playlistDao.tracks(playlistId).map { row ->
            M3uEntry(
                location = row.folderPath.trimEnd('/') + "/" + row.fileName,
                durationSec = (row.durationMs / 1_000).toInt(),
                title = if (row.artist.isEmpty()) row.title else "${row.artist} - ${row.title}",
            )
        }
        val stream = context.contentResolver.openOutputStream(destination, "wt")
            ?: throw IOException("Could not open the destination file")
        stream.use { it.write(M3u.write(entries).toByteArray(Charsets.UTF_8)) }
        entries.size
    }

    /** Reads an M3U / M3U8 document the user picked and creates a playlist from it. */
    @Throws(IOException::class)
    suspend fun importPlaylist(document: Uri): PlaylistImportResult = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(document)
            ?: throw IOException("Could not open the playlist file")
        val bytes = stream.use { input ->
            val buffer = ByteArray(MAX_PLAYLIST_BYTES + 1)
            var read = 0
            while (read < buffer.size) {
                val count = input.read(buffer, read, buffer.size - read)
                if (count < 0) break
                read += count
            }
            if (read > MAX_PLAYLIST_BYTES) throw IOException("Playlist file is larger than 4 MB")
            buffer.copyOf(read)
        }
        val entries = M3u.parse(String(bytes, Charsets.UTF_8))
        val match = PlaylistMatcher.match(entries, baseDir = null, tracks = trackDao.visible().toModels())
        val name = displayName(document).substringBeforeLast('.').ifBlank { "Imported playlist" }
        val playlistId = createPlaylist(name)
        addToPlaylist(playlistId, match.trackIds)
        PlaylistImportResult(playlistId, name, match.trackIds.size, match.missing)
    }

    private fun displayName(document: Uri): String = try {
        context.contentResolver.query(document, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }.orEmpty()
    } catch (_: RuntimeException) {
        ""
    }

    // Helpers

    private fun List<TrackEntity>.toModels(): List<Track> = map { it.toModel() }

    private fun Flow<List<TrackEntity>>.asModels(): Flow<List<Track>> = map { it.toModels() }

    private fun sorted(tracks: List<Track>, sort: TrackSort): List<Track> = when (sort) {
        TrackSort.TITLE -> tracks
        TrackSort.ARTIST -> tracks.sortedByKey(
            compareBy<Pair<String, Track>> { it.first }.thenBy { it.second.album.lowercase() }
                .thenBy { it.second.discNumber }.thenBy { it.second.trackNumber },
            keyOf = { SortKeys.sortKey(it.artist) },
        )
        TrackSort.ALBUM -> tracks.sortedByKey(
            compareBy<Pair<String, Track>> { it.first }.thenBy { it.second.discNumber }.thenBy { it.second.trackNumber },
            keyOf = { SortKeys.sortKey(it.album) },
        )
        TrackSort.DATE_ADDED -> tracks.sortedByDescending { it.dateAddedSec }
        TrackSort.DURATION -> tracks.sortedByDescending { it.durationMs }
    }

    /** Sorts with a key computed once per track rather than once per comparison. */
    private inline fun List<Track>.sortedByKey(
        comparator: Comparator<Pair<String, Track>>,
        keyOf: (Track) -> String,
    ): List<Track> = map { keyOf(it) to it }.sortedWith(comparator).map { it.second }

    private companion object {
        const val CHUNK = 500
        const val MAX_PLAYLIST_BYTES = 4 * 1024 * 1024
    }
}
