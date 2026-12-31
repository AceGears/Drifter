package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun piece(id: String, start: Long = 0, end: Long = 1_000, speed: Float = 1f) =
    Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = 60_000, startMs = start, endMs = end, speed = speed)

private fun film(vararg clips: Clip) =
    Project(id = "p1", name = "Steps", kind = ProjectKind.VIDEO, createdAtMs = 1_000, updatedAtMs = 2_000, clips = clips.toList())

class TimelineFramesTest {
    private val thirty: (Clip) -> Float = { 30f }

    @Test fun inOnePlainClipAStepIsTheFilesOwnFrame() {
        val one = film(piece("a"))
        // Thirty a second: frames begin at 0, 33.3, 66.7, 100 …; a place is just inside its frame.
        assertEquals(34L, TimelineFrames.forward(one, 0, thirty))
        assertEquals(67L, TimelineFrames.forward(one, 34, thirty))
        assertEquals(100L, TimelineFrames.forward(one, 67, thirty))
        assertEquals(67L, TimelineFrames.back(one, 100, thirty))
        // From anywhere inside a frame the step is to the neighbouring frame's beginning.
        assertEquals(67L, TimelineFrames.forward(one, 50, thirty))
        assertEquals(0L, TimelineFrames.back(one, 50, thirty))
        // It is the video player's rule, place for place.
        for (at in 0L..900L step 7) {
            assertEquals("forward from $at", FrameStep.forward(at, 1_000, 30f), TimelineFrames.forward(one, at, thirty))
            assertEquals("back from $at", FrameStep.back(at, 30f), TimelineFrames.back(one, at, thirty))
        }
    }

    @Test fun aFileThatDoesNotSayItsRateIsCountedAtThirty() {
        val one = film(piece("a"))
        assertEquals(34L, TimelineFrames.forward(one, 0) { 0f })
        assertEquals(34L, TimelineFrames.forward(one, 0) { Float.NaN })
        assertEquals(17L, TimelineFrames.forward(one, 0) { 60f })
        assertEquals(40L, TimelineFrames.forward(one, 0) { 25f })
    }

    @Test fun aClipThatBeginsInsideAFrameCountsTheFilesFramesNotItsOwnStart() {
        // The clip uses its file from 50 ms, which is inside the file's second frame (33.3 to 66.7).
        val trimmed = film(piece("a", start = 50, end = 1_050))
        // The next picture is the file's third frame, at 66.7 ms of the file: 16.7 ms into the clip.
        assertEquals(17L, TimelineFrames.forward(trimmed, 0, thirty))
        assertEquals(50L, TimelineFrames.forward(trimmed, 17, thirty))
        // Back from there is the clip's first picture, which is its start.
        assertEquals(0L, TimelineFrames.back(trimmed, 17, thirty))
        assertEquals(0L, TimelineFrames.back(trimmed, 10, thirty))
    }

    @Test fun atAnotherSpeedAFrameIsShorterOrLongerOnTheTimeline() {
        val fast = film(piece("a", end = 2_000, speed = 2f))
        assertEquals(17L, TimelineFrames.forward(fast, 0, thirty))
        assertEquals(34L, TimelineFrames.forward(fast, 17, thirty))
        assertEquals(50L, TimelineFrames.forward(fast, 34, thirty))
        assertEquals(34L, TimelineFrames.back(fast, 50, thirty))
        val slow = film(piece("a", speed = 0.5f))
        assertEquals(67L, TimelineFrames.forward(slow, 0, thirty))
        assertEquals(134L, TimelineFrames.forward(slow, 67, thirty))
        assertEquals(67L, TimelineFrames.back(slow, 134, thirty))
    }

