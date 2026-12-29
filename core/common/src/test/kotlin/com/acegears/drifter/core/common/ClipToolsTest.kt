package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun clip(id: String, start: Long = 0, end: Long = 60_000, source: Long = 60_000, width: Int = 1920, height: Int = 1080) =
    Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = source, startMs = start, endMs = end, width = width, height = height)

private fun project(vararg clips: Clip, video: VideoExportSettings = VideoExportSettings()) =
    Project(id = "p1", name = "Holiday", kind = ProjectKind.VIDEO, createdAtMs = 1_000, updatedAtMs = 2_000, clips = clips.toList(), video = video)

private fun Project.clip(id: String) = clips.first { it.id == id }

class ClipSpeedTest {
    private val one = project(clip("a", 10_000, 30_000), clip("b", 0, 10_000))

    @Test fun aFasterClipIsShorterOnTheTimelineAndASlowerOneLonger() {
        val fast = ProjectEditor.setSpeed(one, "a", 2f)
        assertEquals(20_000L, fast.clip("a").sourceSpanMs)
        assertEquals(10_000L, fast.clip("a").durationMs)
        assertEquals(20_000L, fast.durationMs)
        assertEquals(listOf(0L, 10_000L), Timeline.starts(fast))
        val slow = ProjectEditor.setSpeed(one, "a", 0.5f)
        assertEquals(40_000L, slow.clip("a").durationMs)
    }

    @Test fun speedIsHeldBetweenAQuarterAndFourTimes() {
        assertEquals(4f, ProjectEditor.setSpeed(one, "a", 99f).clip("a").speed)
        assertEquals(0.25f, ProjectEditor.setSpeed(one, "a", 0f).clip("a").speed)
        assertSame(one, ProjectEditor.setSpeed(one, "a", Float.NaN))
        assertSame(one, ProjectEditor.setSpeed(one, "a", 1f))
        assertSame(one, ProjectEditor.setSpeed(one, "missing", 2f))
    }

    @Test fun aTimeOnTheTimelineFindsThePlaceInAFastClipsSource() {
        val fast = ProjectEditor.setSpeed(one, "a", 2f)
        // Five seconds into a clip at double speed is ten seconds into what it uses.
        assertEquals(ClipPosition(0, 20_000), ProjectEditor.locate(fast, 5_000))
        assertEquals(ClipPosition(1, 0), ProjectEditor.locate(fast, 10_000))
        assertEquals(5_000L, Timeline.toTimeline(fast, 0, 20_000))
        assertEquals(10_000L, Timeline.toTimeline(fast, 0, 99_000))
    }

    @Test fun splittingAFastClipCutsItWhereThePlayheadIs() {
        val fast = ProjectEditor.setSpeed(one, "a", 2f)
        val cut = Timeline.split(fast, 5_000, "a2")
        assertEquals(listOf(10_000L to 20_000L, 20_000L to 30_000L), cut.clips.take(2).map { it.startMs to it.endMs })
        assertEquals(listOf(2f, 2f), cut.clips.take(2).map { it.speed })
        assertEquals(fast.durationMs, cut.durationMs)
    }

    @Test fun aVeryShortFastClipStillCountsAsExportable() {
        // 100 ms of source at four times speed is 25 ms on the timeline: short, but a real clip.
        val tiny = ProjectEditor.setSpeed(project(clip("a", 0, 100)), "a", 4f)
        assertEquals(25L, tiny.clip("a").durationMs)
        assertTrue(tiny.isExportable)
    }
}

class ClipSoundTest {
    private val one = project(clip("a", 0, 10_000))

    @Test fun volumeIsHeldBetweenSilentAndDouble() {
        assertEquals(0.5f, ProjectEditor.setVolume(one, "a", 0.5f).clip("a").volume)
        assertEquals(2f, ProjectEditor.setVolume(one, "a", 7f).clip("a").volume)
        assertEquals(0f, ProjectEditor.setVolume(one, "a", -1f).clip("a").volume)
        assertSame(one, ProjectEditor.setVolume(one, "a", Float.NaN))
        assertSame(one, ProjectEditor.setVolume(one, "a", 1f))
    }

