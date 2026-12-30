package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun clip(id: String, start: Long = 0, end: Long = 60_000, source: Long = 60_000, width: Int = 1920, height: Int = 1080) =
    Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = source, startMs = start, endMs = end, width = width, height = height)

private fun project(vararg clips: Clip, video: VideoExportSettings = VideoExportSettings()) =
    Project(id = "p1", name = "Holiday", kind = ProjectKind.VIDEO, createdAtMs = 1_000, updatedAtMs = 2_000, clips = clips.toList(), video = video)

class TimelineTest {
    private val three = project(clip("a", 0, 20_000), clip("b", 10_000, 40_000), clip("c", 0, 10_000))

    @Test fun clipsStartWhereTheOnesBeforeThemEnd() {
        assertEquals(listOf(0L, 20_000L, 50_000L), Timeline.starts(three))
        assertEquals(20_000L, Timeline.startOf(three, "b"))
        assertNull(Timeline.startOf(three, "missing"))
    }

    @Test fun aPlaceInAClipBecomesATimeOnTheTimeline() {
        // Clip b uses its source from 10 s; 15 s into the source is 5 s into the clip.
        assertEquals(25_000L, Timeline.toTimeline(three, 1, 15_000))
        // Outside the used part is held to the clip's own edges.
        assertEquals(20_000L, Timeline.toTimeline(three, 1, 0))
        assertEquals(50_000L, Timeline.toTimeline(three, 1, 99_000))
        assertEquals(0L, Timeline.toTimeline(three, 7, 5_000))
    }

    @Test fun theClipUnderATimeIsFoundAndTheEndBelongsToTheLastClip() {
        assertEquals(0, Timeline.clipIndexAt(three, 0))
        assertEquals(1, Timeline.clipIndexAt(three, 20_000))
        assertEquals(2, Timeline.clipIndexAt(three, 59_999))
        assertEquals(2, Timeline.clipIndexAt(three, 60_000))
        assertEquals(0, Timeline.clipIndexAt(three, -5))
        assertEquals(-1, Timeline.clipIndexAt(project(), 0))
    }

    @Test fun splittingAtATimelinePositionCutsTheClipUnderIt() {
        val split = Timeline.split(three, 30_000, "b2")
        assertEquals(listOf("a", "b", "b2", "c"), split.clips.map { it.id })
        assertEquals(10_000L to 20_000L, split.clips[1].startMs to split.clips[1].endMs)
        assertEquals(20_000L to 40_000L, split.clips[2].startMs to split.clips[2].endMs)
        assertEquals(three.durationMs, split.durationMs)
    }

    @Test fun splittingOnAJoinOrOutsideTheProjectChangesNothing() {
        assertSame(three, Timeline.split(three, 20_000, "x"))
        assertSame(three, Timeline.split(three, 20_050, "x"))
        assertSame(three, Timeline.split(three, 60_000, "x"))
        assertSame(three, Timeline.split(three, -1, "x"))
    }

    @Test fun aClipMovesOnePlaceAndStopsAtTheEnds() {
        assertEquals(listOf("b", "a", "c"), Timeline.moveBy(three, "a", 1).clips.map { it.id })
        assertEquals(listOf("a", "c", "b"), Timeline.moveBy(three, "c", -1).clips.map { it.id })
        assertSame(three, Timeline.moveBy(three, "a", -1))
        assertSame(three, Timeline.moveBy(three, "c", 1))
        assertSame(three, Timeline.moveBy(three, "missing", 1))
    }

    @Test fun newClipsGoAfterTheChosenClipOrAtTheEnd() {
        val extra = listOf(clip("x"), clip("y"))
        assertEquals(listOf("a", "x", "y", "b", "c"), Timeline.insertAfter(three, "a", extra).clips.map { it.id })
        assertEquals(listOf("a", "b", "c", "x", "y"), Timeline.insertAfter(three, null, extra).clips.map { it.id })
        assertEquals(listOf("a", "b", "c", "x", "y"), Timeline.insertAfter(three, "missing", extra).clips.map { it.id })
        assertSame(three, Timeline.insertAfter(three, "a", emptyList()))
    }

    @Test fun aTimeNearAJoinSnapsToIt() {
        assertEquals(20_000L, Timeline.snap(three, 19_800, 300))
        assertEquals(20_000L, Timeline.snap(three, 20_250, 300))
        assertEquals(0L, Timeline.snap(three, 120, 300))
        assertEquals(60_000L, Timeline.snap(three, 59_900, 300))
        assertEquals(30_000L, Timeline.snap(three, 30_000, 300))
        assertEquals(19_800L, Timeline.snap(three, 19_800, 0))
    }
}