    @Test fun aStepCrossesAJoinToTheNextClipsFirstPictureAndBackToTheLastOfTheOneBefore() {
        // Two clips of a second each; the second uses its file from two seconds in.
        val two = film(piece("a"), piece("b", start = 2_000, end = 3_000))
        // The first clip's last frame begins at 966.7 ms.
        assertEquals(967L, TimelineFrames.forward(two, 934, thirty))
        assertEquals(1_000L, TimelineFrames.forward(two, 967, thirty))
        assertEquals(1_034L, TimelineFrames.forward(two, 1_000, thirty))
        assertEquals(967L, TimelineFrames.back(two, 1_000, thirty))
        // From inside the second clip's first picture, back is still the picture before the join.
        assertEquals(967L, TimelineFrames.back(two, 1_020, thirty))
        assertEquals(1_000L, TimelineFrames.back(two, 1_034, thirty))
    }

    @Test fun eachClipIsCountedAtItsOwnFilesRate() {
        val two = film(piece("a"), piece("b"))
        val rates: (Clip) -> Float = { if (it.id == "a") 25f else 50f }
        assertEquals(40L, TimelineFrames.forward(two, 0, rates))
        assertEquals(1_020L, TimelineFrames.forward(two, 1_000, rates))
        // The first clip's last frame at twenty-five a second begins at 960 ms.
        assertEquals(960L, TimelineFrames.back(two, 1_000, rates))
    }

    @Test fun theStepsStopAtTheFirstAndTheLastPicture() {
        val one = film(piece("a"))
        assertEquals(0L, TimelineFrames.back(one, 0, thirty))
        assertEquals(0L, TimelineFrames.back(one, -40, thirty))
        // In the last frame, and at the very end, forward is the last frame's beginning.
        assertEquals(967L, TimelineFrames.forward(one, 967, thirty))
        assertEquals(967L, TimelineFrames.forward(one, 990, thirty))
        assertEquals(967L, TimelineFrames.forward(one, 1_000, thirty))
        assertEquals(967L, TimelineFrames.forward(one, 5_000, thirty))
        // From the very end, where the last picture is shown, back is the picture before it.
        assertEquals(934L, TimelineFrames.back(one, 1_000, thirty))
        // A project without clips has nowhere to go.
        assertEquals(0L, TimelineFrames.forward(film(), 500, thirty))
        assertEquals(0L, TimelineFrames.back(film(), 500, thirty))
    }

    @Test fun steppingThroughAProjectVisitsEveryPictureOnceAndAlwaysMoves() {
        for (rate in listOf(24f, 25f, 29.97f, 30f, 60f, 120f)) {
            for (speed in listOf(0.25f, 0.5f, 1f, 1.5f, 4f)) {
                val two = film(piece("a", start = 40, end = 1_240, speed = speed), piece("b", start = 500, end = 1_000))
                val total = two.durationMs
                var at = 0L
                var steps = 0
                val visited = mutableListOf(0L)
                while (true) {
                    val next = TimelineFrames.forward(two, at) { rate }
                    if (next <= at) break
                    assertTrue("inside the project at $rate fps, speed $speed: $next", next < total)
                    at = next
                    visited += at
                    steps++
                    assertTrue("no end at $rate fps, speed $speed", steps < 10_000)
                }
                // The pictures in the parts used: from the frame the part begins in to the one its last instant is in.
                fun frames(from: Long, to: Long): Int {
                    val first = Math.floor(from * rate.toDouble() / 1000.0 + 1e-6).toInt()
                    val last = Math.ceil(to * rate.toDouble() / 1000.0 - 1e-6).toInt() - 1
                    return last - first + 1
                }
                // Frames shorter than a millisecond on the timeline cannot each have a place of their own.
                val expected = frames(40, 1_240) + frames(500, 1_000)
                val finest = 1000.0 / rate / speed
                if (finest >= 2.0) assertEquals("pictures at $rate fps, speed $speed", expected, visited.size)
                // And the same places are met on the way back.
                val back = mutableListOf(at)
                while (at > 0) {
                    val before = TimelineFrames.back(two, at) { rate }
                    assertTrue("back moves at $rate fps, speed $speed from $at", before < at)
                    at = before
                    back += at
                }
                if (finest >= 2.0) assertEquals("the way back at $rate fps, speed $speed", visited, back.reversed())
            }
        }
    }
}
