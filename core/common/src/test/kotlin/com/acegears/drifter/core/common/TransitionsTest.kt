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

class TransitionRulesTest {
    private val three = project(clip("a"), clip("b"), clip("c"))

    @Test fun aTransitionIsSetOnTheClipItFollows() {
        val faded = ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_BLACK, 1_000)
        assertEquals(Transition(TransitionKind.FADE_BLACK, 1_000), faded.clip("a").transitionAfter)
        assertEquals(Transition.CUT, faded.clip("b").transitionAfter)
        assertSame(three, ProjectEditor.setTransitionAfter(three, "missing", TransitionKind.FADE_BLACK, 1_000))
    }

    @Test fun aCutHasNoLengthAndALengthIsHeldInItsRange() {
        assertEquals(Transition.CUT, ProjectEditor.setTransitionAfter(three, "a", TransitionKind.CUT, 3_000).clip("a").transitionAfter)
        assertSame(three, ProjectEditor.setTransitionAfter(three, "a", TransitionKind.CUT, 3_000))
        assertEquals(Transition.MAX_MS, ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_WHITE, 99_000).clip("a").transitionAfter.durationMs)
        assertEquals(Transition.MIN_MS, ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_WHITE, 1).clip("a").transitionAfter.durationMs)
    }

    @Test fun atAJoinHalfIsOnEachSide() {
        val faded = ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_BLACK, 1_000)
        val fades = Transitions.pictureFades(faded)
        assertEquals(PictureFade(outMs = 500, outWhite = false), fades[0])
        assertEquals(PictureFade(inMs = 500, inWhite = false), fades[1])
        assertEquals(PictureFade.NONE, fades[2])
    }

    @Test fun aClipBetweenTwoTransitionsFadesInAndOut() {
        var faded = ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_BLACK, 1_000)
        faded = ProjectEditor.setTransitionAfter(faded, "b", TransitionKind.FADE_WHITE, 2_000)
        assertEquals(PictureFade(inMs = 500, inWhite = false, outMs = 1_000, outWhite = true), Transitions.pictureFades(faded)[1])
    }

    @Test fun atTheEndOfTheProjectTheWholeLengthIsTheFadeOut() {
        val faded = ProjectEditor.setTransitionAfter(three, "c", TransitionKind.FADE_BLACK, 2_000)
        assertEquals(PictureFade(outMs = 2_000, outWhite = false), Transitions.pictureFades(faded)[2])
    }

    @Test fun aFadeNeverTakesMoreThanHalfOfEitherClip() {
        // b is one second long: neither side of a join with it may fade for more than half a second.
        val short = project(clip("a"), clip("b", 0, 1_000), clip("c"))
        var faded = ProjectEditor.setTransitionAfter(short, "a", TransitionKind.FADE_BLACK, 4_000)
        faded = ProjectEditor.setTransitionAfter(faded, "b", TransitionKind.FADE_BLACK, 4_000)
        val fades = Transitions.pictureFades(faded)
        assertEquals(500L, fades[0].outMs)
        assertEquals(500L to 500L, fades[1].inMs to fades[1].outMs)
        assertEquals(500L, fades[2].inMs)
        // A fast clip is short on the timeline, and that is what counts.
        val fast = ProjectEditor.setSpeed(ProjectEditor.setTransitionAfter(project(clip("a", 0, 4_000)), "a", TransitionKind.FADE_BLACK, 4_000), "a", 4f)
        assertEquals(500L, Transitions.pictureFades(fast)[0].outMs)
    }

    @Test fun theTransitionStaysWithItsClipWhenClipsAreMoved() {
        val faded = ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_BLACK, 1_000)
        val moved = ProjectEditor.moveClip(faded, "a", 1)
        // Now b, a, c: the fade is between a and c.
        val fades = Transitions.pictureFades(moved)
        assertEquals(PictureFade.NONE, fades[0])
        assertEquals(500L, fades[1].outMs)
        assertEquals(500L, fades[2].inMs)
    }

    @Test fun aSplitMakesAStraightCutAndKeepsTheTransitionAtTheEnd() {
        val faded = ProjectEditor.setTransitionAfter(three, "a", TransitionKind.FADE_WHITE, 1_000)
        val cut = ProjectEditor.splitClip(faded, "a", 5_000, "a2")
        assertEquals(Transition.CUT, cut.clip("a").transitionAfter)
        assertEquals(Transition(TransitionKind.FADE_WHITE, 1_000), cut.clip("a2").transitionAfter)
    }
}

