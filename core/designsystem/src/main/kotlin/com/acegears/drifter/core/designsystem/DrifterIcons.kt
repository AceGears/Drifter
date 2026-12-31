package com.acegears.drifter.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Drifter's own icon set, drawn on a 24 × 24 grid with a 2 px round stroke.
 *
 * Each icon is a list of SVG path strings: `s(...)` is stroked, `f(...)` is filled.
 * `tools/render-icons.py` reads this file and draws every icon to a contact sheet, so keep
 * each icon on one line in the shape used below.
 */
object DrifterIcons {

    // Primary modes
    val ModeMusic: ImageVector by lazy { icon("ModeMusic", s("M9 17.5V6.5l10-2.5v11"), f("M6.6 15.1a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"), f("M16.6 12.6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z")) }
    val ModeMusicEdit: ImageVector by lazy { icon("ModeMusicEdit", s("M3.5 10v4"), s("M7 7v10"), s("M10.5 9.5v5"), s("M14.5 6.5V20"), f("M12 3h5l-2.5 3.6z"), s("M18 8.5v7"), s("M21 11v2")) }
    val ModeVideo: ImageVector by lazy { icon("ModeVideo", s("M4.5 5.5h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"), f("M10 8.9v6.2a.5.5 0 0 0 .76.43l5-3.1a.5.5 0 0 0 0-.86l-5-3.1a.5.5 0 0 0-.76.43z")) }
    val ModeVideoEdit: ImageVector by lazy { icon("ModeVideoEdit", s("M4 5h16a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 20 19H4a1.5 1.5 0 0 1-1.5-1.5v-11A1.5 1.5 0 0 1 4 5z"), s("M7 5v14"), s("M17 5v14"), s("M2.5 9.7H7"), s("M2.5 14.3H7"), s("M17 9.7h4.5"), s("M17 14.3h4.5"), s("M12 8.5v7")) }

    // Transport
    val Play: ImageVector by lazy { icon("Play", f("M8 5.5v13a1 1 0 0 0 1.53.85l10.4-6.5a1 1 0 0 0 0-1.7L9.53 4.65A1 1 0 0 0 8 5.5z")) }
    val Pause: ImageVector by lazy { icon("Pause", f("M7.5 5h2.6a.9.9 0 0 1 .9.9v12.2a.9.9 0 0 1-.9.9H7.5a.9.9 0 0 1-.9-.9V5.9a.9.9 0 0 1 .9-.9z"), f("M13.9 5h2.6a.9.9 0 0 1 .9.9v12.2a.9.9 0 0 1-.9.9h-2.6a.9.9 0 0 1-.9-.9V5.9a.9.9 0 0 1 .9-.9z")) }
    val SkipNext: ImageVector by lazy { icon("SkipNext", f("M5.5 6.3v11.4a.8.8 0 0 0 1.24.67L14.5 13.2V18h2.6V6h-2.6v4.8L6.74 5.63a.8.8 0 0 0-1.24.67z")) }
    val SkipPrevious: ImageVector by lazy { icon("SkipPrevious", f("M18.5 6.3v11.4a.8.8 0 0 1-1.24.67L9.5 13.2V18H6.9V6h2.6v4.8l7.76-5.17a.8.8 0 0 1 1.24.67z")) }
    val Shuffle: ImageVector by lazy { icon("Shuffle", s("M3 7h3c2 0 3.3 1 4.3 2.7l3.4 4.6c1 1.7 2.3 2.7 4.3 2.7h3"), s("M3 17h3c1.4 0 2.4-.5 3.2-1.4"), s("M14.8 8.4C15.6 7.5 16.6 7 18 7h3"), s("M18.5 4.5 21 7l-2.5 2.5"), s("M18.5 14.5 21 17l-2.5 2.5")) }
    val Repeat: ImageVector by lazy { icon("Repeat", s("M17 3.5l3 3-3 3"), s("M4 11.5V10a3.5 3.5 0 0 1 3.5-3.5H20"), s("M7 20.5l-3-3 3-3"), s("M20 12.5V14a3.5 3.5 0 0 1-3.5 3.5H4")) }
    val RepeatOne: ImageVector by lazy { icon("RepeatOne", s("M17 3.5l3 3-3 3"), s("M4 11.5V10a3.5 3.5 0 0 1 3.5-3.5H20"), s("M7 20.5l-3-3 3-3"), s("M20 12.5V14a3.5 3.5 0 0 1-3.5 3.5H4"), s("M11 10.7l1.5-.9v4.6", 1.6f)) }

