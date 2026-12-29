package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.model.VideoFolder
import com.acegears.drifter.core.model.VideoSort
import kotlin.math.max
import kotlin.math.min

/** The rules for "continue watching": where a video starts and when it counts as finished. */
object VideoResume {
    private const val NEAR_START_MS = 5_000L
    private const val MIN_TAIL_MS = 3_000L
    private const val TAIL_FRACTION = 0.05

    /** Finished when what is left is under 5 % of the video, or under 3 s for short clips. */
    fun isCompleted(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0) return false
        val tail = max(MIN_TAIL_MS, (durationMs * TAIL_FRACTION).toLong())
        return durationMs - positionMs <= tail
    }

    /** The saved position, or the beginning when there is nothing worth resuming. */
    fun startPosition(savedMs: Long, durationMs: Long): Long = when {
        durationMs <= 0 -> 0
        savedMs < NEAR_START_MS -> 0
        isCompleted(savedMs, durationMs) -> 0
        else -> savedMs
    }

    fun progress(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

object VideoLabels {
    /** "1080p", "4K"… judged by either side, so cropped films and portrait videos are named sensibly. */
    fun resolution(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return ""
        val long = max(width, height)
        val short = min(width, height)
        return when {
            long >= 7680 || short >= 4320 -> "8K"
            long >= 3840 || short >= 2160 -> "4K"
            long >= 2560 || short >= 1440 -> "1440p"
            long >= 1920 || short >= 1080 -> "1080p"
            long >= 1280 || short >= 720 -> "720p"
            long >= 854 || short >= 480 -> "480p"
            else -> "${short}p"
        }
    }

    fun size(bytes: Long): String {
        val kb = 1024L
        val mb = kb * 1024
        val gb = mb * 1024
        return when {
            bytes >= gb -> {
                val tenths = (bytes * 10 + gb / 2) / gb
                "${tenths / 10}.${tenths % 10} GB"
            }
            bytes >= mb -> "${(bytes + mb / 2) / mb} MB"
            else -> "${(bytes + kb / 2) / kb} KB"
        }
    }
}

object VideoLibrary {
    /** Drifter cannot know what a film is; anything this long is listed under Movies. */
    const val MOVIE_MIN_MS: Long = 40 * 60 * 1000L

    fun isMovie(video: Video): Boolean = video.durationMs >= MOVIE_MIN_MS

    fun sort(videos: List<Video>, sort: VideoSort, descending: Boolean): List<Video> {
        val byName = compareBy<Video, String>(SortKeys.NATURAL) { SortKeys.sortKey(it.title) }
        val primary: Comparator<Video> = when (sort) {
            VideoSort.NAME -> byName
            VideoSort.DATE_ADDED -> compareBy { it.dateAddedSec }
            VideoSort.DURATION -> compareBy { it.durationMs }
            VideoSort.RESOLUTION -> compareBy { it.width.toLong() * it.height }
            VideoSort.SIZE -> compareBy { it.sizeBytes }
        }
        val ordered = if (descending) primary.reversed() else primary
        return videos.sortedWith(ordered.then(byName))
    }

    fun folders(videos: List<Video>): List<VideoFolder> =
        videos.groupBy { it.folderPath }
            .map { (path, items) -> VideoFolder(path, items.size) }
            .sortedWith(compareBy(SortKeys.NATURAL) { it.name.lowercase() })

    /** Matches the title, the file name or the name of the folder. A blank query matches nothing. */
    fun search(videos: List<Video>, query: String): List<Video> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return videos.filter { video ->
            video.title.lowercase().contains(needle) ||
                video.fileName.lowercase().contains(needle) ||
                video.folderPath.substringAfterLast('/').lowercase().contains(needle)
        }
    }
}

/** How the picture is sized inside the screen. [key] is what gets saved; never rename one. */
enum class AspectMode(val key: String, val label: String) {
    FIT("fit", "Fit"),
    FILL("fill", "Fill"),
    STRETCH("stretch", "Stretch"),
    ORIGINAL("original", "Original size"),
    RATIO_16_9("16_9", "16:9"),
    RATIO_4_3("4_3", "4:3"),
    ;

    companion object {
        fun fromKey(key: String?): AspectMode = entries.firstOrNull { it.key == key } ?: FIT
    }
}