    @Test fun fadesNeverOverlapAndNeverOutlastTheClip() {
        val both = ProjectEditor.setFades(one, "a", 2_000, 3_000).clip("a")
        assertEquals(2_000L to 3_000L, both.fadeInMs to both.fadeOutMs)
        val tooLong = ProjectEditor.setFades(one, "a", 8_000, 8_000).clip("a")
        assertEquals(8_000L to 2_000L, tooLong.fadeInMs to tooLong.fadeOutMs)
        val negative = ProjectEditor.setFades(one, "a", -5, -5)
        assertSame(one, negative)
    }

    @Test fun fadesAreRefittedWhenTheClipGetsShorter() {
        val faded = ProjectEditor.setFades(one, "a", 4_000, 4_000)
        val trimmed = ProjectEditor.trimClip(faded, "a", 0, 5_000).clip("a")
        assertEquals(4_000L to 1_000L, trimmed.fadeInMs to trimmed.fadeOutMs)
        // Double speed halves the clip's time, and the fades with it.
        val fast = ProjectEditor.setSpeed(faded, "a", 2f).clip("a")
        assertEquals(5_000L, fast.durationMs)
        assertEquals(4_000L to 1_000L, fast.fadeInMs to fast.fadeOutMs)
    }

    @Test fun aSplitLeavesNoFadeInTheMiddle() {
        val faded = ProjectEditor.setFades(one, "a", 1_000, 2_000)
        val cut = ProjectEditor.splitClip(faded, "a", 5_000, "a2")
        assertEquals(1_000L to 0L, cut.clip("a").fadeInMs to cut.clip("a").fadeOutMs)
        assertEquals(0L to 2_000L, cut.clip("a2").fadeInMs to cut.clip("a2").fadeOutMs)
    }

    @Test fun loudnessFollowsVolumeAndTheFades() {
        val shaped = ProjectEditor.setFades(ProjectEditor.setVolume(one, "a", 0.5f), "a", 2_000, 4_000).clip("a")
        assertEquals(0f, ClipSound.gainAt(shaped, 0), 1e-6f)
        assertEquals(0.25f, ClipSound.gainAt(shaped, 1_000), 1e-6f)
        assertEquals(0.5f, ClipSound.gainAt(shaped, 2_000), 1e-6f)
        assertEquals(0.5f, ClipSound.gainAt(shaped, 6_000), 1e-6f)
        assertEquals(0.25f, ClipSound.gainAt(shaped, 8_000), 1e-6f)
        assertEquals(0f, ClipSound.gainAt(shaped, 10_000), 1e-6f)
        // Outside the clip there is nothing to hear.
        assertEquals(0f, ClipSound.gainAt(shaped, -1), 1e-6f)
        assertEquals(0f, ClipSound.gainAt(shaped, 10_001), 1e-6f)
    }

    @Test fun aMutedClipIsSilentWhateverItsVolume() {
        val muted = ProjectEditor.setMuted(ProjectEditor.setVolume(one, "a", 2f), "a", true).clip("a")
        assertEquals(0f, ClipSound.gainAt(muted, 5_000), 1e-6f)
        assertFalse(ClipSound.isUntouched(muted))
        assertTrue(ClipSound.isUntouched(one.clip("a")))
        assertFalse(ClipSound.isUntouched(ProjectEditor.setFades(one, "a", 500, 0).clip("a")))
    }
}

class ClipLookTest {
    private val one = project(clip("a", width = 1920, height = 1080))

