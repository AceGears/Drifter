package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun clip(id: String, start: Long = 0, end: Long = 60_000, source: Long = 60_000) =
    Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = source, startMs = start, endMs = end, width = 1920, height = 1080)

private fun project(vararg clips: Clip) =
    Project(id = "p1", name = "Holiday", kind = ProjectKind.VIDEO, createdAtMs = 1_000, updatedAtMs = 2_000, clips = clips.toList())

class ProjectEditorTest {
    @Test fun trimmingClampsToTheSourceAndKeepsAMinimumLength() {
        val trimmed = ProjectEditor.trimClip(project(clip("a")), "a", 10_000, 20_000)
        assertEquals(10_000, trimmed.clips[0].startMs)
        assertEquals(20_000, trimmed.clips[0].endMs)
        val clamped = ProjectEditor.trimClip(project(clip("a")), "a", -5_000, 999_000)
        assertEquals(0, clamped.clips[0].startMs)
        assertEquals(60_000, clamped.clips[0].endMs)
        // An end before the start is pulled to the shortest clip allowed, not to a negative length.
        val tiny = ProjectEditor.trimClip(project(clip("a")), "a", 30_000, 10_000)
        assertEquals(30_000, tiny.clips[0].startMs)
        assertEquals(30_000 + ProjectEditor.MIN_CLIP_MS, tiny.clips[0].endMs)
    }

    @Test fun splittingMakesTwoClipsThatCoverTheSameRange() {
        val split = ProjectEditor.splitClip(project(clip("a", 10_000, 50_000), clip("b")), "a", 30_000, "a2")
        assertEquals(listOf("a", "a2", "b"), split.clips.map { it.id })
        assertEquals(10_000L to 30_000L, split.clips[0].startMs to split.clips[0].endMs)
        assertEquals(30_000L to 50_000L, split.clips[1].startMs to split.clips[1].endMs)
        assertEquals(split.clips[0].sourceUri, split.clips[1].sourceUri)
    }

    @Test fun splittingOutsideOrAtTheEdgeOfAClipChangesNothing() {
        val before = project(clip("a", 10_000, 50_000))
        assertSame(before, ProjectEditor.splitClip(before, "a", 5_000, "x"))
        assertSame(before, ProjectEditor.splitClip(before, "a", 10_000, "x"))
        assertSame(before, ProjectEditor.splitClip(before, "missing", 30_000, "x"))
    }

    @Test fun clipsCanBeAddedRemovedMovedAndDuplicated() {
        var p = project(clip("a"), clip("b"))
        p = ProjectEditor.addClip(p, clip("c"))
        assertEquals(listOf("a", "b", "c"), p.clips.map { it.id })
        p = ProjectEditor.addClip(p, clip("d"), index = 0)
        p = ProjectEditor.moveClip(p, "c", 1)
        assertEquals(listOf("d", "c", "a", "b"), p.clips.map { it.id })
        p = ProjectEditor.moveClip(p, "d", 99)
        assertEquals(listOf("c", "a", "b", "d"), p.clips.map { it.id })
        p = ProjectEditor.duplicateClip(p, "a", "a-copy")
        assertEquals(listOf("c", "a", "a-copy", "b", "d"), p.clips.map { it.id })
        p = ProjectEditor.removeClip(p, "c")
        assertEquals(listOf("a", "a-copy", "b", "d"), p.clips.map { it.id })
    }

    @Test fun durationIsTheSumOfTheTrimmedClips() {
        assertEquals(50_000, project(clip("a", 10_000, 30_000), clip("b", 0, 30_000)).durationMs)
    }

    @Test fun aTimelinePositionMapsToAClipAndAPlaceInItsSource() {
        val p = project(clip("a", 10_000, 30_000), clip("b", 5_000, 25_000))
        assertEquals(ClipPosition(0, 10_000), ProjectEditor.locate(p, 0))
        assertEquals(ClipPosition(0, 29_999), ProjectEditor.locate(p, 19_999))
        assertEquals(ClipPosition(1, 5_000), ProjectEditor.locate(p, 20_000))
        assertNull(ProjectEditor.locate(p, 40_000))
        assertNull(ProjectEditor.locate(p, -1))
    }

    @Test fun renamingTrimsAndRefusesBlankNames() {
        assertEquals("Trip", ProjectEditor.rename(project(), "  Trip  ").name)
        assertEquals("Holiday", ProjectEditor.rename(project(), "   ").name)
        assertEquals(80, ProjectEditor.rename(project(), "x".repeat(200)).name.length)
    }

    @Test fun onlyAProjectWithSomethingInItCanBeExported() {
        assertFalse(project().isExportable)
        assertTrue(project(clip("a")).isExportable)
    }
}

