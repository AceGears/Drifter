package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportEtaTest {
    /** A pace fed one report a second: [percents] in order, the first at [fromMs]. */
    private fun fed(vararg percents: Int, fromMs: Long = 1_000_000, everyMs: Long = 1_000): ExportPace {
        var pace = ExportPace()
        percents.forEachIndexed { index, percent -> pace = ExportEta.note(pace, percent, fromMs + index * everyMs) }
        return pace
    }

    @Test fun nothingIsSaidBeforeThereIsEnoughToGoBy() {
        val t = 1_000_000L
        // Nothing reported, or only that progress is not known yet.
        assertNull(ExportEta.leftMs(ExportPace(), t))
        assertNull(ExportEta.leftMs(fed(-1, -1, -1), t + 3_000))
        // One figure is no pace.
        assertNull(ExportEta.leftMs(fed(7), t + 60_000))
        // Fast but only just begun: three seconds watched.
        assertNull(ExportEta.leftMs(fed(0, 5, 10, 15), t + 3_000))
        // Watched long enough but only one point gained.
        assertNull(ExportEta.leftMs(fed(0, 0, 0, 0, 0, 0, 0, 1), t + 7_000))
        // Five seconds and two points: now there is something to say.
        assertEquals(245_000L, ExportEta.leftMs(fed(0, 0, 0, 1, 1, 2), t + 5_000))
    }

    @Test fun atASteadyPaceWhatIsLeftIsTheRestAtThatPace() {
        // A point a second from nothing: at ten points, ninety seconds are left.
        val pace = fed(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        assertEquals(90_000L, ExportEta.leftMs(pace, 1_010_000))
        // Half a second on, with the same figure still showing, half a second less.
        assertEquals(89_500L, ExportEta.leftMs(pace, 1_010_500))
        // The same figure reported again changes nothing.
        assertEquals(89_500L, ExportEta.leftMs(ExportEta.note(pace, 10, 1_010_500), 1_010_500))
    }

    @Test fun thePaceIsCountedFromTheFirstFigureNotFromNothing() {
        // The first report is already 20: ten points in ten seconds since, seventy left.
        val pace = fed(20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30)
        assertEquals(70_000L, ExportEta.leftMs(pace, 1_010_000))
        // Reports that say nothing before the first figure do not count as time watched.
        var late = ExportPace()
        late = ExportEta.note(late, -1, 1_000_000)
        late = ExportEta.note(late, 0, 1_030_000)
        late = ExportEta.note(late, 10, 1_040_000)
        assertEquals(90_000L, ExportEta.leftMs(late, 1_040_000))
    }

    @Test fun anExportThatStandsStillIsNotSaidToBeNearlyDone() {
        val pace = fed(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        val moving = ExportEta.leftMs(pace, 1_010_000)!!
        // Twenty seconds without a new figure: the pace was slower than thought, and more is left, not less.
        val stalled = ExportEta.leftMs(pace, 1_030_000)!!
        assertTrue("stalled $stalled, moving $moving", stalled > moving)
        // Thirty seconds for what is taken as eleven points, eighty-nine still to come.
        assertEquals(89L * 30_000 / 11, stalled)
        // And it keeps growing while nothing moves.
        assertTrue(ExportEta.leftMs(pace, 1_090_000)!! > stalled)
        // At the moment the point is due the two ways of counting agree.
        assertEquals(89_000L, ExportEta.leftMs(pace, 1_011_000))
    }

    @Test fun nothingIsLeftToSayOnceItIsWritten() {
        assertNull(ExportEta.leftMs(fed(0, 20, 40, 60, 80, 100, 100, 100), 1_007_000))
        assertNull(ExportEta.leftMs(ExportEta.note(fed(0, 10, 20, 30, 40, 50, 60), 250, 1_007_000), 1_007_000))
    }

    @Test fun aFigureThatGoesBackStartsTheCountAgain() {
        // A second pass over the file: what was learnt of the first does not hold for it.
        var pace = fed(0, 10, 20, 30, 40, 50, 60)
        pace = ExportEta.note(pace, 5, 1_007_000)
        assertNull(ExportEta.leftMs(pace, 1_007_000))
        pace = ExportEta.note(pace, 10, 1_012_000)
        assertEquals(90_000L, ExportEta.leftMs(pace, 1_012_000))
    }

    @Test fun whatIsLeftNeverGoesBelowNothingAndComesDownAsTheExportGoesOn() {
        var pace = ExportPace()
        var last = Long.MAX_VALUE
        for (second in 0..100) {
            val now = 5_000L + second * 1_000
            pace = ExportEta.note(pace, second, now)
            val left = ExportEta.leftMs(pace, now) ?: continue
            assertTrue("at $second: $left", left in 0..last)
            last = left
        }
        assertEquals(1_000L, last)
    }

    @Test fun itIsSaidInMinutesNeverInSecondsAndRoundedSoThatItDoesNotFlicker() {
        assertNull(ExportEta.inWords(null))
        assertEquals("less than a minute left", ExportEta.inWords(0))
        assertEquals("less than a minute left", ExportEta.inWords(59_999))
        assertEquals("about 1 minute left", ExportEta.inWords(60_000))
        assertEquals("about 1 minute left", ExportEta.inWords(89_999))
        assertEquals("about 2 minutes left", ExportEta.inWords(90_000))
        assertEquals("about 12 minutes left", ExportEta.inWords(12 * 60_000L + 20_000))
        assertEquals("about 59 minutes left", ExportEta.inWords(59 * 60_000L))
        // From an hour on, to the nearest five minutes.
        assertEquals("about 1 hour left", ExportEta.inWords(60 * 60_000L))
        assertEquals("about 1 hour left", ExportEta.inWords(62 * 60_000L))
        assertEquals("about 1 hour 5 minutes left", ExportEta.inWords(63 * 60_000L))
        assertEquals("about 1 hour 55 minutes left", ExportEta.inWords(116 * 60_000L))
        assertEquals("about 2 hours left", ExportEta.inWords(118 * 60_000L))
        assertEquals("about 3 hours 30 minutes left", ExportEta.inWords(211 * 60_000L))
        // Between 59 and a half minutes and the hour it is the hour, not "60 minutes".
        assertEquals("about 1 hour left", ExportEta.inWords(59 * 60_000L + 40_000))
    }

    @Test fun aRunningExportsLineSaysWhatIsKnownAndNoMore() {
        assertEquals("Starting", ExportEta.line(percent = -1, saving = false, leftMs = null))
        assertEquals("Exporting, 0%", ExportEta.line(percent = 0, saving = false, leftMs = null))
        assertEquals("Exporting, 42%, about 3 minutes left", ExportEta.line(percent = 42, saving = false, leftMs = 170_000))
        assertEquals("Exporting, 97%, less than a minute left", ExportEta.line(percent = 97, saving = false, leftMs = 4_000))
        // While the finished file is being copied to where it is kept there is no figure to give.
        assertEquals("Saving the file", ExportEta.line(percent = 100, saving = true, leftMs = 4_000))
        // The figures have reached the end and the file is still being closed: that is said, not "100%".
        assertEquals("Finishing the file", ExportEta.line(percent = 100, saving = false, leftMs = null))
        assertEquals("Finishing", ExportEta.brief(percent = 100, leftMs = null))
        assertEquals("Exporting, 99%", ExportEta.line(percent = 99, saving = false, leftMs = null))
        // The notification's short form: the figure, and what is left when that is known.
        assertEquals("42% · about 3 minutes left", ExportEta.brief(percent = 42, leftMs = 170_000))
        assertEquals("42%", ExportEta.brief(percent = 42, leftMs = null))
        assertNull(ExportEta.brief(percent = -1, leftMs = null))
    }
}
