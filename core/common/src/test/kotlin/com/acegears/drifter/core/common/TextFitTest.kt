package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class TextFitTest {
    @Test fun textThatFitsKeepsItsScale() {
        assertEquals(1.3f, TextFit.scale(scale = 1.3f, widthAtScale = 200f, available = 260f), 0.0001f)
        assertEquals(1.3f, TextFit.scale(scale = 1.3f, widthAtScale = 260f, available = 260f), 0.0001f)
    }

    @Test fun textThatIsTooWideIsScaledDownInProportion() {
        // 260 wide at 1.3 is 200 wide at 1.0; 220 is room for 1.1.
        assertEquals(1.1f, TextFit.scale(scale = 1.3f, widthAtScale = 260f, available = 220f), 0.0001f)
    }

    @Test fun itNeverGoesBelowTheFloorOrAboveWhatWasAsked() {
        assertEquals(0.7f, TextFit.scale(scale = 1.3f, widthAtScale = 1000f, available = 100f), 0.0001f)
        // Someone who chose a scale below the floor keeps it.
        assertEquals(0.5f, TextFit.scale(scale = 0.5f, widthAtScale = 1000f, available = 100f), 0.0001f)
    }

    @Test fun measurementsThatMeanNothingChangeNothing() {
        assertEquals(1.3f, TextFit.scale(scale = 1.3f, widthAtScale = 0f, available = 100f), 0.0001f)
        assertEquals(1.3f, TextFit.scale(scale = 1.3f, widthAtScale = 100f, available = 0f), 0.0001f)
    }
}
