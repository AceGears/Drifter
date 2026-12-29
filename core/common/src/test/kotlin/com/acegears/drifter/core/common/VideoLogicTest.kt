package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Video
import com.acegears.drifter.core.model.VideoSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun video(
    id: Long,
    title: String,
    folder: String = "/storage/emulated/0/Movies",
    durationMs: Long = 60_000,
    width: Int = 1920,
    height: Int = 1080,
    size: Long = 1_000_000,
    added: Long = 0,
) = Video(id, "content://v/$id", title, "$title.mp4", folder, durationMs, width, height, size, "video/mp4", added, added)

class VideoResumeTest {
    @Test fun resumesFromTheSavedPosition() {
        assertEquals(600_000, VideoResume.startPosition(600_000, 3_600_000))
    }

    @Test fun startsOverNearTheBeginningOrAfterTheEnd() {
        assertEquals(0, VideoResume.startPosition(4_000, 3_600_000))
        assertEquals(0, VideoResume.startPosition(3_590_000, 3_600_000))
        assertEquals(0, VideoResume.startPosition(-5, 3_600_000))
        assertEquals(0, VideoResume.startPosition(50_000, 0))
    }

    @Test fun completedMeansNearTheEnd() {
        assertTrue(VideoResume.isCompleted(3_500_000, 3_600_000))
        assertFalse(VideoResume.isCompleted(1_800_000, 3_600_000))
        // A short clip: only its last 3 s count as the end.
        assertFalse(VideoResume.isCompleted(15_000, 20_000))
        assertTrue(VideoResume.isCompleted(19_000, 20_000))
        assertFalse(VideoResume.isCompleted(10, 0))
    }

    @Test fun progressIsAFractionClampedToTheBar() {
        assertEquals(0.5f, VideoResume.progress(30_000, 60_000), 0.0001f)
        assertEquals(1f, VideoResume.progress(90_000, 60_000), 0.0001f)
        assertEquals(0f, VideoResume.progress(10, 0), 0.0001f)
    }
}

class VideoLabelsTest {
    @Test fun resolutionNamesFollowTheCommonTiers() {
        assertEquals("4K", VideoLabels.resolution(3840, 2160))
        assertEquals("1080p", VideoLabels.resolution(1920, 1080))
        assertEquals("1080p", VideoLabels.resolution(1920, 800)) // widescreen film, cropped height
        assertEquals("1080p", VideoLabels.resolution(1080, 1920)) // portrait phone video
        assertEquals("720p", VideoLabels.resolution(1280, 720))
        assertEquals("8K", VideoLabels.resolution(7680, 4320))
        assertEquals("240p", VideoLabels.resolution(320, 240))
        assertEquals("", VideoLabels.resolution(0, 0))
    }

    @Test fun sizesUseTheLargestSensibleUnit() {
        assertEquals("1.5 GB", VideoLabels.size(1_610_612_736))
        assertEquals("350 MB", VideoLabels.size(367_001_600))
        assertEquals("12 KB", VideoLabels.size(12_288))
        assertEquals("0 KB", VideoLabels.size(0))
    }
}

class VideoLibraryTest {
    private val videos = listOf(
        video(1, "Holiday 10", durationMs = 30_000, width = 1280, height = 720, size = 30, added = 3),
        video(2, "holiday 2", durationMs = 90_000, width = 3840, height = 2160, size = 10, added = 1),
        video(3, "The Long Film", folder = "/storage/emulated/0/Download", durationMs = 5_400_000, size = 20, added = 2),
    )

    @Test fun sortsByEachKey() {
        assertEquals(listOf(2L, 1L, 3L), VideoLibrary.sort(videos, VideoSort.NAME, descending = false).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), VideoLibrary.sort(videos, VideoSort.DATE_ADDED, descending = true).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), VideoLibrary.sort(videos, VideoSort.DURATION, descending = false).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), VideoLibrary.sort(videos, VideoSort.RESOLUTION, descending = true).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), VideoLibrary.sort(videos, VideoSort.SIZE, descending = false).map { it.id })
    }

    @Test fun groupsIntoFolders() {
        val folders = VideoLibrary.folders(videos)
        assertEquals(listOf("Download", "Movies"), folders.map { it.name })
        assertEquals(listOf(1, 2), folders.map { it.videoCount })
    }

    @Test fun searchMatchesTitleFileAndFolderIgnoringCase() {
        assertEquals(listOf(1L, 2L), VideoLibrary.search(videos, "HOLIDAY").map { it.id })
        assertEquals(listOf(3L), VideoLibrary.search(videos, "download").map { it.id })
        assertEquals(emptyList<Long>(), VideoLibrary.search(videos, "  "))
    }

    @Test fun aMovieIsAnythingFortyMinutesOrLonger() {
        assertEquals(listOf(3L), videos.filter(VideoLibrary::isMovie).map { it.id })
    }
}