    // Library
    val Heart: ImageVector by lazy { icon("Heart", s("M12 20s-7.5-4.4-7.5-10A4.3 4.3 0 0 1 12 7.2 4.3 4.3 0 0 1 19.5 10c0 5.6-7.5 10-7.5 10z")) }
    val HeartFilled: ImageVector by lazy { icon("HeartFilled", f("M12 21s-8.5-4.9-8.5-11A5.3 5.3 0 0 1 12 6 5.3 5.3 0 0 1 20.5 10c0 6.1-8.5 11-8.5 11z")) }
    val Queue: ImageVector by lazy { icon("Queue", s("M4 6.5h11"), s("M4 11.5h11"), s("M4 16.5h6.5"), f("M15 13.6v6.3a.5.5 0 0 0 .77.42l4.8-3.15a.5.5 0 0 0 0-.84l-4.8-3.15a.5.5 0 0 0-.77.42z")) }
    val Album: ImageVector by lazy { icon("Album", s("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z"), s("M12 9.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4z")) }
    val Artist: ImageVector by lazy { icon("Artist", s("M12 4a3.6 3.6 0 1 0 0 7.2A3.6 3.6 0 0 0 12 4z"), s("M5 20c.6-3.6 3.4-5.6 7-5.6s6.4 2 7 5.6")) }
    val Genre: ImageVector by lazy { icon("Genre", s("M4.5 4.5h7l8 8a1.6 1.6 0 0 1 0 2.3l-4.7 4.7a1.6 1.6 0 0 1-2.3 0l-8-8z"), f("M8.4 7.2a1.2 1.2 0 1 0 0 2.4 1.2 1.2 0 0 0 0-2.4z")) }
    val Folder: ImageVector by lazy { icon("Folder", s("M3.5 7.5a2 2 0 0 1 2-2h3.6l2 2.2h7.4a2 2 0 0 1 2 2v7.8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z")) }
    val Playlist: ImageVector by lazy { icon("Playlist", s("M4 6.5h12"), s("M4 11.5h9"), s("M4 16.5h5.5"), s("M17.6 19.4v-7.2l3-.9"), f("M15.9 17.7a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6z")) }
    val Recent: ImageVector by lazy { icon("Recent", s("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z"), s("M12 7.5V12l3 2")) }
    val Track: ImageVector by lazy { icon("Track", s("M10 17V5.5l8-2v10.5"), f("M7.5 14.6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"), f("M15.5 11.6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z")) }

    // Actions
    val Search: ImageVector by lazy { icon("Search", s("M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13z"), s("M15.5 15.5L20 20")) }
    val Settings: ImageVector by lazy { icon("Settings", s("M4 7h8"), s("M18 7h2"), s("M4 17h2"), s("M12 17h8"), s("M15 4.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z"), s("M9 14.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z")) }
    val More: ImageVector by lazy { icon("More", f("M12 4.2a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4z"), f("M12 10.3a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4z"), f("M12 16.4a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4z")) }
    val Back: ImageVector by lazy { icon("Back", s("M11 5.5L4.5 12l6.5 6.5"), s("M5 12h14.5")) }
    val Close: ImageVector by lazy { icon("Close", s("M6 6l12 12"), s("M18 6L6 18")) }
    val ChevronDown: ImageVector by lazy { icon("ChevronDown", s("M6 9.5l6 6 6-6")) }
    val ChevronUp: ImageVector by lazy { icon("ChevronUp", s("M6 14.5l6-6 6 6")) }
    val ChevronRight: ImageVector by lazy { icon("ChevronRight", s("M9.5 6l6 6-6 6")) }
    val Add: ImageVector by lazy { icon("Add", s("M12 5v14"), s("M5 12h14")) }
    val Check: ImageVector by lazy { icon("Check", s("M5 12.5l4.5 4.5L19 7.5")) }
    val Sort: ImageVector by lazy { icon("Sort", s("M4 7h16"), s("M6.5 12h11"), s("M9.5 17h5")) }
    val Delete: ImageVector by lazy { icon("Delete", s("M4.5 7h15"), s("M9.5 7V4.8h5V7"), s("M6.5 7l.8 11.2a1.5 1.5 0 0 0 1.5 1.3h6.4a1.5 1.5 0 0 0 1.5-1.3L17.5 7"), s("M10 10.5v5.5"), s("M14 10.5v5.5")) }
    val Hide: ImageVector by lazy { icon("Hide", s("M3 12s3.3-6 9-6 9 6 9 6-3.3 6-9 6-9-6-9-6z"), s("M12 9.4a2.6 2.6 0 1 0 0 5.2 2.6 2.6 0 0 0 0-5.2z"), s("M4.5 4.5l15 15")) }
    val Info: ImageVector by lazy { icon("Info", s("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z"), s("M12 11v5.5"), f("M12 6.9a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z")) }
    val Refresh: ImageVector by lazy { icon("Refresh", s("M19.5 12a7.5 7.5 0 1 1-2.2-5.3"), s("M19.5 4v4.2h-4.2")) }
    val Speed: ImageVector by lazy { icon("Speed", s("M4.6 16.5a8.5 8.5 0 1 1 14.8 0"), s("M12 13l3.8-4.2"), f("M12 11.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8z")) }

