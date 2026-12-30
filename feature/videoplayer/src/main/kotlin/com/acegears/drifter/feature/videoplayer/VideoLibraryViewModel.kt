package com.acegears.drifter.feature.videoplayer

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acegears.drifter.core.common.MediaAccess
import com.acegears.drifter.core.common.VideoLibrary
import com.acegears.drifter.core.common.VideoPlaylists
import com.acegears.drifter.core.common.VideoResume
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.model.VideoFolder
import com.acegears.drifter.core.model.VideoPlaylist
import com.acegears.drifter.core.model.VideoSort
import com.acegears.drifter.core.model.VideoState
import com.acegears.drifter.media.library.VideoLoadState
import com.acegears.drifter.media.library.VideoPlaylistRepository
import com.acegears.drifter.media.library.VideoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The lists of the video library, in the order their tabs appear. */
enum class VideoTab(val label: String) {
    ALL("All videos"),
    CONTINUE("Continue watching"),
    MOVIES("Movies"),
    FOLDERS("Folders"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists"),
    RECENTLY_ADDED("Recently added"),
    RECENTLY_PLAYED("Recently played"),
    COMPLETED("Completed"),
}

/** A video together with what Drifter remembers about it. */
data class VideoItem(val video: Video, val state: VideoState?) {
    val isFavorite: Boolean get() = state?.favorite == true
    val isCompleted: Boolean get() = state?.completed == true
    val resumeMs: Long get() = state?.takeIf { !it.completed }?.positionMs ?: 0

    /** How far in the video was left, 0 to 1; 0 when never started or finished. */
    val progress: Float get() = VideoResume.progress(resumeMs, state?.durationMs?.takeIf { it > 0 } ?: video.durationMs)
}

data class VideoLibraryUi(
    val loadState: VideoLoadState = VideoLoadState.NOT_LOADED,
    /** Visible videos in the chosen sort order. */
    val items: List<VideoItem> = emptyList(),
    val hidden: List<VideoItem> = emptyList(),
    val folders: List<VideoFolder> = emptyList(),
    val sort: VideoSort = VideoSort.DATE_ADDED,
    val descending: Boolean = true,
    val grid: Boolean = true,
    val excludedFolders: Set<String> = emptySet(),
    val playlists: List<VideoPlaylist> = emptyList(),
) {
    fun itemsFor(tab: VideoTab): List<VideoItem> = when (tab) {
        VideoTab.ALL, VideoTab.FOLDERS, VideoTab.PLAYLISTS -> items
        VideoTab.CONTINUE -> items.filter { it.resumeMs > 0 }.sortedByDescending { it.state?.lastPlayedAtMs ?: 0 }
        VideoTab.MOVIES -> items.filter { VideoLibrary.isMovie(it.video) }
        VideoTab.FAVORITES -> items.filter { it.isFavorite }
        VideoTab.RECENTLY_ADDED -> items.sortedByDescending { it.video.dateAddedSec }.take(RECENT_LIMIT)
        VideoTab.RECENTLY_PLAYED ->
            items.filter { (it.state?.lastPlayedAtMs ?: 0) > 0 }.sortedByDescending { it.state?.lastPlayedAtMs ?: 0 }.take(RECENT_LIMIT)
        VideoTab.COMPLETED -> items.filter { it.isCompleted }
    }

    fun inFolder(path: String): List<VideoItem> = items.filter { it.video.folderPath == path }

    fun playlist(id: Long): VideoPlaylist? = playlists.firstOrNull { it.id == id }

    /** The playlist's videos that are in the library now, in the playlist's order. */
    fun inPlaylist(playlist: VideoPlaylist): List<VideoItem> = VideoPlaylists.inOrder(playlist.videoIds, items.associateBy { it.video.id })

    fun search(query: String): List<VideoItem> {
        val matches = VideoLibrary.search(items.map { it.video }, query).mapTo(HashSet()) { it.id }
        return items.filter { it.video.id in matches }
    }

    private companion object {
        const val RECENT_LIMIT = 60
    }
}

@HiltViewModel
class VideoLibraryViewModel @Inject constructor(
    private val repository: VideoRepository,
    private val playlists: VideoPlaylistRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    val ui: StateFlow<VideoLibraryUi> =
        combine(repository.videos, repository.states, preferences.preferences, repository.loadState, playlists.playlists) { videos, states, prefs, load, lists ->
            val sorted = VideoLibrary.sort(videos, prefs.videoSort, prefs.videoSortDescending)
            val (hidden, visible) = sorted.map { VideoItem(it, states[it.id]) }.partition { it.state?.hidden == true }
            VideoLibraryUi(
                loadState = load,
                items = visible,
                hidden = hidden,
                folders = VideoLibrary.folders(visible.map { it.video }),
                sort = prefs.videoSort,
                descending = prefs.videoSortDescending,
                grid = prefs.videoGrid,
                excludedFolders = prefs.videoExcludedFolders,
                playlists = lists,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VideoLibraryUi())

    val requiredPermissions: Array<String> get() = repository.requiredPermissions

    fun access(): MediaAccess = repository.access()

    fun hasPermission(): Boolean = repository.hasPermission()

    /** Call once access is granted: reads the library and starts following changes to it. */
    fun onLibraryAccessible() = repository.start()

    fun refresh() = launch { repository.refresh() }

    fun setSort(sort: VideoSort) = launch {
        // Choosing the current key again flips the direction.
        val current = ui.value
        val descending = if (sort == current.sort) !current.descending else sort != VideoSort.NAME
        preferences.setVideoSort(sort, descending)
    }

    fun setGrid(grid: Boolean) = launch { preferences.setVideoGrid(grid) }

    fun setFavorite(videoId: Long, favorite: Boolean) = launch { repository.setFavorite(videoId, favorite) }

    fun setHidden(videoId: Long, hidden: Boolean) = launch { repository.setHidden(videoId, hidden) }

    fun setFolderExcluded(path: String, excluded: Boolean) = launch { preferences.setVideoFolderExcluded(path, excluded) }

    fun clearWatchHistory() = launch { repository.clearWatchHistory() }

    fun createPlaylist(name: String, firstVideoId: Long? = null) = launch {
        val id = playlists.create(name)
        if (id != null && firstVideoId != null) playlists.add(id, firstVideoId)
    }

    fun renamePlaylist(playlistId: Long, name: String) = launch { playlists.rename(playlistId, name) }

    fun deletePlaylist(playlistId: Long) = launch { playlists.delete(playlistId) }

    fun setInPlaylist(playlistId: Long, videoId: Long, inIt: Boolean) = launch {
        if (inIt) playlists.add(playlistId, videoId) else playlists.remove(playlistId, videoId)
    }

    fun moveInPlaylist(playlistId: Long, videoId: Long, by: Int) = launch { playlists.move(playlistId, videoId, by) }

    suspend fun thumbnail(video: Video, widthPx: Int): Bitmap? = repository.thumbnail(video, widthPx)

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