class PictureFadeTest {
    private val fade = PictureFade(inMs = 1_000, inWhite = true, outMs = 2_000, outWhite = false)
    private val length = 10_000_000L

    @Test fun thePictureComesOutOfTheColourAndGoesIntoIt() {
        // At the very start all colour; half way through the fade in, half.
        assertEquals(Shade(1f, white = true), fade.shadeAt(0, length))
        assertEquals(0.5f, fade.shadeAt(500_000, length).amount, 1e-6f)
        assertTrue(fade.shadeAt(500_000, length).white)
        // In the middle the picture is untouched.
        assertEquals(Shade.NONE, fade.shadeAt(1_000_000, length))
        assertEquals(Shade.NONE, fade.shadeAt(8_000_000, length))
        // Half way through the fade out, half black; at the end all black.
        assertEquals(0.5f, fade.shadeAt(9_000_000, length).amount, 1e-6f)
        assertFalse(fade.shadeAt(9_000_000, length).white)
        assertEquals(Shade(1f, white = false), fade.shadeAt(length, length))
    }

    @Test fun framesALittleOutsideTheClipTakeTheNearestEdge() {
        // An export's clock can run a frame past a clip's nominal end, or start a frame early.
        assertEquals(Shade(1f, white = false), fade.shadeAt(length + 40_000, length))
        assertEquals(Shade(1f, white = true), fade.shadeAt(-40_000, length))
    }

    @Test fun noFadeIsNoShade() {
        assertEquals(Shade.NONE, PictureFade.NONE.shadeAt(0, length))
        assertEquals(Shade.NONE, PictureFade.NONE.shadeAt(length, length))
        assertTrue(PictureFade.NONE.isNone)
        assertFalse(fade.isNone)
    }
}

class TransitionCodecTest {
    @Test fun aTransitionSurvivesBeingSavedAndLoaded() {
        val made = ProjectEditor.setTransitionAfter(project(clip("a"), clip("b")), "a", TransitionKind.FADE_WHITE, 1_500)
        val read = (ProjectCodec.decode(ProjectCodec.encode(made)) as ProjectDecodeResult.Ok).project
        assertEquals(made, read)
    }

    @Test fun anUnknownKindOrANonsenseLengthBecomesSomethingSafe() {
        val odd = """{"format":2,"id":"p1","name":"Odd","kind":"VIDEO","created":1,"updated":2,
            "clips":[{"id":"a","uri":"content://media/video/a","name":"a.mp4","duration":60000,"start":0,"end":10000,
            "transition":["SWIRL",900]},
            {"id":"b","uri":"content://media/video/b","name":"b.mp4","duration":60000,"start":0,"end":10000,
            "transition":["FADE_BLACK",-5]}]}"""
        val read = (ProjectCodec.decode(odd) as ProjectDecodeResult.Ok).project
        assertEquals(Transition.CUT, read.clips[0].transitionAfter)
        assertEquals(Transition(TransitionKind.FADE_BLACK, Transition.MIN_MS), read.clips[1].transitionAfter)
    }

    @Test fun theClipsLineNamesItsTransition() {
        val faded = ProjectEditor.setTransitionAfter(project(clip("a"), clip("b")), "a", TransitionKind.FADE_BLACK, 1_000)
        assertEquals("then fades through black", ClipLook.summary(faded.clip("a")))
        assertEquals("", ClipLook.summary(faded.clip("b")))
    }
}