class EditHistoryTest {
    @Test fun undoAndRedoWalkThroughTheStates() {
        val history = EditHistory("one")
        history.push("two")
        history.push("three")
        assertEquals("three", history.current)
        assertEquals("two", history.undo())
        assertEquals("one", history.undo())
        assertNull(history.undo())
        assertEquals("two", history.redo())
        assertTrue(history.canUndo && history.canRedo)
    }

    @Test fun aNewEditAfterUndoDropsWhatCouldBeRedone() {
        val history = EditHistory(1)
        history.push(2)
        history.push(3)
        history.undo()
        history.push(9)
        assertNull(history.redo())
        assertEquals(9, history.current)
        assertEquals(2, history.undo())
    }

    @Test fun replacingTheCurrentStateAddsNoUndoStep() {
        val history = EditHistory("a")
        history.push("b")
        history.replaceCurrent("b2")
        assertEquals("b2", history.current)
        assertEquals("a", history.undo())
        assertEquals("b2", history.redo())
    }

    @Test fun pushingTheSameStateOrGoingOverTheLimitKeepsItBounded() {
        val history = EditHistory(0, limit = 3)
        history.push(0)
        assertFalse(history.canUndo)
        (1..10).forEach(history::push)
        var steps = 0
        while (history.undo() != null) steps++
        assertEquals(3, steps)
        assertEquals(7, history.current)
    }
}

class MiniJsonTest {
    @Test fun writesAndReadsBackNestedValues() {
        val value = mapOf(
            "name" to "Tab\there \"quoted\" \\ é \u0001 \uD83C\uDFB5",
            "count" to 42L,
            "ratio" to 1.5,
            "on" to true,
            "none" to null,
            "list" to listOf(1L, "two", listOf<Any?>(), mapOf<String, Any?>()),
        )
        assertEquals(value, MiniJson.parse(MiniJson.write(value)))
    }

    @Test fun readsOrdinaryJsonWithSpacingAndEscapes() {
        val parsed = MiniJson.parse(" { \"a\" : [ 1 , -2.5e1 , \"x\\u0041\\n\" ] ,\n \"b\":{} } ") as Map<*, *>
        assertEquals(listOf(1L, -25.0, "xA\n"), parsed["a"])
        assertEquals(emptyMap<String, Any?>(), parsed["b"])
    }

    @Test fun rejectsBrokenInput() {
        for (bad in listOf("", "{", "{\"a\":}", "[1,]", "{\"a\":1} x", "\"open", "tru", "{'a':1}")) {
            try {
                MiniJson.parse(bad)
                throw AssertionError("accepted: $bad")
            } catch (_: MiniJsonException) {
                // expected
            }
        }
    }
}

class ProjectCodecTest {
    private val full = Project(
        id = "p1", name = "Trip \"cut\"", kind = ProjectKind.VIDEO, createdAtMs = 10, updatedAtMs = 20,
        clips = listOf(clip("a", 1_000, 9_000).copy(muted = true), clip("b")),
        output = ExportOutput.AUDIO_ONLY,
        video = VideoExportSettings(shortSide = 720, codec = VideoCodec.H265, quality = ExportQuality.HIGH, includeAudio = false),
        audio = AudioExportSettings(bitrateKbps = 256),
    )

    @Test fun aProjectSurvivesBeingSavedAndLoaded() {
        assertEquals(ProjectDecodeResult.Ok(full), ProjectCodec.decode(ProjectCodec.encode(full)))
    }

    @Test fun unknownFieldsAndValuesFromALaterBuildAreTolerated() {
        val text = ProjectCodec.encode(full)
            .replaceFirst("{", "{\"futureField\":[1,2,3],")
            .replace("\"H265\"", "\"AV9\"")
        val decoded = (ProjectCodec.decode(text) as ProjectDecodeResult.Ok).project
        assertEquals(VideoCodec.H264, decoded.video.codec)
        assertEquals(full.clips, decoded.clips)
    }

    @Test fun aNewerFormatIsReportedNotGuessedAt() {
        val next = ProjectCodec.FORMAT + 1
        val newer = ProjectCodec.encode(full).replaceFirst("\"format\":${ProjectCodec.FORMAT}", "\"format\":$next")
        assertEquals(ProjectDecodeResult.NewerFormat(next), ProjectCodec.decode(newer))
    }

    @Test fun damagedFilesAreReportedAsDamaged() {
        assertTrue(ProjectCodec.decode("not json") is ProjectDecodeResult.Corrupt)
        assertTrue(ProjectCodec.decode("{\"format\":1,\"name\":\"x\"}") is ProjectDecodeResult.Corrupt)
        assertTrue(ProjectCodec.decode(ProjectCodec.encode(full).dropLast(40)) is ProjectDecodeResult.Corrupt)
    }

    @Test fun clipTimesThatMakeNoSenseAreRepairedOnLoad() {
        val text = ProjectCodec.encode(full).replace("\"start\":1000", "\"start\":-50").replace("\"end\":9000", "\"end\":999999")
        val decoded = (ProjectCodec.decode(text) as ProjectDecodeResult.Ok).project
        assertEquals(0, decoded.clips[0].startMs)
        assertEquals(60_000, decoded.clips[0].endMs)
    }
}