class VideoFrameTest {
    private fun place(mode: AspectMode, vw: Int = 1920, vh: Int = 1080, zoom: Float = 1f, panX: Float = 0f, panY: Float = 0f) =
        VideoFrame.place(1000f, 1000f, vw, vh, mode, zoom, panX, panY)

    @Test fun fitKeepsTheWholePictureInside() {
        val rect = place(AspectMode.FIT)
        assertEquals(1000f, rect.width, 0.01f)
        assertEquals(562.5f, rect.height, 0.01f)
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(218.75f, rect.top, 0.01f)
    }

    @Test fun fillCoversTheContainerAndCropsTheSides() {
        val rect = place(AspectMode.FILL)
        assertEquals(1000f, rect.height, 0.01f)
        assertEquals(1777.78f, rect.width, 0.01f)
        assertEquals(-388.89f, rect.left, 0.01f)
    }

    @Test fun stretchIgnoresProportions() {
        assertEquals(FrameRect(0f, 0f, 1000f, 1000f), place(AspectMode.STRETCH))
    }

    @Test fun originalUsesOnePixelPerPixel() {
        val rect = place(AspectMode.ORIGINAL, vw = 640, vh = 360)
        assertEquals(640f, rect.width, 0.01f)
        assertEquals(360f, rect.height, 0.01f)
        assertEquals(180f, rect.left, 0.01f)
    }

    @Test fun forcedRatiosReshapeThePicture() {
        val wide = place(AspectMode.RATIO_16_9, vw = 720, vh = 576)
        assertEquals(1000f / 562.5f, wide.width / wide.height, 0.001f)
        val classic = place(AspectMode.RATIO_4_3)
        assertEquals(4f / 3f, classic.width / classic.height, 0.001f)
    }

    @Test fun zoomGrowsAroundTheCentreAndPanIsLimitedToThePicture() {
        val zoomed = place(AspectMode.FIT, zoom = 2f)
        assertEquals(2000f, zoomed.width, 0.01f)
        assertEquals(-500f, zoomed.left, 0.01f)
        // Asking to pan far beyond the edge stops with the picture's edge at the container's edge.
        val panned = place(AspectMode.FIT, zoom = 2f, panX = 5000f, panY = 5000f)
        assertEquals(0f, panned.left, 0.01f)
        // 1125 px tall in a 1000 px container: at most 62.5 px of vertical travel.
        assertEquals(0f, panned.top, 0.01f)
        // With nothing outside the container there is nowhere to pan to.
        assertEquals(place(AspectMode.FIT), place(AspectMode.FIT, panX = 300f, panY = 300f))
    }

    @Test fun unknownVideoSizeFillsTheContainer() {
        assertEquals(FrameRect(0f, 0f, 1000f, 1000f), place(AspectMode.FIT, vw = 0, vh = 0))
    }
}

class VideoGesturesTest {
    @Test fun theScreenSplitsIntoThreeTapZones() {
        assertEquals(TapZone.LEFT, VideoGestures.zone(100f, 900f))
        assertEquals(TapZone.CENTER, VideoGestures.zone(450f, 900f))
        assertEquals(TapZone.RIGHT, VideoGestures.zone(800f, 900f))
    }

    @Test fun aFullWidthSwipeSeeksNinetySecondsOrTheWholeShortVideo() {
        assertEquals(90_000, VideoGestures.seekDeltaMs(1000f, 1000f, 3_600_000))
        assertEquals(-45_000, VideoGestures.seekDeltaMs(-500f, 1000f, 3_600_000))
        assertEquals(20_000, VideoGestures.seekDeltaMs(1000f, 1000f, 20_000))
        assertEquals(0, VideoGestures.seekDeltaMs(500f, 0f, 20_000))
    }