    val Equalizer: ImageVector by lazy { icon("Equalizer", s("M6 4v6.5"), s("M6 15v5"), s("M12 4v2.5"), s("M12 11v9"), s("M18 4v8.5"), s("M18 17v3"), s("M6 10.5a2.25 2.25 0 1 0 0 4.5 2.25 2.25 0 0 0 0-4.5z"), s("M12 6.5a2.25 2.25 0 1 0 0 4.5 2.25 2.25 0 0 0 0-4.5z"), s("M18 12.5a2.25 2.25 0 1 0 0 4.5 2.25 2.25 0 0 0 0-4.5z")) }
    val Lyrics: ImageVector by lazy { icon("Lyrics", s("M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v9a1.5 1.5 0 0 1-1.5 1.5h-7l-4.5 3.5v-3.5H5A1.5 1.5 0 0 1 3.5 15V6A1.5 1.5 0 0 1 5 4.5z"), s("M7.5 8.5h9"), s("M7.5 12h6")) }
    val FrameBack: ImageVector by lazy { icon("FrameBack", s("M8 6v12"), s("M17 6l-6 6 6 6")) }
    val FrameForward: ImageVector by lazy { icon("FrameForward", s("M16 6v12"), s("M7 6l6 6-6 6")) }
    val Bookmark: ImageVector by lazy { icon("Bookmark", s("M7.5 4.5h9a1 1 0 0 1 1 1V20L12 16l-5.5 4V5.5a1 1 0 0 1 1-1z")) }
    val Timer: ImageVector by lazy { icon("Timer", s("M12 6.5a7 7 0 1 0 0 14 7 7 0 0 0 0-14z"), s("M12 10v3.5l2.2 1.6"), s("M9.5 3.5h5")) }
    val Pitch: ImageVector by lazy { icon("Pitch", s("M3.5 15c2-6 3.5-6 5 0s3 6 5 0 3.5-6 5 0"), s("M18 4.5v5"), s("M15.5 7h5")) }
    val Edit: ImageVector by lazy { icon("Edit", s("M4.5 19.5l1-4.2L16 4.8a1.6 1.6 0 0 1 2.3 0l.9.9a1.6 1.6 0 0 1 0 2.3L8.7 18.5z"), s("M14 6.8l3.2 3.2")) }
    val Library: ImageVector by lazy { icon("Library", s("M5 4.5v15"), s("M9.5 4.5v15"), s("M13.5 5.5l4.5 13.5")) }

    /** The Drifter mark: a play wedge with three trailing motion lines. */
    val Mark: ImageVector by lazy { icon("Mark", f("M10 7.2v9.6a.8.8 0 0 0 1.21.69l8-4.8a.8.8 0 0 0 0-1.38l-8-4.8A.8.8 0 0 0 10 7.2z"), s("M4.5 9h2.7", 1.8f), s("M3 12h4.2", 1.8f), s("M4.5 15h2.7", 1.8f)) }