    @Test fun turningGoesRoundInQuarters() {
        val once = ProjectEditor.rotate(one, "a", 1)
        assertEquals(1, once.clip("a").quarterTurns)
        assertEquals(0, ProjectEditor.rotate(once, "a", 3).clip("a").quarterTurns)
        assertEquals(3, ProjectEditor.rotate(one, "a", -1).clip("a").quarterTurns)
        assertSame(one, ProjectEditor.rotate(one, "a", 4))
    }

    @Test fun aQuarterTurnSwapsThePicturesSides() {
        assertEquals(FrameSize(1920, 1080), ClipLook.shownSize(one.clip("a")))
        assertEquals(FrameSize(1080, 1920), ClipLook.shownSize(ProjectEditor.rotate(one, "a", 1).clip("a")))
        assertEquals(FrameSize(1920, 1080), ClipLook.shownSize(ProjectEditor.rotate(one, "a", 2).clip("a")))
        assertNull(ClipLook.shownSize(clip("x", width = 0, height = 0)))
    }

    @Test fun flippingIsRememberedPerDirection() {
        val flipped = ProjectEditor.setFlip(one, "a", horizontal = true, vertical = false).clip("a")
        assertTrue(flipped.flipHorizontal)
        assertFalse(flipped.flipVertical)
        assertSame(one, ProjectEditor.setFlip(one, "a", horizontal = false, vertical = false))
    }

    @Test fun aCropIsHeldInsideThePictureAndKeepsAMinimumSize() {
        val half = ProjectEditor.setCrop(one, "a", CropRect(0.25f, 0f, 0.75f, 1f)).clip("a")
        assertEquals(CropRect(0.25f, 0f, 0.75f, 1f), half.crop)
        assertEquals(FrameSize(960, 1080), ClipLook.shownSize(half))
        val outside = ProjectEditor.setCrop(one, "a", CropRect(-1f, -1f, 3f, 3f))
        assertSame(one, outside)
        val sliver = ProjectEditor.setCrop(one, "a", CropRect(0.5f, 0.5f, 0.51f, 0.51f)).clip("a").crop
        assertEquals(CropRect.MIN_SIDE, sliver.width, 1e-4f)
        assertEquals(CropRect.MIN_SIDE, sliver.height, 1e-4f)
        // A sliver at the far edge is moved in, not pushed out of the picture.
        val edge = ProjectEditor.setCrop(one, "a", CropRect(0.99f, 0f, 1f, 1f)).clip("a").crop
        assertEquals(1f, edge.right, 1e-6f)
        assertEquals(0.9f, edge.left, 1e-4f)
    }

    @Test fun cropComesBeforeTheTurn() {
        val cropped = ProjectEditor.setCrop(one, "a", CropRect(0f, 0f, 0.5f, 1f))
        assertEquals(FrameSize(1080, 960), ClipLook.shownSize(ProjectEditor.rotate(cropped, "a", 1).clip("a")))
    }

    @Test fun theLookCanBePutBackWithoutTouchingSoundOrSpeed() {
        var changed = ProjectEditor.rotate(one, "a", 1)
        changed = ProjectEditor.setFlip(changed, "a", horizontal = true, vertical = true)
        changed = ProjectEditor.setCrop(changed, "a", CropRect(0.1f, 0.1f, 0.9f, 0.9f))
        changed = ProjectEditor.setSpeed(ProjectEditor.setVolume(changed, "a", 0.5f), "a", 2f)
        assertFalse(ClipLook.isUntouched(changed.clip("a")))
        val reset = ProjectEditor.resetLook(changed, "a").clip("a")
        assertTrue(ClipLook.isUntouched(reset))
        assertEquals(0.5f, reset.volume)
        assertEquals(2f, reset.speed)
        assertSame(one, ProjectEditor.resetLook(one, "a"))
    }

