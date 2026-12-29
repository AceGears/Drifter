package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceTest {
    private val calm = DeviceLoad()
    private val full = PerformancePlan(visualizerEvery = 1, reduceMotion = false)
    private val half = PerformancePlan(visualizerEvery = 2, reduceMotion = false)
    private val paused = PerformancePlan(visualizerEvery = 0, reduceMotion = false)
    private val minimal = PerformancePlan(visualizerEvery = 0, reduceMotion = true)

    @Test
    fun `an unknown saved mode is automatic`() {
        assertEquals(PerformanceMode.AUTOMATIC, PerformanceMode.fromKey("turbo"))
        assertEquals(PerformanceMode.AUTOMATIC, PerformanceMode.fromKey(""))
        for (mode in PerformanceMode.entries) assertEquals(mode, PerformanceMode.fromKey(mode.key))
    }

    @Test
    fun `a calm phone gets every frame, except in balanced and battery saver`() {
        assertEquals(full, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, calm))
        assertEquals(full, PerformancePolicy.plan(PerformanceMode.HIGH_PERFORMANCE, calm))
        assertEquals(half, PerformancePolicy.plan(PerformanceMode.BALANCED, calm))
        assertEquals(minimal, PerformancePolicy.plan(PerformanceMode.BATTERY_SAVER, calm))
    }

    @Test
    fun `the phone's own battery saver wins over every mode`() {
        val saving = DeviceLoad(batterySaver = true)
        for (mode in PerformanceMode.entries) assertEquals(mode.name, minimal, PerformancePolicy.plan(mode, saving))
    }

    @Test
    fun `a hot phone gets no decoration whatever the mode`() {
        for (thermal in PerformancePolicy.THERMAL_SEVERE..6) {
            for (mode in PerformanceMode.entries) {
                assertEquals("$mode at $thermal", minimal, PerformancePolicy.plan(mode, DeviceLoad(thermal = thermal)))
            }
        }
    }

    @Test
    fun `a warm phone halves the visualizer`() {
        val warm = DeviceLoad(thermal = PerformancePolicy.THERMAL_MODERATE)
        assertEquals(half, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, warm))
        assertEquals(half, PerformancePolicy.plan(PerformanceMode.HIGH_PERFORMANCE, warm))
        assertEquals(half, PerformancePolicy.plan(PerformanceMode.BALANCED, warm))
        // Below that nothing changes.
        assertEquals(full, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, DeviceLoad(thermal = 1)))
    }

    @Test
    fun `exporting or recording pauses the visualizer, except in high performance`() {
        val busy = DeviceLoad(heavyWork = true)
        assertEquals(paused, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, busy))
        assertEquals(paused, PerformancePolicy.plan(PerformanceMode.BALANCED, busy))
        assertEquals(full, PerformancePolicy.plan(PerformanceMode.HIGH_PERFORMANCE, busy))
        // Heavy work alone never slows the rest of the interface.
        assertFalse(PerformancePolicy.plan(PerformanceMode.AUTOMATIC, busy).reduceMotion)
    }

    @Test
    fun `high performance still gives way to heat while working`() {
        val busyAndWarm = DeviceLoad(thermal = PerformancePolicy.THERMAL_MODERATE, heavyWork = true)
        assertEquals(half, PerformancePolicy.plan(PerformanceMode.HIGH_PERFORMANCE, busyAndWarm))
        assertTrue(PerformancePolicy.plan(PerformanceMode.HIGH_PERFORMANCE, DeviceLoad(thermal = 4, heavyWork = true)).reduceMotion)
    }

    @Test
    fun `a negative or absurd temperature reading is treated as its nearest end`() {
        assertEquals(full, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, DeviceLoad(thermal = -1)))
        assertEquals(minimal, PerformancePolicy.plan(PerformanceMode.AUTOMATIC, DeviceLoad(thermal = 99)))
    }

    @Test
    fun `frames are drawn on the plan's beat`() {
        assertFalse(PerformancePlan(visualizerEvery = 0).drawsOn(0))
        assertTrue((0L..5L).all { PerformancePlan(visualizerEvery = 1).drawsOn(it) })
        assertEquals(listOf(true, false, true, false), (0L..3L).map { PerformancePlan(visualizerEvery = 2).drawsOn(it) })
    }
}