class ExportPlanTest {
    @Test fun offersOnlySizesSmallerThanTheSource() {
        assertEquals(listOf(0, 720, 480), ExportPlan.shortSides(1920, 1080))
        assertEquals(listOf(0, 1440, 1080, 720, 480), ExportPlan.shortSides(3840, 2160))
        assertEquals(listOf(0), ExportPlan.shortSides(640, 360))
        assertEquals(listOf(0), ExportPlan.shortSides(0, 0))
        // Portrait: the short side is the width.
        assertEquals(listOf(0, 720, 480), ExportPlan.shortSides(1080, 1920))
    }

    @Test fun outputSizeKeepsTheShapeAndUsesEvenNumbers() {
        assertEquals(1280 to 720, ExportPlan.outputSize(1920, 1080, 720))
        assertEquals(720 to 1280, ExportPlan.outputSize(1080, 1920, 720))
        assertEquals(1920 to 1080, ExportPlan.outputSize(1920, 1080, 0))
        assertEquals(1728 to 720, ExportPlan.outputSize(1920, 800, 720))
        // Never enlarges.
        assertEquals(640 to 360, ExportPlan.outputSize(640, 360, 720))
        assertEquals(854 to 480, ExportPlan.outputSize(1280, 720, 480))
    }

    @Test fun bitratesGrowWithSizeAndQualityAndShrinkWithH265() {
        val medium = ExportPlan.videoBitrate(1920, 1080, VideoCodec.H264, ExportQuality.MEDIUM)
        assertEquals(6_220_800, medium)
        assertTrue(ExportPlan.videoBitrate(1920, 1080, VideoCodec.H264, ExportQuality.HIGH) > medium)
        assertTrue(ExportPlan.videoBitrate(1920, 1080, VideoCodec.H264, ExportQuality.LOW) < medium)
        assertTrue(ExportPlan.videoBitrate(1920, 1080, VideoCodec.H265, ExportQuality.MEDIUM) < medium)
        assertTrue(ExportPlan.videoBitrate(1280, 720, VideoCodec.H264, ExportQuality.MEDIUM) < medium)
        assertEquals(ExportPlan.MIN_VIDEO_BITRATE, ExportPlan.videoBitrate(16, 16, VideoCodec.H264, ExportQuality.LOW))
    }

    @Test fun estimatedSizeFollowsBitrateAndLength() {
        // 60 s at 8 Mbit/s video + 192 kbit/s audio, plus 2 % for the container.
        assertEquals(62_668_800, ExportPlan.estimateBytes(60_000, 8_000_000, 192_000))
        assertEquals(0, ExportPlan.estimateBytes(0, 8_000_000, 192_000))
    }

    @Test fun aProjectsEstimateFollowsItsSettings() {
        val video = project(clip("a", 0, 60_000))
        // 1080p H.264 at balanced quality (6 220 800 bit/s) plus 192 kbit/s sound for 60 s.
        assertEquals(49_057_920, ExportPlan.estimateBytes(video))
        val silent = video.copy(video = video.video.copy(includeAudio = false))
        assertEquals(47_589_120, ExportPlan.estimateBytes(silent))
        val audioOnly = video.copy(output = ExportOutput.AUDIO_ONLY)
        assertEquals(1_468_800, ExportPlan.estimateBytes(audioOnly))
        // A source of unknown picture size is budgeted as 1080p, not as a postage stamp.
        val unknown = video.copy(clips = video.clips.map { it.copy(width = 0, height = 0) })
        assertEquals(6_220_800, ExportPlan.videoBitrate(unknown))
    }
}

class FileNamesTest {
    @Test fun unsafeCharactersAreRemovedAndAnEmptyNameGetsADefault() {
        assertEquals("My film cut", FileNames.sanitize("  My/film:cut?  "))
        assertEquals("Drifter export", FileNames.sanitize("///"))
        assertEquals("a.b", FileNames.sanitize("..a.b.."))
        assertEquals(100, FileNames.sanitize("x".repeat(300)).length)
    }

    @Test fun theSuggestedNameComesFromTheSource() {
        assertEquals("holiday (Drifter)", FileNames.suggest("holiday.mp4"))
        assertEquals("Drifter export", FileNames.suggest(""))
    }

    @Test fun aTakenNameGetsANumberInsteadOfReplacingAFile() {
        assertEquals("clip.mp4", FileNames.unique("clip", "mp4", emptySet()))
        assertEquals("clip (2).mp4", FileNames.unique("clip", "mp4", setOf("CLIP.MP4")))
        assertEquals("clip (3).mp4", FileNames.unique("clip", "mp4", setOf("clip.mp4", "clip (2).mp4")))
    }
}
