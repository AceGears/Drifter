package com.acegears.drifter.media.dsp

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualizerMotionTest {

    @Test
    fun theFourNewStylesAreKnownByTheirKeysAndHaveAPlace() {
        assertEquals(VisualizerStyle.CYBERNETIC, VisualizerStyle.fromKey("cybernetic"))
        assertEquals(VisualizerStyle.PARTICLES, VisualizerStyle.fromKey("particles"))
        assertEquals(VisualizerStyle.VINYL, VisualizerStyle.fromKey("vinyl"))
        assertEquals(VisualizerStyle.LIGHT_WAVES, VisualizerStyle.fromKey("light_waves"))
        assertEquals(VisualizerPlacement.STRIP, VisualizerStyle.CYBERNETIC.placement)
        assertEquals(VisualizerPlacement.BACKDROP, VisualizerStyle.PARTICLES.placement)
        assertEquals(VisualizerPlacement.BACKDROP, VisualizerStyle.VINYL.placement)
        assertEquals(VisualizerPlacement.STRIP, VisualizerStyle.LIGHT_WAVES.placement)
        // Twelve to choose from, and Off.
        assertEquals(13, VisualizerStyle.entries.size)
    }

    @Test
    fun movementGoesOnSlowlyInSilenceAndFasterWithLoudness() {
        val quiet = VisualizerMotion.travelStep(0f, 1f)
        val loud = VisualizerMotion.travelStep(1f, 1f)
        assertTrue("silence still drifts: $quiet", quiet > 0f)
        assertTrue("loud $loud, quiet $quiet", loud > quiet * 3)
        // Twice the time is twice the way; a level outside 0 to 1 is held to it; time never runs back.
        assertEquals(loud * 2, VisualizerMotion.travelStep(1f, 2f), 1e-6f)
        assertEquals(loud, VisualizerMotion.travelStep(5f, 1f), 1e-6f)
        assertEquals(quiet, VisualizerMotion.travelStep(-1f, 1f), 1e-6f)
        assertEquals(0f, VisualizerMotion.travelStep(1f, -1f), 0f)
    }

    @Test
    fun particlesAreSpreadRoundTheWholeCircleAndNoTwoShareADirection() {
        val count = 48
        val angles = (0 until count).map { VisualizerMotion.particleAngle(it) }
        assertTrue(angles.all { it >= 0f && it < 360f })
        // Every sixth of the circle has some.
        for (sector in 0 until 6) assertTrue("sector $sector", angles.any { it >= sector * 60f && it < (sector + 1) * 60f })
        val sorted = angles.sorted()
        for (i in 1 until count) assertTrue("two particles at ${sorted[i]}", sorted[i] - sorted[i - 1] > 0.5f)
    }

    @Test
    fun aParticleMovesOutwardsAndStartsAgainFromTheMiddle() {
        for (index in 0 until 20) {
            var before = VisualizerMotion.particleDistance(index, 0f)
            var wraps = 0
            var travel = 0f
            while (travel < 6f) {
                travel += 0.01f
                val now = VisualizerMotion.particleDistance(index, travel)
                assertTrue("particle $index at $now", now >= 0f && now < 1f)
                if (now < before) wraps++ else assertTrue("a jump from $before to $now", now - before < 0.05f)
                before = now
            }
            assertTrue("particle $index started again $wraps times", wraps in 1..12)
        }
        // They do not all start from the same place.
        val starts = (0 until 20).map { VisualizerMotion.particleDistance(it, 0f) }
        assertTrue(starts.maxOrNull()!! - starts.minOrNull()!! > 0.5f)
    }

    @Test
    fun aParticleIsFaintAtBothEndsOfItsWay() {
        assertEquals(0f, VisualizerMotion.particleFade(0f), 1e-6f)
        assertEquals(0f, VisualizerMotion.particleFade(1f), 1e-3f)
        assertTrue(VisualizerMotion.particleFade(0.3f) > 0.8f)
        for (step in 0..100) {
            val fade = VisualizerMotion.particleFade(step / 100f)
            assertTrue("fade $fade", fade in 0f..1f)
        }
    }

    @Test
    fun aRecordTurnsAtItsSpeedAndComesToRestWithoutSound() {
        // 33⅓ turns a minute are 200 degrees a second.
        assertEquals(200f, VisualizerMotion.vinylDegrees(1f), 1e-3f)
        assertEquals(40f, VisualizerMotion.vinylDegrees(2f), 1e-3f)
        assertEquals(0f, VisualizerMotion.vinylDegrees(0f), 0f)
        assertTrue(VisualizerMotion.vinylDegrees(1234.5f) in 0f..360f)

        // From rest it is up to speed within two seconds of sound, and never faster than its speed.
        var speed = 0f
        repeat(120) { speed = VisualizerMotion.spinSpeed(speed, heard = true, dtSeconds = 1f / 60f) }
        assertTrue("speed after two seconds $speed", speed > 0.95f && speed <= 1f)
        // Without sound it slows, more gently than it started, and stops.
        var slowing = speed
        repeat(60) { slowing = VisualizerMotion.spinSpeed(slowing, heard = false, dtSeconds = 1f / 60f) }
        assertTrue("speed a second after the sound stopped $slowing", slowing > 0.2f && slowing < 0.8f)
        repeat(600) { slowing = VisualizerMotion.spinSpeed(slowing, heard = false, dtSeconds = 1f / 60f) }
        assertEquals(0f, slowing, 0.01f)
    }

    @Test
    fun lightWavesStayInTheirRoomDifferFromEachOtherAndMove() {
        for (wave in 0 until VisualizerMotion.LIGHT_WAVES) {
            var crossings = 0
            var before = VisualizerMotion.waveHeight(0f, wave, 0f)
            for (step in 1..200) {
                val height = VisualizerMotion.waveHeight(step / 200f, wave, 0f)
                assertTrue("height $height", height >= -1f && height <= 1f)
                if ((height > 0f) != (before > 0f)) crossings++
                assertTrue("a step of ${abs(height - before)}", abs(height - before) < 0.2f)
                before = height
            }
            assertTrue("wave $wave crosses the middle $crossings times", crossings in 1..8)
            // It is somewhere else a moment later.
            assertTrue(abs(VisualizerMotion.waveHeight(0.3f, wave, 0.5f) - VisualizerMotion.waveHeight(0.3f, wave, 0f)) > 0.01f)
        }
        assertTrue(abs(VisualizerMotion.waveHeight(0.3f, 0, 0f) - VisualizerMotion.waveHeight(0.3f, 1, 0f)) > 0.01f)
    }
}
