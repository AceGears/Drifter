package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun clip(id: String, start: Long = 0, end: Long = 10_000, source: Long = 60_000) =
    Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = source, startMs = start, endMs = end, width = 1920, height = 1080)

private fun project(vararg clips: Clip) =
    Project(id = "p1", name = "Holiday", kind = ProjectKind.VIDEO, createdAtMs = 1_000, updatedAtMs = 2_000, clips = clips.toList())

private fun Project.clip(id: String) = clips.first { it.id == id }

class ClipTextRulesTest {
    private val one = project(clip("a"), clip("b"))
    private val withText = ProjectEditor.addText(one, "a", "t1", "Day one")

    @Test fun aNewTextShowsForTheWholeClipLowInTheMiddle() {
        val text = withText.clip("a").texts.single()
        assertEquals("Day one", text.words)
        assertEquals(0L to 10_000L, text.fromMs to text.toMs)
        assertEquals(0.5f, text.x)
        assertTrue(text.y > 0.7f)
        assertEquals(ClipText.WHITE, text.colour)
        assertTrue(withText.clip("b").texts.isEmpty())
    }

    @Test fun wordsAreTrimmedAndCappedAndNeverEmpty() {
        assertSame(one, ProjectEditor.addText(one, "a", "t1", "   "))
        assertSame(one, ProjectEditor.addText(one, "missing", "t1", "Hello"))
        val long = ProjectEditor.addText(one, "a", "t1", "x".repeat(900)).clip("a").texts.single()
        assertEquals(ClipText.MAX_WORDS, long.words.length)
        val changed = ProjectEditor.changeText(withText, "a", "t1") { it.copy(words = "  Day two \n") }
        assertEquals("Day two", changed.clip("a").texts.single().words)
        // Emptying the words leaves the text as it was; removing is its own action.
        assertSame(withText, ProjectEditor.changeText(withText, "a", "t1") { it.copy(words = "") })
    }

    @Test fun aClipHoldsOnlySoManyTexts() {
        var full = one
        repeat(ClipText.MAX_PER_CLIP + 3) { full = ProjectEditor.addText(full, "a", "t$it", "Text $it") }
        assertEquals(ClipText.MAX_PER_CLIP, full.clip("a").texts.size)
    }

    @Test fun timePlaceAndSizeAreHeldInTheirRanges() {
        val odd = ProjectEditor.changeText(withText, "a", "t1") {
            it.copy(fromMs = -500, toMs = 99_000, x = 7f, y = -2f, size = 9f)
        }.clip("a").texts.single()
        assertEquals(0L to 10_000L, odd.fromMs to odd.toMs)
        assertEquals(1f, odd.x)
        assertEquals(0f, odd.y)
        assertEquals(ClipText.MAX_SIZE, odd.size)
        // The end never comes before the start: a text shows for a moment at least.
        val backwards = ProjectEditor.changeText(withText, "a", "t1") { it.copy(fromMs = 8_000, toMs = 2_000) }.clip("a").texts.single()
        assertEquals(8_000L, backwards.fromMs)
        assertEquals(8_000L + ClipText.MIN_MS, backwards.toMs)
        val nan = ProjectEditor.changeText(withText, "a", "t1") { it.copy(x = Float.NaN, size = Float.NaN) }.clip("a").texts.single()
        assertEquals(0.5f, nan.x)
        assertEquals(ClipText.DEFAULT_SIZE, nan.size)
    }

    @Test fun aTextIsRemovedByItsId() {
        val two = ProjectEditor.addText(withText, "a", "t2", "Second")
        assertEquals(listOf("t2"), ProjectEditor.removeText(two, "a", "t1").clip("a").texts.map { it.id })
        assertSame(two, ProjectEditor.removeText(two, "a", "missing"))
    }

    @Test fun whenIsItShown() {
        val text = ProjectEditor.changeText(withText, "a", "t1") { it.copy(fromMs = 2_000, toMs = 4_000) }.clip("a").texts.single()
        assertFalse(text.showsAtUs(1_999_000))
        assertTrue(text.showsAtUs(2_000_000))
        assertTrue(text.showsAtUs(3_999_000))
        assertFalse(text.showsAtUs(4_000_000))
    }
}

class ClipTextFollowsTheClipTest {
    private val base = ProjectEditor.changeText(
        ProjectEditor.addText(project(clip("a", 0, 10_000), clip("b")), "a", "t1", "Caption"),
        "a",
        "t1",
    ) { it.copy(fromMs = 4_000, toMs = 6_000) }