    @Test fun seekTargetsStayInsideTheVideo() {
        assertEquals(0, VideoGestures.seekTarget(5_000, -10_000, 60_000))
        assertEquals(60_000, VideoGestures.seekTarget(55_000, 10_000, 60_000))
        assertEquals(15_000, VideoGestures.seekTarget(5_000, 10_000, 60_000))
    }

    @Test fun draggingUpRaisesALevelAndItStaysBetweenZeroAndOne() {
        assertEquals(0.75f, VideoGestures.levelAfterDrag(0.5f, -250f, 1000f), 0.0001f)
        assertEquals(0f, VideoGestures.levelAfterDrag(0.2f, 900f, 1000f), 0.0001f)
        assertEquals(1f, VideoGestures.levelAfterDrag(0.9f, -900f, 1000f), 0.0001f)
    }
}

class SubtitleParserTest {
    @Test fun parsesSrtWithIndexesTagsAndMultipleLines() {
        val srt = "1\r\n00:00:01,000 --> 00:00:04,500\r\n<i>Hello</i>\r\nworld\r\n\r\n" +
            "2\r\n00:01:00.250 --> 00:01:02,000\r\n{\\an8}Top line\r\n\r\n"
        val cues = SubtitleParser.parse(srt, SubtitleFormat.SRT)
        assertEquals(
            listOf(SubtitleCue(1_000, 4_500, "Hello\nworld"), SubtitleCue(60_250, 62_000, "Top line")),
            cues,
        )
    }

    @Test fun srtSkipsBrokenBlocksAndKeepsTheRest() {
        val srt = "1\nnot a time line\ntext\n\n2\n00:00:05,000 --> 00:00:06,000\nGood\n\n3\n00:00:09,000 --> 00:00:08,000\nBackwards\n"
        assertEquals(listOf(SubtitleCue(5_000, 6_000, "Good")), SubtitleParser.parse(srt, SubtitleFormat.SRT))
    }

    @Test fun parsesWebVttWithShortTimestampsSettingsAndNotes() {
        val vtt = "WEBVTT\n\nNOTE a comment\nspanning lines\n\nintro\n00:01.000 --> 00:03.000 line:0 position:50%\n" +
            "<v Ann>Tom &amp; Jerry</v>\n\n01:00:00.000 --> 01:00:02.000\nLate\n"
        assertEquals(
            listOf(SubtitleCue(1_000, 3_000, "Tom & Jerry"), SubtitleCue(3_600_000, 3_602_000, "Late")),
            SubtitleParser.parse(vtt, SubtitleFormat.VTT),
        )
    }

    @Test fun parsesAssDialogueUsingTheFormatLine() {
        val ass = "[Script Info]\nTitle: x\n\n[Events]\n" +
            "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,{\\i1}Hello,{\\i0} there\\Nfriend\n" +
            "Comment: 0,0:00:04.00,0:00:05.00,Default,,0,0,0,,ignored\n" +
            "Dialogue: 0,0:00:06.00,0:00:07.00,Default,,0,0,0,,{\\p1}m 0 0 l 10 10{\\p0}\n"
        assertEquals(
            listOf(SubtitleCue(1_500, 3_000, "Hello, there\nfriend")),
            SubtitleParser.parse(ass, SubtitleFormat.ASS),
        )
    }

    @Test fun parsesMicroDvdFramesAtTheGivenRate() {
        val sub = "{25}{75}First|second\n{100}{150}{y:i}Styled\n"
        assertEquals(
            listOf(SubtitleCue(1_000, 3_000, "First\nsecond"), SubtitleCue(4_000, 6_000, "Styled")),
            SubtitleParser.parse(sub, SubtitleFormat.MICRODVD, framesPerSecond = 25.0),
        )
    }

