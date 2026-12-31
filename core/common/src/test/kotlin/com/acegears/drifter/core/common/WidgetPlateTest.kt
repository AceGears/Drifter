package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPlateTest {
    @Test
    fun aPlateIsDrawnAtTheScreensOwnFinenessUpToTwoPointsADp() {
        assertEquals(WidgetPlate(110, 40, 16f), WidgetPlate.of(widthDp = 110f, heightDp = 40f, radiusDp = 16, density = 1f))
        assertEquals(WidgetPlate(165, 60, 24f), WidgetPlate.of(110f, 40f, 16, density = 1.5f))
        assertEquals(WidgetPlate(220, 80, 32f), WidgetPlate.of(110f, 40f, 16, density = 2f))
        // A finer screen than that gets the same picture, stretched: a plate has no detail to lose.
        assertEquals(WidgetPlate(220, 80, 32f), WidgetPlate.of(110f, 40f, 16, density = 3.5f))
    }

    @Test
    fun aLargePlateIsNoMoreThanFourHundredPointsOnItsLongerSide() {
        val large = WidgetPlate.of(widthDp = 250f, heightDp = 250f, radiusDp = 16, density = 3f)
        assertEquals(WidgetPlate(400, 400, 25.6f), large)
        val wide = WidgetPlate.of(widthDp = 500f, heightDp = 100f, radiusDp = 28, density = 2f)
        assertEquals(400, wide.width)
        assertEquals(80, wide.height)
        assertEquals(22.4f, wide.radius, 0.001f)
    }

    @Test
    fun theCornersNeverTakeMoreThanHalfTheShorterSide() {
        // A 2 × 1 widget with "extra round" corners is a pill, not a lens.
        assertEquals(WidgetPlate(220, 80, 40f), WidgetPlate.of(110f, 40f, radiusDp = 28, density = 2f))
        assertEquals(0f, WidgetPlate.of(110f, 40f, radiusDp = 0, density = 2f).radius, 0f)
        assertEquals(0f, WidgetPlate.of(110f, 40f, radiusDp = -4, density = 2f).radius, 0f)
    }

    @Test
    fun aPlateAlwaysHasASize() {
        for (plate in listOf(WidgetPlate.of(0f, 0f, 16, 2f), WidgetPlate.of(-3f, 40f, 16, 2f), WidgetPlate.of(110f, 40f, 16, 0f), WidgetPlate.of(Float.NaN, 40f, 16, 2f))) {
            assertTrue("$plate", plate.width >= 1 && plate.height >= 1 && plate.radius >= 0f)
        }
    }
}
