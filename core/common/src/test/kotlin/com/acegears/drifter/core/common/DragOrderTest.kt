package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DragOrderTest {
    // Rows 3 to 6 of a longer list are on screen, each 60 high, the first starting 20 above the view.
    private val rows = listOf(RowSpan(3, -20, 60), RowSpan(4, 40, 60), RowSpan(5, 100, 60), RowSpan(6, 160, 60))

    @Test
    fun aLiftedRowLandsInThePlaceOfTheRowItsMiddleIsOver() {
        assertEquals(4, DragOrder.landing(from = 4, middle = 70f, rows = rows))
        assertEquals(5, DragOrder.landing(from = 4, middle = 100f, rows = rows))
        assertEquals(5, DragOrder.landing(from = 4, middle = 159.9f, rows = rows))
        assertEquals(6, DragOrder.landing(from = 4, middle = 160f, rows = rows))
        assertEquals(3, DragOrder.landing(from = 4, middle = 39.9f, rows = rows))
    }

    @Test
    fun pastTheRowsOnScreenItLandsOnTheFirstOrTheLastOfThem() {
        assertEquals(3, DragOrder.landing(from = 5, middle = -500f, rows = rows))
        assertEquals(6, DragOrder.landing(from = 4, middle = 9_000f, rows = rows))
    }

    @Test
    fun rowsOfDifferentHeightsAreTakenAsTheyLie() {
        val uneven = listOf(RowSpan(0, 0, 40), RowSpan(1, 40, 120), RowSpan(2, 160, 40))
        assertEquals(0, DragOrder.landing(from = 2, middle = 39f, rows = uneven))
        assertEquals(1, DragOrder.landing(from = 2, middle = 41f, rows = uneven))
        assertEquals(1, DragOrder.landing(from = 0, middle = 159f, rows = uneven))
        assertEquals(2, DragOrder.landing(from = 0, middle = 161f, rows = uneven))
    }

    @Test
    fun withNoRowsToGoByItStaysWhereItWas() {
        assertEquals(7, DragOrder.landing(from = 7, middle = 100f, rows = emptyList()))
    }

    @Test
    fun theLineThatShowsTheLandingPlaceIsBelowTheRowWhenMovingDownAndAboveItWhenMovingUp() {
        assertEquals(160, DragOrder.marker(from = 3, to = 5, rows = rows))
        assertEquals(40, DragOrder.marker(from = 6, to = 4, rows = rows))
        assertNull(DragOrder.marker(from = 4, to = 4, rows = rows))
        // The row it would land by is no longer on screen: no line.
        assertNull(DragOrder.marker(from = 4, to = 9, rows = rows))
    }

    @Test
    fun theListScrollsWhileTheLiftedRowIsNearAnEdgeFasterTheNearerItIs() {
        // A view from 0 to 400, an edge of 50, at most 20 a frame.
        fun step(top: Float, bottom: Float) = DragOrder.scrollStep(top, bottom, viewTop = 0, viewBottom = 400, edge = 50f, most = 20f)
        assertEquals(0f, step(100f, 160f), 0f)
        assertEquals(0f, step(50f, 110f), 0f)
        assertEquals(0f, step(290f, 350f), 0f)
        assertEquals(-10f, step(25f, 85f), 0.001f)
        assertEquals(-20f, step(0f, 60f), 0.001f)
        assertEquals(-20f, step(-300f, -240f), 0.001f)
        assertEquals(10f, step(315f, 375f), 0.001f)
        assertEquals(20f, step(340f, 400f), 0.001f)
        assertEquals(20f, step(900f, 960f), 0.001f)
        assertTrue(step(10f, 70f) < step(40f, 100f))
    }

    @Test
    fun aViewTooShortForTwoEdgesDoesNotScroll() {
        assertEquals(0f, DragOrder.scrollStep(0f, 60f, viewTop = 0, viewBottom = 80, edge = 50f, most = 20f), 0f)
    }
}