    @Test fun detectsTheFormatFromTheNameOrTheContent() {
        assertEquals(SubtitleFormat.SRT, SubtitleParser.detect("film.en.SRT", ""))
        assertEquals(SubtitleFormat.VTT, SubtitleParser.detect("captions", "\uFEFFWEBVTT\n\n"))
        assertEquals(SubtitleFormat.ASS, SubtitleParser.detect("film.ssa", ""))
        assertEquals(SubtitleFormat.MICRODVD, SubtitleParser.detect("film.sub", "{1}{2}x"))
        assertEquals(SubtitleFormat.SRT, SubtitleParser.detect("unknown.txt", "1\n00:00:01,000 --> 00:00:02,000\nx\n"))
        assertNull(SubtitleParser.detect("film.idx", "# VobSub index file"))
    }

    @Test fun cuesComeBackSortedByStartTime() {
        val srt = "00:00:05,000 --> 00:00:06,000\nB\n\n00:00:01,000 --> 00:00:02,000\nA\n"
        assertEquals(listOf("A", "B"), SubtitleParser.parse(srt, SubtitleFormat.SRT).map { it.text })
    }
}

class SubtitleTrackTest {
    private val track = SubtitleTrack(
        listOf(
            SubtitleCue(1_000, 3_000, "one"),
            SubtitleCue(2_000, 4_000, "two"),
            SubtitleCue(10_000, 11_000, "three"),
        ),
    )

    @Test fun findsEveryCueShowingAtAPosition() {
        assertEquals(emptyList<String>(), track.activeAt(500).map { it.text })
        assertEquals(listOf("one"), track.activeAt(1_000).map { it.text })
        assertEquals(listOf("one", "two"), track.activeAt(2_500).map { it.text })
        assertEquals(listOf("two"), track.activeAt(3_000).map { it.text })
        assertEquals(emptyList<String>(), track.activeAt(5_000).map { it.text })
        assertEquals(listOf("three"), track.activeAt(10_500).map { it.text })
    }

    @Test fun aDelayShiftsWhenCuesAppear() {
        // Subtitles 1.5 s late in the file: a negative delay shows them earlier.
        assertEquals(listOf("three"), track.activeAt(9_000, delayMs = -1_500).map { it.text })
        assertEquals(emptyList<String>(), track.activeAt(1_200, delayMs = 500).map { it.text })
    }
}

class VisiblePictureTest {
    @Test fun aPictureInsideTheContainerIsWhollyVisible() {
        val frame = FrameRect(left = 0f, top = 200f, width = 1080f, height = 608f)
        assertEquals(frame, VideoFrame.visible(frame, 1080f, 2000f))
    }

    @Test fun aZoomedPictureIsCutToTheContainer() {
        val frame = FrameRect(left = -540f, top = -100f, width = 2160f, height = 1216f)
        assertEquals(FrameRect(0f, 0f, 1080f, 1116f), VideoFrame.visible(frame, 1080f, 2000f))
    }

    @Test fun nothingVisibleGivesNothing() {
        assertEquals(null, VideoFrame.visible(FrameRect(0f, 0f, 0f, 0f), 1080f, 2000f))
        assertEquals(null, VideoFrame.visible(FrameRect(2000f, 0f, 100f, 100f), 1080f, 2000f))
        assertEquals(null, VideoFrame.visible(FrameRect(0f, 0f, 100f, 100f), 0f, 0f))
    }
}

class SubtitleTextTest {
    @Test fun byteOrderMarksDecideTheEncoding() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "héllo".toByteArray(Charsets.UTF_8)
        assertEquals("héllo", SubtitleText.decode(utf8))
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "héllo".toByteArray(Charsets.UTF_16LE)
        assertEquals("héllo", SubtitleText.decode(utf16))
    }

    @Test fun validUtf8IsReadAsUtf8AndAnythingElseAsWesternEuropean() {
        assertEquals("naïve café", SubtitleText.decode("naïve café".toByteArray(Charsets.UTF_8)))
        assertEquals("naïve café", SubtitleText.decode("naïve café".toByteArray(charset("windows-1252"))))
    }

    @Test fun aChosenEncodingWinsOverGuessing() {
        val cyrillic = "Привет".toByteArray(charset("windows-1251"))
        assertEquals("Привет", SubtitleText.decode(cyrillic, "windows-1251"))
        // An unknown name falls back to guessing instead of failing.
        assertEquals("plain", SubtitleText.decode("plain".toByteArray(), "no-such-charset"))
    }
}