    @Test fun theExportCanvasFollowsWhatIsShownNotTheFile() {
        val two = project(clip("a", width = 1920, height = 1080), clip("b", width = 1280, height = 720))
        assertEquals(FrameSize(1920, 1080), ExportPlan.canvas(two))
        // The first clip turned on its side makes an upright picture.
        assertEquals(FrameSize(1080, 1920), ExportPlan.canvas(ProjectEditor.rotate(two, "a", 1)))
        // One clip with its look changed has to be drawn again, at the size it now shows.
        val lone = ProjectEditor.setCrop(one, "a", CropRect(0f, 0f, 0.5f, 1f))
        assertNull(ExportPlan.canvas(one))
        assertEquals(FrameSize(960, 1080), ExportPlan.canvas(lone))
    }
}

class ClipToolsForExportTest {
    private val one = project(clip("a", 0, 10_000))

    @Test fun loudnessIsKnownToTheMicrosecondSoAFadeHasNoSteps() {
        val faded = ProjectEditor.setFades(one, "a", 1_000, 0).clip("a")
        // One sample at 48 kHz is about 21 microseconds; neighbouring samples differ.
        assertEquals(0.5f, ClipSound.gainAtUs(faded, 500_000), 1e-6f)
        assertTrue(ClipSound.gainAtUs(faded, 500_021) > ClipSound.gainAtUs(faded, 500_000))
        assertEquals(ClipSound.gainAt(faded, 250), ClipSound.gainAtUs(faded, 250_000), 1e-6f)
    }

    @Test fun aCropIsGivenAsEdgesFromTheMiddleOfThePicture() {
        // The renderer measures from the centre: -1 is left or bottom, 1 is right or top.
        assertEquals(CropEdges(-0.5f, 0.5f, -1f, 1f), ClipLook.cropEdges(CropRect(0.25f, 0f, 0.75f, 1f)))
        // The top quarter of the picture.
        assertEquals(CropEdges(-1f, 1f, 0.5f, 1f), ClipLook.cropEdges(CropRect(0f, 0f, 1f, 0.25f)))
        assertEquals(CropEdges(-1f, 1f, -1f, 1f), ClipLook.cropEdges(CropRect.FULL))
    }

    @Test fun clockwiseQuarterTurnsBecomeDegreesTheOtherWay() {
        assertEquals(0f, ClipLook.counterClockwiseDegrees(one.clip("a")))
        assertEquals(270f, ClipLook.counterClockwiseDegrees(ProjectEditor.rotate(one, "a", 1).clip("a")))
        assertEquals(180f, ClipLook.counterClockwiseDegrees(ProjectEditor.rotate(one, "a", 2).clip("a")))
        assertEquals(90f, ClipLook.counterClockwiseDegrees(ProjectEditor.rotate(one, "a", 3).clip("a")))
    }

    @Test fun flippingWhatIsSeenFlipsTheRightWayOnATurnedPicture() {
        // Upright: left-right as seen is left-right in the file.
        assertTrue(ProjectEditor.flipAsSeen(one, "a", horizontal = true).clip("a").flipHorizontal)
        // On its side, what looks like left-right is top-bottom in the file.
        val turned = ProjectEditor.rotate(one, "a", 1)
        val flipped = ProjectEditor.flipAsSeen(turned, "a", horizontal = true).clip("a")
        assertTrue(flipped.flipVertical)
        assertFalse(flipped.flipHorizontal)
        // Flipping twice is no flip.
        assertEquals(turned, ProjectEditor.flipAsSeen(ProjectEditor.flipAsSeen(turned, "a", horizontal = true), "a", horizontal = true))
    }
}

class CropAsSeenTest {
    private val one = project(clip("a", width = 1920, height = 1080))
    private fun assertRect(expected: CropRect, actual: CropRect) {
        val text = "expected $expected, got $actual"
        assertEquals(text, expected.left, actual.left, 1e-5f)
        assertEquals(text, expected.top, actual.top, 1e-5f)
        assertEquals(text, expected.right, actual.right, 1e-5f)
        assertEquals(text, expected.bottom, actual.bottom, 1e-5f)
    }