    // Video
    val Subtitles: ImageVector by lazy { icon("Subtitles", s("M4.5 5.5h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"), s("M6 14.5h3.5"), s("M12 14.5h6"), s("M6 11h8")) }
    val Aspect: ImageVector by lazy { icon("Aspect", s("M4.5 5.5h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"), s("M6.5 12V9.5H10"), s("M17.5 12v2.5H14")) }
    val Lock: ImageVector by lazy { icon("Lock", s("M7 11h10a1.5 1.5 0 0 1 1.5 1.5v6A1.5 1.5 0 0 1 17 20H7a1.5 1.5 0 0 1-1.5-1.5v-6A1.5 1.5 0 0 1 7 11z"), s("M8.5 11V8a3.5 3.5 0 0 1 7 0v3")) }
    val Unlock: ImageVector by lazy { icon("Unlock", s("M7 11h10a1.5 1.5 0 0 1 1.5 1.5v6A1.5 1.5 0 0 1 17 20H7a1.5 1.5 0 0 1-1.5-1.5v-6A1.5 1.5 0 0 1 7 11z"), s("M8.5 11V8a3.5 3.5 0 0 1 6.7-1.4")) }
    val Rotate: ImageVector by lazy { icon("Rotate", s("M19 12a7 7 0 1 1-2.05-4.95"), s("M19.5 3.5V8H15")) }
    val Pip: ImageVector by lazy { icon("Pip", s("M4.5 5.5h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z"), f("M12.5 12h6v4h-6z")) }
    val Volume: ImageVector by lazy { icon("Volume", s("M4 10v4h3l4.5 3.5v-11L7 10z"), s("M15 9.5a3.6 3.6 0 0 1 0 5"), s("M17.6 7a7.2 7.2 0 0 1 0 10")) }
    val Brightness: ImageVector by lazy { icon("Brightness", s("M12 8.2a3.8 3.8 0 1 0 0 7.6 3.8 3.8 0 0 0 0-7.6z"), s("M12 2.8v1.9"), s("M12 19.3v1.9"), s("M2.8 12h1.9"), s("M19.3 12h1.9"), s("M5.5 5.5l1.35 1.35"), s("M17.15 17.15l1.35 1.35"), s("M5.5 18.5l1.35-1.35"), s("M17.15 6.85l1.35-1.35")) }
    val Forward: ImageVector by lazy { icon("Forward", f("M4 6.6v10.8a.6.6 0 0 0 .95.49l7.3-5.4a.6.6 0 0 0 0-.98l-7.3-5.4A.6.6 0 0 0 4 6.6z"), f("M12.5 6.6v10.8a.6.6 0 0 0 .95.49l7.3-5.4a.6.6 0 0 0 0-.98l-7.3-5.4a.6.6 0 0 0-.95.49z")) }
    val Rewind: ImageVector by lazy { icon("Rewind", f("M20 6.6v10.8a.6.6 0 0 1-.95.49l-7.3-5.4a.6.6 0 0 1 0-.98l7.3-5.4a.6.6 0 0 1 .95.49z"), f("M11.5 6.6v10.8a.6.6 0 0 1-.95.49l-7.3-5.4a.6.6 0 0 1 0-.98l7.3-5.4a.6.6 0 0 1 .95.49z")) }
    val Grid: ImageVector by lazy { icon("Grid", s("M4.5 4.5h6v6h-6z"), s("M13.5 4.5h6v6h-6z"), s("M4.5 13.5h6v6h-6z"), s("M13.5 13.5h6v6h-6z")) }
    val Rows: ImageVector by lazy { icon("Rows", s("M4 6.5h16"), s("M4 12h16"), s("M4 17.5h16")) }

    private class Part(val data: String, val filled: Boolean, val width: Float)

    private fun s(data: String, width: Float = 2f) = Part(data, filled = false, width = width)

    private fun f(data: String) = Part(data, filled = true, width = 0f)

    private fun icon(name: String, vararg parts: Part): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        val ink = SolidColor(Color.Black)
        for (part in parts) {
            builder.addPath(
                pathData = addPathNodes(part.data),
                fill = if (part.filled) ink else null,
                stroke = if (part.filled) null else ink,
                strokeLineWidth = part.width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }
}