class TimelineLayoutTest {
    private val three = project(clip("a", 0, 20_000), clip("b", 0, 500), clip("c", 0, 10_000))

    @Test fun blocksAreAsWideAsTheirLengthButNeverTooNarrowToTouch() {
        assertEquals(listOf(200f, 48f, 100f), TimelineLayout.widths(three, pxPerSecond = 10f, minPx = 48f))
    }

    @Test fun timeAndPlaceAgreeInBothDirections() {
        val widths = TimelineLayout.widths(three, pxPerSecond = 10f, minPx = 48f)
        assertEquals(100f, TimelineLayout.xOf(three, widths, 10_000), 0.01f)
        // Half way through the short clip is half way across its widened block.
        assertEquals(224f, TimelineLayout.xOf(three, widths, 20_250), 0.01f)
        assertEquals(348f, TimelineLayout.xOf(three, widths, 30_500), 0.01f)
        assertEquals(348f, TimelineLayout.xOf(three, widths, 99_000), 0.01f)
        assertEquals(10_000L, TimelineLayout.timeAt(three, widths, 100f))
        assertEquals(20_250L, TimelineLayout.timeAt(three, widths, 224f))
        assertEquals(25_500L, TimelineLayout.timeAt(three, widths, 298f))
        assertEquals(30_500L, TimelineLayout.timeAt(three, widths, 9_000f))
        assertEquals(0L, TimelineLayout.timeAt(three, widths, -4f))
    }

    @Test fun onlyTheBlocksInOrNearTheViewAreTheOnesToDraw() {
        val widths = List(100) { 50f }
        // Nothing scrolled, a view 200 wide: blocks 0 to 3 are in it; with a margin of 100, two more.
        assertEquals(TimelineLayout.InView(0, 3, 0f, 4_800f), TimelineLayout.inView(widths, 0f, 200f, 0f))
        assertEquals(TimelineLayout.InView(0, 5, 0f, 4_700f), TimelineLayout.inView(widths, 0f, 200f, 100f))
        // Scrolled into the middle: what is left out on either side adds up to the whole row with what is drawn.
        val middle = TimelineLayout.inView(widths, 2_025f, 200f, 100f)
        assertEquals(TimelineLayout.InView(38, 46, 1_900f, 2_650f), middle)
        assertEquals(5_000f, middle.before + (middle.first..middle.last).sumOf { widths[it].toDouble() }.toFloat() + middle.after, 0.01f)
        // At the far end, and scrolled past it: the last block is still drawn.
        assertEquals(TimelineLayout.InView(94, 99, 4_700f, 0f), TimelineLayout.inView(widths, 4_800f, 200f, 100f))
        assertEquals(TimelineLayout.InView(99, 99, 4_950f, 0f), TimelineLayout.inView(widths, 9_000f, 200f, 0f))
        // A block that only touches the view's edge is not in it; one that reaches a little into it is.
        assertEquals(1, TimelineLayout.inView(widths, 50f, 100f, 0f).first)
        assertEquals(0, TimelineLayout.inView(widths, 49f, 100f, 0f).first)
        assertEquals(2, TimelineLayout.inView(widths, 50f, 100f, 0f).last)
    }

    @Test fun aRowThatFitsOrIsEmptyIsDrawnWhole() {
        assertEquals(TimelineLayout.InView(0, 2, 0f, 0f), TimelineLayout.inView(listOf(100f, 48f, 60f), 0f, 1_000f, 200f))
        val none = TimelineLayout.inView(emptyList(), 0f, 1_000f, 200f)
        assertTrue(none.last < none.first)
        assertEquals(0f, none.before + none.after, 0f)
    }

    @Test fun anEmptyProjectHasNoWidthAndNoTime() {
        val empty = project()
        assertTrue(TimelineLayout.widths(empty, 10f, 48f).isEmpty())
        assertEquals(0f, TimelineLayout.xOf(empty, emptyList(), 5_000), 0f)
        assertEquals(0L, TimelineLayout.timeAt(empty, emptyList(), 50f))
    }
}

class CanvasTest {
    @Test fun oneClipInItsOwnShapeNeedsNoCanvas() {
        assertNull(ExportPlan.canvas(project(clip("a"))))
        assertNull(ExportPlan.canvas(project()))
    }

    @Test fun severalClipsShareTheFirstClipsShape() {
        val mixed = project(clip("a", width = 1920, height = 1080), clip("b", width = 1080, height = 1920))
        assertEquals(FrameSize(1920, 1080), ExportPlan.canvas(mixed))
    }