    @Test fun aTextMovesWithItsClip() {
        val moved = ProjectEditor.moveClip(base, "a", 1)
        assertEquals("Caption", moved.clips[1].texts.single().words)
        assertTrue(ProjectEditor.removeClip(base, "a").clips.single().texts.isEmpty())
    }

    @Test fun trimmingTheStartKeepsTheTextOverTheSamePicture() {
        // Two seconds come off the front: what was four seconds in is now two seconds in.
        val trimmed = ProjectEditor.trimClip(base, "a", 2_000, 10_000).clip("a").texts.single()
        assertEquals(2_000L to 4_000L, trimmed.fromMs to trimmed.toMs)
    }

    @Test fun trimmingAwayThePartATextWasOnMovesItInsideTheClip() {
        val trimmed = ProjectEditor.trimClip(base, "a", 0, 3_000).clip("a").texts.single()
        assertTrue(trimmed.fromMs >= 0 && trimmed.toMs <= 3_000 && trimmed.toMs > trimmed.fromMs)
    }

    @Test fun aFasterClipShowsItsTextOverTheSamePartOfIt() {
        val fast = ProjectEditor.setSpeed(base, "a", 2f).clip("a")
        assertEquals(5_000L, fast.durationMs)
        assertEquals(2_000L to 3_000L, fast.texts.single().fromMs to fast.texts.single().toMs)
    }

    @Test fun aSplitGivesATextToThePieceItStartsInAndEndsItAtTheCut() {
        // Cut at five seconds: the text ran from four to six.
        val cut = ProjectEditor.splitClip(base, "a", 5_000, "a2")
        assertEquals(4_000L to 5_000L, cut.clip("a").texts.single().let { it.fromMs to it.toMs })
        assertTrue(cut.clip("a2").texts.isEmpty())
        // Cut at three seconds: the text is wholly in the second piece, one second into it.
        val early = ProjectEditor.splitClip(base, "a", 3_000, "a2")
        assertTrue(early.clip("a").texts.isEmpty())
        assertEquals(1_000L to 3_000L, early.clip("a2").texts.single().let { it.fromMs to it.toMs })
    }

    @Test fun aDuplicatedClipHasItsOwnCopyOfTheText() {
        val twice = ProjectEditor.duplicateClip(base, "a", "a-copy")
        assertEquals("Caption", twice.clip("a-copy").texts.single().words)
    }
}

class ClipTextCodecTest {
    @Test fun textsSurviveBeingSavedAndLoaded() {
        var made = ProjectEditor.addText(project(clip("a")), "a", "t1", "Line one\nLine \"two\"")
        made = ProjectEditor.changeText(made, "a", "t1") { it.copy(fromMs = 1_000, toMs = 2_500, x = 0.25f, y = 0.125f, size = 0.125f, colour = ClipText.YELLOW) }
        val read = (ProjectCodec.decode(ProjectCodec.encode(made)) as ProjectDecodeResult.Ok).project
        assertEquals(made, read)
    }

    @Test fun aTextThatMakesNoSenseIsRepairedOrLeftOut() {
        val odd = """{"format":2,"id":"p1","name":"Odd","kind":"VIDEO","created":1,"updated":2,
            "clips":[{"id":"a","uri":"content://media/video/a","name":"a.mp4","duration":60000,"start":0,"end":10000,
            "texts":[{"id":"t1","words":"Kept","from":-5,"to":999999,"x":"left","y":3,"size":0,"colour":"red"},
                     {"id":"t2","words":"   "},
                     {"words":"No id"},
                     7]}]}"""
        val read = (ProjectCodec.decode(odd) as ProjectDecodeResult.Ok).project.clips.single().texts
        assertEquals(listOf("t1"), read.map { it.id })
        assertEquals(0L to 10_000L, read[0].fromMs to read[0].toMs)
        assertEquals(0.5f, read[0].x)
        assertEquals(1f, read[0].y)
        assertEquals(ClipText.MIN_SIZE, read[0].size)
        assertEquals(ClipText.WHITE, read[0].colour)
    }

    @Test fun theClipsLineSaysItCarriesText() {
        val made = ProjectEditor.addText(project(clip("a")), "a", "t1", "Hello")
        assertEquals("1 text", ClipLook.summary(made.clip("a")))
        assertEquals("2 texts", ClipLook.summary(ProjectEditor.addText(made, "a", "t2", "Again").clip("a")))
    }
}
