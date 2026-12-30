package com.acegears.drifter.media.library

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.acegears.drifter.core.common.FolderFilter
import com.acegears.drifter.core.common.MediaAccess
import com.acegears.drifter.core.common.VideoResume
import com.acegears.drifter.core.database.VideoStateDao
import com.acegears.drifter.core.database.VideoStateEntity
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.model.VideoState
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the video library is doing. Failed must never be shown as "no videos". */
enum class VideoLoadState { NOT_LOADED, LOADING, READY, FAILED }

/**
 * The video library. The list of files is read from MediaStore each time it changes and held
 * in memory; only what the user did with a video (position, favourite, hidden, subtitle
 * choice) is stored. Files are never copied, moved or written.
 */
@Singleton
class VideoRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val stateDao: VideoStateDao,
    private val preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loadMutex = Mutex()
    private val watching = AtomicBoolean(false)
    private val storeChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val thumbnails = object : LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val all = MutableStateFlow<List<Video>>(emptyList())
    private val _loadState = MutableStateFlow(VideoLoadState.NOT_LOADED)
    val loadState: StateFlow<VideoLoadState> = _loadState.asStateFlow()

    /** What to ask Android for; from Android 14 this also offers choosing only some videos. */
    val requiredPermissions: Array<String> get() = MediaAccess.videoPermissions(Build.VERSION.SDK_INT).toTypedArray()

    /** All videos, only those the user picked in Android's chooser (Android 14+), or none. */
    fun access(): MediaAccess {
        val granted = requiredPermissions.filter { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }.toSet()
        return MediaAccess.ofVideos(Build.VERSION.SDK_INT, granted)
    }

    /** Whether there is anything to list: full access, or a selection. */
    fun hasPermission(): Boolean = access() != MediaAccess.NONE

    /** Every video, minus excluded folders. Hidden videos are still in this list; see [states]. */
    val videos: Flow<List<Video>> =
        combine(all, preferences.preferences.map { it.videoExcludedFolders }.distinctUntilChanged()) { list, excluded ->
            if (excluded.isEmpty()) list else list.filterNot { FolderFilter.isExcluded(it.folderPath, excluded) }
        }

    /** What is remembered about each video, by video id. Videos never touched are absent. */
    val states: Flow<Map<Long, VideoState>> =
        stateDao.observeAll().map { rows -> rows.associate { it.videoId to it.toModel() } }

    /** Reads the library now, and from then on whenever MediaStore reports a change. */
    fun start() {
        scope.launch { refresh() }
        if (!watching.compareAndSet(false, true)) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                storeChanges.tryEmit(Unit)
            }
        }
        context.contentResolver.registerContentObserver(collectionUri, true, observer)
        // A copy or a download reports many changes in a row; wait for them to settle.
        scope.launch { storeChanges.debounce(CHANGE_SETTLE_MS).collect { refresh() } }
    }

    suspend fun refresh() {
        loadMutex.withLock {
            if (_loadState.value == VideoLoadState.NOT_LOADED) _loadState.value = VideoLoadState.LOADING
            val loaded = load()
            if (loaded != null) {
                all.value = loaded
                _loadState.value = VideoLoadState.READY
            } else if (_loadState.value != VideoLoadState.READY) {
                // Keep a list that was read earlier; only a first failure is shown as one.
                _loadState.value = VideoLoadState.FAILED
            }
        }
    }

    suspend fun stateOf(videoId: Long): VideoState? = if (videoId < 0) null else stateDao.find(videoId)?.toModel()

    suspend fun saveProgress(videoId: Long, positionMs: Long, durationMs: Long) {
        if (videoId < 0 || durationMs <= 0) return
        val completed = VideoResume.isCompleted(positionMs, durationMs)
        stateDao.saveProgress(videoId, if (completed) 0 else positionMs, durationMs, System.currentTimeMillis(), completed)
    }

    // A video opened from outside the library (an export saved elsewhere) has no id; nothing is remembered for it.

    suspend fun setFavorite(videoId: Long, favorite: Boolean) {
        if (videoId >= 0) stateDao.setFavorite(videoId, favorite)
    }

    suspend fun setHidden(videoId: Long, hidden: Boolean) {
        if (videoId >= 0) stateDao.setHidden(videoId, hidden)
    }

    suspend fun setSubtitle(videoId: Long, uri: String) {
        if (videoId >= 0) stateDao.setSubtitle(videoId, uri)
    }

    suspend fun setSubtitleDelay(videoId: Long, delayMs: Long) {
        if (videoId >= 0) stateDao.setSubtitleDelay(videoId, delayMs)
    }

    suspend fun clearWatchHistory() = stateDao.clearWatchHistory()

    /**
     * A small still from the video, or null when one cannot be made. Kept in memory only, and
     * keyed by the file's modification time so an edited file gets a new picture.
     */
    suspend fun thumbnail(video: Video, widthPx: Int): Bitmap? {
        val key = "${video.id}:${video.dateModifiedSec}:$widthPx"
        thumbnails.get(key)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) { makeThumbnail(video, widthPx) } ?: return null
        thumbnails.put(key, bitmap)
        return bitmap
    }

    private fun makeThumbnail(video: Video, widthPx: Int): Bitmap? {
        val uri = Uri.parse(video.uri)
        val heightPx = widthPx * 9 / 16
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(widthPx, heightPx), null)
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val frame = retriever.getFrameAtTime(THUMBNAIL_AT_US, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    frame?.let { scaleDown(it, widthPx) }
                } finally {
                    retriever.release()
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            // MediaMetadataRetriever and some providers throw unchecked errors for damaged files.
            null
        }
    }

    private fun scaleDown(source: Bitmap, widthPx: Int): Bitmap {
        if (source.width <= widthPx) return source
        val height = (source.height.toLong() * widthPx / source.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, widthPx, height, true)
    }

    private val collectionUri: Uri
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

    /** Null when the library could not be read; that is not the same as an empty library. */
    private suspend fun load(): List<Video>? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DATA)
            add(COLUMN_DURATION)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(COLUMN_RELATIVE_PATH)
        }.toTypedArray()
        try {
            context.contentResolver.query(collectionUri, projection, null, null, null)?.use(::readAll)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            // A device whose provider rejects one of the columns.
            null
        }
    }

    private fun readAll(cursor: Cursor): List<Video> {
        val id = cursor.getColumnIndex(MediaStore.Video.Media._ID)
        val title = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
        val displayName = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
        val data = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
        val duration = cursor.getColumnIndex(COLUMN_DURATION)
        val width = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
        val height = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
        val size = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
        val mime = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
        val added = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
        val modified = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
        val relativePath = cursor.getColumnIndex(COLUMN_RELATIVE_PATH)
        val storageRoot = Environment.getExternalStorageDirectory().path

        val videos = ArrayList<Video>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            val videoId = cursor.long(id)
            val path = cursor.text(data)
            val fileName = cursor.text(displayName).ifEmpty { path.substringAfterLast('/') }
            val folder = when {
                path.contains('/') -> path.substringBeforeLast('/')
                else -> (storageRoot + "/" + cursor.text(relativePath)).trimEnd('/')
            }
            videos += Video(
                id = videoId,
                uri = ContentUris.withAppendedId(collectionUri, videoId).toString(),
                // Show the name people know the file by; MediaStore titles are often the same
                // minus the extension, and sometimes junk from the file's own tags.
                title = fileName.substringBeforeLast('.').ifBlank { cursor.text(title) },
                fileName = fileName,
                folderPath = folder,
                durationMs = cursor.long(duration),
                width = cursor.long(width).toInt(),
                height = cursor.long(height).toInt(),
                sizeBytes = cursor.long(size),
                mimeType = cursor.text(mime),
                dateAddedSec = cursor.long(added),
                dateModifiedSec = cursor.long(modified),
            )
        }
        return videos
    }

    private fun Cursor.text(index: Int): String = if (index < 0 || isNull(index)) "" else getString(index).orEmpty()

    private fun Cursor.long(index: Int): Long = if (index < 0 || isNull(index)) 0L else getLong(index)

    private fun VideoStateEntity.toModel() = VideoState(
        videoId = videoId,
        positionMs = positionMs,
        durationMs = durationMs,
        lastPlayedAtMs = lastPlayedAtMs,
        completed = completed,
        favorite = favorite,
        hidden = hidden,
        subtitleUri = subtitleUri,
        subtitleDelayMs = subtitleDelayMs,
    )

    companion object {
        // Spelled out because their SDK constants are newer than minSdk.
        private const val COLUMN_DURATION = "duration"
        private const val COLUMN_RELATIVE_PATH = "relative_path"
        private const val CHANGE_SETTLE_MS = 1_500L
        private const val THUMBNAIL_CACHE_BYTES = 16 * 1024 * 1024
        private const val THUMBNAIL_AT_US = 3_000_000L
    }
}