    @Test fun theCanvasIsAsLargeAsTheLargestClipUnlessASmallerSizeIsChosen() {
        val mixed = project(clip("a", width = 1280, height = 720), clip("b", width = 3840, height = 2160))
        assertEquals(FrameSize(3840, 2160), ExportPlan.canvas(mixed))
        assertEquals(FrameSize(1280, 720), ExportPlan.canvas(mixed.copy(video = VideoExportSettings(shortSide = 720))))
        // A size larger than any clip is not used: nothing is enlarged beyond the largest clip.
        assertEquals(FrameSize(3840, 2160), ExportPlan.canvas(mixed.copy(video = VideoExportSettings(shortSide = 4320))))
        assertEquals(listOf(0, 1440, 1080, 720, 480), ExportPlan.shortSides(mixed))
    }

    @Test fun aChosenShapeSetsTheCanvasEvenForOneClip() {
        val one = project(clip("a"), video = VideoExportSettings(shape = CanvasShape.TALL_9_16))
        assertEquals(FrameSize(1080, 1920), ExportPlan.canvas(one))
        assertEquals(FrameSize(1080, 1080), ExportPlan.canvas(one.copy(video = VideoExportSettings(shape = CanvasShape.SQUARE))))
        assertEquals(FrameSize(960, 720), ExportPlan.canvas(one.copy(video = VideoExportSettings(shape = CanvasShape.CLASSIC_4_3, shortSide = 720))))
        assertEquals(FrameSize(1080, 1350), ExportPlan.canvas(one.copy(video = VideoExportSettings(shape = CanvasShape.TALL_4_5))))
    }

    @Test fun sidesAreEvenAndTheLongSideIsCapped() {
        val odd = project(clip("a", width = 1281, height = 721), clip("b", width = 1281, height = 721))
        val size = ExportPlan.canvas(odd)!!
        assertEquals(0, size.width % 2)
        assertEquals(0, size.height % 2)
        val wide = project(clip("a", width = 3840, height = 2160), video = VideoExportSettings(shape = CanvasShape.CINEMA_21_9))
        val capped = ExportPlan.canvas(wide)!!
        assertEquals(3840, capped.width)
        assertEquals(1646, capped.height)
    }

    @Test fun clipsOfUnknownSizeAreTreatedAsFullHd() {
        val unknown = project(clip("a", width = 0, height = 0), clip("b", width = 0, height = 0))
        assertEquals(FrameSize(1920, 1080), ExportPlan.canvas(unknown))
        // A known clip later in the list gives the shape when the first is unknown.
        val later = project(clip("a", width = 0, height = 0), clip("b", width = 720, height = 1280))
        assertEquals(FrameSize(720, 1280), ExportPlan.canvas(later))
    }

    @Test fun aSmallerSizeIsOnlyOfferedWhereItWouldTakeEffect() {
        // One clip of unknown size is exported as it is: there is nothing to choose.
        assertEquals(listOf(0), ExportPlan.shortSides(project(clip("a", width = 0, height = 0))))
        val joined = project(clip("a", width = 0, height = 0), clip("b", width = 0, height = 0))
        assertEquals(listOf(0, 720, 480), ExportPlan.shortSides(joined))
        assertEquals(FrameSize(1280, 720), ExportPlan.canvas(joined.copy(video = VideoExportSettings(shortSide = 720))))
        assertEquals(listOf(0, 720, 480), ExportPlan.shortSides(project(clip("a"))))
    }

    @Test fun theBitrateIsBudgetedForTheCanvas() {
        val small = project(clip("a", width = 1280, height = 720), clip("b", width = 1280, height = 720))
        val large = project(clip("a", width = 1280, height = 720), clip("b", width = 3840, height = 2160))
        assertEquals(ExportPlan.videoBitrate(1280, 720, VideoCodec.H264, ExportQuality.MEDIUM), ExportPlan.videoBitrate(small))
        assertEquals(ExportPlan.videoBitrate(3840, 2160, VideoCodec.H264, ExportQuality.MEDIUM), ExportPlan.videoBitrate(large))
    }

    @Test fun theShapeIsSavedWithTheProjectAndOldFilesOpenWithoutIt() {
        val saved = project(clip("a"), clip("b"), video = VideoExportSettings(shape = CanvasShape.SQUARE))
        val read = (ProjectCodec.decode(ProjectCodec.encode(saved)) as ProjectDecodeResult.Ok).project
        assertEquals(CanvasShape.SQUARE, read.video.shape)
        val old = ProjectCodec.encode(saved).replace("\"shape\":\"SQUARE\",", "")
        assertEquals(CanvasShape.ORIGINAL, (ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project.video.shape)
        val strange = ProjectCodec.encode(saved).replace("\"shape\":\"SQUARE\"", "\"shape\":\"HEXAGON\"")
        assertEquals(CanvasShape.ORIGINAL, (ProjectCodec.decode(strange) as ProjectDecodeResult.Ok).project.video.shape)
    }
}