    @Test fun onAnUprightPictureWhatIsSeenIsWhatIsInTheFile() {
        val leftHalf = CropRect(0f, 0f, 0.5f, 1f)
        val cropped = ProjectEditor.setCropAsSeen(one, "a", leftHalf).clip("a")
        assertRect(leftHalf, cropped.crop)
        assertRect(leftHalf, ClipLook.cropAsSeen(cropped))
    }

    @Test fun onATurnedPictureTheLeftHalfSeenIsTheBottomHalfOfTheFile() {
        // Turned clockwise, the file's bottom edge stands on the left.
        val turned = ProjectEditor.rotate(one, "a", 1)
        val cropped = ProjectEditor.setCropAsSeen(turned, "a", CropRect(0f, 0f, 0.5f, 1f)).clip("a")
        assertRect(CropRect(0f, 0.5f, 1f, 1f), cropped.crop)
        assertRect(CropRect(0f, 0f, 0.5f, 1f), ClipLook.cropAsSeen(cropped))
    }

    @Test fun onAMirroredPictureTheLeftSeenIsTheRightOfTheFile() {
        val flipped = ProjectEditor.setFlip(one, "a", horizontal = true, vertical = false)
        val cropped = ProjectEditor.setCropAsSeen(flipped, "a", CropRect(0f, 0f, 0.25f, 1f)).clip("a")
        assertRect(CropRect(0.75f, 0f, 1f, 1f), cropped.crop)
    }

    @Test fun whatIsSeenAndWhatIsStoredAgreeForEveryTurnAndFlip() {
        val seen = CropRect(0.1f, 0.2f, 0.7f, 0.9f)
        for (turns in 0..3) for (horizontal in listOf(false, true)) for (vertical in listOf(false, true)) {
            var changed = ProjectEditor.rotate(one, "a", turns)
            changed = ProjectEditor.setFlip(changed, "a", horizontal, vertical)
            val cropped = ProjectEditor.setCropAsSeen(changed, "a", seen).clip("a")
            assertRect(seen, ClipLook.cropAsSeen(cropped))
        }
    }

    @Test fun turningACroppedPictureKeepsTheSamePartOfIt() {
        // The crop belongs to the file, so a turn afterwards shows the same part, turned.
        val cropped = ProjectEditor.setCropAsSeen(one, "a", CropRect(0f, 0f, 0.5f, 1f))
        val turned = ProjectEditor.rotate(cropped, "a", 1).clip("a")
        assertRect(CropRect(0f, 0f, 0.5f, 1f), turned.crop)
        assertRect(CropRect(0f, 0f, 1f, 0.5f), ClipLook.cropAsSeen(turned))
    }
}

class ClipSummaryTest {
    private val one = project(clip("a", 0, 10_000))

    @Test fun anUntouchedClipHasNothingToSay() {
        assertEquals("", ClipLook.summary(one.clip("a")))
    }

    @Test fun everyChangeIsNamedInWords() {
        var changed = ProjectEditor.setSpeed(one, "a", 2f)
        changed = ProjectEditor.setVolume(changed, "a", 0.5f)
        changed = ProjectEditor.setFades(changed, "a", 1_000, 0)
        changed = ProjectEditor.rotate(changed, "a", 1)
        changed = ProjectEditor.setFlip(changed, "a", horizontal = true, vertical = false)
        changed = ProjectEditor.setCrop(changed, "a", CropRect(0f, 0f, 0.5f, 1f))
        assertEquals("2× speed · volume 50 % · fades · turned · mirrored · cropped", ClipLook.summary(changed.clip("a")))
        assertEquals("0.25× speed", ClipLook.summary(ProjectEditor.setSpeed(one, "a", 0.25f).clip("a")))
        assertEquals("1.5× speed", ClipLook.summary(ProjectEditor.setSpeed(one, "a", 1.5f).clip("a")))
    }
}

