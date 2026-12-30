package com.acegears.drifter.feature.musicplayer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.TrackEdit
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Album
import com.acegears.drifter.core.model.Artist
import com.acegears.drifter.core.model.CarouselStyle
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Folder
import com.acegears.drifter.core.model.Genre
import com.acegears.drifter.core.model.Playlist
import com.acegears.drifter.core.model.Track
import com.acegears.drifter.core.model.TrackSort
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.library.ScanState
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State and actions for every music-library screen. Lists are null until their first load
 * so screens can tell "still loading" from "empty".
 */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val player: PlayerConnection,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private var initialScanDone = false

    val scanState: StateFlow<ScanState> = repository.scanState

    val tracks: StateFlow<List<Track>?> = repository.tracks().shared()
    val albums: StateFlow<List<Album>?> = repository.albums().shared()
    val artists: StateFlow<List<Artist>?> = repository.artists().shared()
    val genres: StateFlow<List<Genre>?> = repository.genres().shared()
    val folders: StateFlow<List<Folder>?> = repository.folders().shared()
    val playlists: StateFlow<List<Playlist>?> = repository.playlists().shared()
    val favorites: StateFlow<List<Track>?> = repository.favorites().shared()
    val recentlyAdded: StateFlow<List<Track>?> = repository.recentlyAdded().shared()
    val recentlyPlayed: StateFlow<List<Track>?> = repository.recentlyPlayed().shared()
    val mostPlayed: StateFlow<List<Track>?> = repository.mostPlayed().shared()

    val favoriteIds: StateFlow<Set<Long>> =
        repository.favoriteIds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val trackSort: StateFlow<TrackSort> = preferences.preferences
        .map { it.trackSort }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackSort.TITLE)

    internal val carousel: StateFlow<CarouselPrefs> = preferences.preferences
        .map { prefs ->
            CarouselPrefs(
                style = CarouselStyle.fromKey(prefs.carouselStyle),
                sizeFraction = prefs.carouselSizePercent / 100f,
                spacing = prefs.carouselSpacingDp.dp,
                reflection = prefs.carouselReflection,
                singleStep = prefs.carouselSingleStep,
            )
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CarouselPrefs())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Short confirmations and errors to show the user once. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // Search

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val searchResults: StateFlow<List<Track>> = _query
        .debounce(SEARCH_DEBOUNCE_MS)
        .flatMapLatest { repository.search(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val searchHistory: StateFlow<List<String>> =
        repository.searchHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun onQueryChange(text: String) {
        _query.value = text.take(120)
    }

    /** Remembers the current query; called when the user acts on a result. */
    fun commitSearch() {
        val term = _query.value
        if (term.isNotBlank()) viewModelScope.launch { repository.recordSearch(term) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { repository.clearSearchHistory() }
    }

    // Library access and scanning

    val requiredPermission: String get() = repository.requiredPermission

    fun hasPermission(): Boolean = repository.hasPermission()

    /** Call whenever storage access is known to be granted. Scans once per app start. */
    fun onLibraryAccessible() {
        repository.startWatching()
        if (!initialScanDone) {
            initialScanDone = true
            rescan()
        }
    }

    fun rescan() {
        viewModelScope.launch { repository.rescan() }
    }

    fun setSort(sort: TrackSort) {
        viewModelScope.launch { preferences.setTrackSort(sort) }
    }

    fun collectionTracks(ref: CollectionRef): Flow<List<Track>> = repository.tracksFor(ref)

    // Playback

    fun play(tracks: List<Track>, index: Int) = player.playTracks(tracks, index)

    fun shuffle(tracks: List<Track>) = player.shuffleTracks(tracks)

    fun playNext(track: Track) {
        player.playNext(track)
        _messages.tryEmit("Playing next: ${track.title}")
    }

    fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        player.addToQueue(tracks)
        _messages.tryEmit(if (tracks.size == 1) "Added to queue" else "Added ${tracks.size} tracks to queue")
    }

    // User state

    fun setFavorite(trackId: Long, favorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(trackId, favorite) }
    }

    /** What the edit screen needs: what the file says now (null when it cannot be read) and the edit kept so far. */
    suspend fun editing(trackId: Long): TrackEditing = TrackEditing(repository.fileDetails(trackId), repository.trackEdit(trackId))

    /** Keeps the edit and shows it everywhere; an empty edit puts the track back to what its file says. */
    fun saveTrackEdit(trackId: Long, edit: TrackEdit) {
        viewModelScope.launch {
            if (repository.setTrackEdit(trackId, edit)) {
                // The queue holds its own copy of a track's details: it is given the new ones.
                player.refresh(repository.tracksByIds(listOf(trackId)))
            } else {
                _messages.tryEmit("That file cannot be read right now. Its details were not changed.")
            }
        }
    }

    /** What the files of an album call it now (null when they cannot be read) and whether the user gave it another name. */
    suspend fun albumEditing(albumId: Long): AlbumEditing =
        AlbumEditing(repository.fileAlbumTitle(albumId), repository.albumEdit(albumId) != null)

    /** Shows the whole album under [title]; null puts it back to what its files say. */
    fun saveAlbumTitle(albumId: Long, title: String?) {
        viewModelScope.launch {
            if (repository.setAlbumTitle(albumId, title)) {
                player.refresh(repository.tracksFor(CollectionRef(CollectionKind.ALBUM, albumId.toString(), "")).first())
            } else {
                _messages.tryEmit("That album's files cannot be read right now. Its name was not changed.")
            }
        }
    }

    fun hide(track: Track) {
        viewModelScope.launch {
            repository.setHidden(track.id, true)
            _messages.tryEmit("Hidden. Undo in Settings › Music library › Hidden tracks")
        }
    }

    suspend fun findDuplicates(): List<List<Track>> = repository.findDuplicates()

    // Playlists

    fun createPlaylist(name: String, trackIds: List<Long> = emptyList()) {
        viewModelScope.launch {
            val id = repository.createPlaylist(name)
            if (trackIds.isNotEmpty()) repository.addToPlaylist(id, trackIds)
            _messages.tryEmit(if (trackIds.isEmpty()) "Playlist created" else "Added to $name")
        }
    }

    fun addToPlaylist(playlist: Playlist, trackIds: List<Long>) {
        viewModelScope.launch {
            repository.addToPlaylist(playlist.id, trackIds)
            _messages.tryEmit("Added to ${playlist.name}")
        }
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { repository.removeFromPlaylist(playlistId, trackId) }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        viewModelScope.launch { repository.renamePlaylist(playlistId, name) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { repository.deletePlaylist(playlistId) }
    }

    fun importPlaylist(document: Uri) {
        viewModelScope.launch {
            try {
                val result = repository.importPlaylist(document)
                val skipped = result.missing.size
                _messages.tryEmit(
                    if (skipped == 0) {
                        "Imported \"${result.name}\" with ${result.matched} tracks"
                    } else {
                        "Imported \"${result.name}\": ${result.matched} tracks found, $skipped not in your library"
                    },
                )
            } catch (error: IOException) {
                _messages.tryEmit("Could not import the playlist: ${error.message ?: "file unreadable"}")
            } catch (_: SecurityException) {
                _messages.tryEmit("Could not import the playlist: access to the file was denied")
            }
        }
    }

    fun exportPlaylist(playlistId: Long, destination: Uri) {
        viewModelScope.launch {
            try {
                val count = repository.exportPlaylist(playlistId, destination)
                _messages.tryEmit("Exported $count tracks")
            } catch (error: IOException) {
                _messages.tryEmit("Could not export the playlist: ${error.message ?: "file not writable"}")
            } catch (_: SecurityException) {
                _messages.tryEmit("Could not export the playlist: access to the file was denied")
            }
        }
    }

    private fun <T> Flow<T>.shared(): StateFlow<T?> {
        val nullable: Flow<T?> = this
        return nullable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val SEARCH_DEBOUNCE_MS = 200L
    }
}
