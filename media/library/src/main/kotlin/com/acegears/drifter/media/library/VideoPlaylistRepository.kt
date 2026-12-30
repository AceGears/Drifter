package com.acegears.drifter.media.library

import com.acegears.drifter.core.common.VideoPlaylists
import com.acegears.drifter.core.database.VideoPlaylistDao
import com.acegears.drifter.core.database.VideoPlaylistEntity
import com.acegears.drifter.core.model.VideoPlaylist
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The user's video playlists. Only the lists are kept, by video id: no video file is
 * copied, moved or changed, and deleting a playlist deletes the list alone.
 */
@Singleton
class VideoPlaylistRepository @Inject constructor(
    private val dao: VideoPlaylistDao,
) {
    /** Every playlist with its videos' ids in order, by name. */
    val playlists: Flow<List<VideoPlaylist>> = combine(dao.observePlaylists(), dao.observeItems()) { lists, items ->
        val byList = items.groupBy({ it.playlistId }, { it.videoId })
        lists.map { VideoPlaylist(it.id, it.name, byList[it.id].orEmpty()) }
    }

    /** Makes a playlist called [name]; null when the name is empty or already in use. */
    suspend fun create(name: String): Long? {
        if (VideoPlaylists.nameProblem(name, dao.names()) != null) return null
        val clean = VideoPlaylists.cleanName(name) ?: return null
        val now = System.currentTimeMillis()
        return dao.insert(VideoPlaylistEntity(name = clean, createdAtMs = now, updatedAtMs = now))
    }

    /** False when the name is empty or another playlist has it. */
    suspend fun rename(playlistId: Long, name: String): Boolean {
        val own = dao.name(playlistId) ?: return false
        if (VideoPlaylists.nameProblem(name, dao.names(), own) != null) return false
        val clean = VideoPlaylists.cleanName(name) ?: return false
        dao.rename(playlistId, clean, System.currentTimeMillis())
        return true
    }

    suspend fun delete(playlistId: Long) = dao.delete(playlistId)

    suspend fun add(playlistId: Long, videoId: Long) = change(playlistId) { VideoPlaylists.add(it, videoId) }

    suspend fun remove(playlistId: Long, videoId: Long) = change(playlistId) { VideoPlaylists.remove(it, videoId) }

    /** Moves the video [by] places in the list; negative is towards the start. */
    suspend fun move(playlistId: Long, videoId: Long, by: Int) = change(playlistId) { VideoPlaylists.move(it, videoId, by) }

    // A change reads the list and writes it back whole; two at once must not cross.
    private val changing = Mutex()

    private suspend fun change(playlistId: Long, rule: (List<Long>) -> List<Long>) = changing.withLock {
        if (dao.name(playlistId) == null) return@withLock
        val before = dao.videoIds(playlistId)
        // A video opened from outside the library has no id and cannot be listed.
        val after = rule(before).filter { it >= 0 }
        if (after != before) dao.setVideos(playlistId, after, System.currentTimeMillis())
    }
}