class PreviewFrameTest {
    @Test fun thePreviewsFrameIsTheExportsShapeAtAModestSize() {
        // Several clips: the export's canvas, 1920 x 1080, brought down to the preview's limit.
        val two = project(clip("a", width = 1920, height = 1080), clip("b", width = 1280, height = 720))
        assertEquals(FrameSize(1280, 720), ExportPlan.previewFrame(two))
        // Small pictures are not enlarged.
        assertEquals(FrameSize(320, 240), ExportPlan.previewFrame(project(clip("a", width = 320, height = 240))))
        // A chosen shape is the frame's shape.
        val square = project(clip("a", width = 1920, height = 1080), video = VideoExportSettings(shape = CanvasShape.SQUARE))
        assertEquals(FrameSize(1080, 1080), ExportPlan.previewFrame(square))
    }

    @Test fun oneClipIsFramedAsItIsShown() {
        val lone = project(clip("a", width = 3840, height = 2160))
        assertEquals(FrameSize(1280, 720), ExportPlan.previewFrame(lone))
        assertEquals(FrameSize(720, 1280), ExportPlan.previewFrame(ProjectEditor.rotate(lone, "a", 1)))
        // Sides are even, as the renderer wants.
        assertEquals(FrameSize(1280, 854), ExportPlan.previewFrame(project(clip("a", width = 1500, height = 1001))))
    }

    @Test fun aPictureOfUnknownSizeIsGivenAnOrdinaryFrame() {
        assertEquals(FrameSize(1280, 720), ExportPlan.previewFrame(project(clip("a", width = 0, height = 0))))
        assertEquals(FrameSize(1280, 720), ExportPlan.previewFrame(project()))
    }
}

class ClipToolsCodecTest {
    @Test fun everyClipToolSurvivesBeingSavedAndLoaded() {
        var made = project(clip("a", 0, 20_000), clip("b"))
        made = ProjectEditor.setVolume(made, "a", 1.5f)
        made = ProjectEditor.setFades(made, "a", 500, 750)
        made = ProjectEditor.setSpeed(made, "a", 0.5f)
        made = ProjectEditor.rotate(made, "a", 3)
        made = ProjectEditor.setFlip(made, "a", horizontal = true, vertical = false)
        made = ProjectEditor.setCrop(made, "a", CropRect(0.125f, 0.25f, 0.875f, 0.75f))
        val read = (ProjectCodec.decode(ProjectCodec.encode(made)) as ProjectDecodeResult.Ok).project
        assertEquals(made, read)
    }

    @Test fun aFileFromBeforeTheToolsOpensWithEveryToolAtRest() {
        val old = """{"format":2,"id":"p1","name":"Old","kind":"VIDEO","created":1,"updated":2,
            "clips":[{"id":"a","uri":"content://media/video/a","name":"a.mp4","duration":60000,"start":0,"end":60000,
            "muted":false,"width":1920,"height":1080}]}"""
        val read = (ProjectCodec.decode(old) as ProjectDecodeResult.Ok).project.clips.single()
        assertTrue(ClipLook.isUntouched(read))
        assertTrue(ClipSound.isUntouched(read))
        assertEquals(1f, read.speed)
    }

    @Test fun valuesThatMakeNoSenseAreRepairedOnLoad() {
        val odd = """{"format":2,"id":"p1","name":"Odd","kind":"VIDEO","created":1,"updated":2,
            "clips":[{"id":"a","uri":"content://media/video/a","name":"a.mp4","duration":60000,"start":0,"end":10000,
            "volume":50,"fadeIn":99999,"fadeOut":99999,"speed":-3,"turns":7,"crop":[0.9,0.9,0.1,"x"]}]}"""
        val read = (ProjectCodec.decode(odd) as ProjectDecodeResult.Ok).project.clips.single()
        assertEquals(2f, read.volume)
        assertEquals(0.25f, read.speed)
        assertEquals(3, read.quarterTurns)
        assertEquals(CropRect.FULL, read.crop)
        assertTrue((read.fadeInMs + read.fadeOutMs) <= read.durationMs)
    }
}