/** Where the picture goes, in the container's pixels. It may extend past the container. */
data class FrameRect(val left: Float, val top: Float, val width: Float, val height: Float)

object VideoFrame {
    const val MAX_ZOOM = 4f

    /**
     * The part of a placed picture that is inside its container, or null when none is. This
     * is what Android is told the picture-in-picture window grows out of.
     */
    fun visible(frame: FrameRect, containerWidth: Float, containerHeight: Float): FrameRect? {
        val left = max(frame.left, 0f)
        val top = max(frame.top, 0f)
        val right = min(frame.left + frame.width, containerWidth)
        val bottom = min(frame.top + frame.height, containerHeight)
        if (right <= left || bottom <= top) return null
        return FrameRect(left, top, right - left, bottom - top)
    }

    /**
     * Places a [videoWidth] × [videoHeight] picture in a container. [zoom] (1 or more) grows it
     * around the centre; [panX] and [panY] move it, but never so far that an edge of the
     * picture comes inside the container.
     */
    fun place(
        containerWidth: Float,
        containerHeight: Float,
        videoWidth: Int,
        videoHeight: Int,
        mode: AspectMode,
        zoom: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
    ): FrameRect {
        if (containerWidth <= 0f || containerHeight <= 0f) return FrameRect(0f, 0f, 0f, 0f)
        if (videoWidth <= 0 || videoHeight <= 0) return FrameRect(0f, 0f, containerWidth, containerHeight)
        val aspect = when (mode) {
            AspectMode.RATIO_16_9 -> 16f / 9f
            AspectMode.RATIO_4_3 -> 4f / 3f
            else -> videoWidth.toFloat() / videoHeight
        }
        val fitsByWidth = containerWidth / aspect <= containerHeight
        var width: Float
        var height: Float
        when (mode) {
            AspectMode.STRETCH -> {
                width = containerWidth
                height = containerHeight
            }
            AspectMode.ORIGINAL -> {
                width = videoWidth.toFloat()
                height = videoHeight.toFloat()
            }
            AspectMode.FILL -> if (fitsByWidth) {
                height = containerHeight
                width = containerHeight * aspect
            } else {
                width = containerWidth
                height = containerWidth / aspect
            }
            else -> if (fitsByWidth) {
                width = containerWidth
                height = containerWidth / aspect
            } else {
                height = containerHeight
                width = containerHeight * aspect
            }
        }
        val scale = zoom.coerceIn(1f, MAX_ZOOM)
        width *= scale
        height *= scale
        val maxPanX = max(0f, (width - containerWidth) / 2f)
        val maxPanY = max(0f, (height - containerHeight) / 2f)
        return FrameRect(
            left = (containerWidth - width) / 2f + panX.coerceIn(-maxPanX, maxPanX),
            top = (containerHeight - height) / 2f + panY.coerceIn(-maxPanY, maxPanY),
            width = width,
            height = height,
        )
    }
}

enum class TapZone { LEFT, CENTER, RIGHT }

/** The arithmetic behind the player's touch gestures, kept apart from the touch handling. */
object VideoGestures {
    /** A swipe across the whole width seeks this far, or the whole video if it is shorter. */
    private const val FULL_SWIPE_MS = 90_000L

    fun zone(x: Float, width: Float): TapZone = when {
        width <= 0f -> TapZone.CENTER
        x < width / 3f -> TapZone.LEFT
        x > width * 2f / 3f -> TapZone.RIGHT
        else -> TapZone.CENTER
    }

    fun seekDeltaMs(dragPx: Float, widthPx: Float, durationMs: Long): Long {
        if (widthPx <= 0f || durationMs <= 0) return 0
        val full = min(FULL_SWIPE_MS, durationMs)
        return (dragPx / widthPx * full).toLong()
    }

    fun seekTarget(startMs: Long, deltaMs: Long, durationMs: Long): Long =
        (startMs + deltaMs).coerceIn(0, max(0, durationMs))

    /** A level from 0 to 1 (brightness, volume) after dragging; up raises it, a full height is the whole range. */
    fun levelAfterDrag(start: Float, dragPx: Float, heightPx: Float): Float =
        if (heightPx <= 0f) start.coerceIn(0f, 1f) else (start - dragPx / heightPx).coerceIn(0f, 1f)
}
