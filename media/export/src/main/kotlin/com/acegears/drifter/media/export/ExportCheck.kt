package com.acegears.drifter.media.export

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException

/**
 * Looks at a finished export before it is reported as done: the file must open as media and
 * hold what was asked for. An encoder that ends without an error has not thereby written a
 * file that plays.
 */
internal object ExportCheck {

    /** Null when the file is in order; otherwise what is wrong with it, in words for the user. */
    fun problem(file: File, expectPicture: Boolean): String? {
        if (!file.isFile || file.length() == 0L) return "The export produced an empty file."
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            val kinds = (0 until extractor.trackCount).mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
            when {
                kinds.isEmpty() -> "The export produced a file with nothing in it that can be played."
                expectPicture && kinds.none { it.startsWith("video/") } -> "The export produced a file without a picture."
                !expectPicture && kinds.none { it.startsWith("audio/") } -> "The export produced a file without sound."
                else -> null
            }
        } catch (_: IOException) {
            "The export produced a file that cannot be opened."
        } catch (_: IllegalArgumentException) {
            "The export produced a file that cannot be opened."
        } finally {
            extractor.release()
        }
    }
}
