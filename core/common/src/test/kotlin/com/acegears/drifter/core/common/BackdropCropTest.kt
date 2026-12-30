package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropCropTest {
    @Test
    fun aPictureOfTheAreasShapeIsUsedWhole() {
        assertEquals(PicturePart(0, 0, 1080, 1920), BackdropCrop.toFill(1080, 1920, 1080, 1920))
        assertEquals(PicturePart(0, 0, 540, 960), BackdropCrop.toFill(540, 960, 1080, 1920))
    }

    @Test
    fun aWiderPictureLosesTheSameFromBothSides() {
        // 3000 high fills the height; 3000 * 1080 / 1920 = 1687.5 of its width is seen.
        assertEquals(PicturePart(1156, 0, 1688, 3000), BackdropCrop.toFill(4000, 3000, 1080, 1920))
    }

    @Test
    fun aTallerPictureLosesTheSameFromTopAndBottom() {
        assertEquals(PicturePart(0, 1500, 1000, 1000), BackdropCrop.toFill(1000, 4000, 500, 500))
    }

    @Test
    fun thePartIsAlwaysInsideThePictureAndNeverEmpty() {
        val sizes = listOf(1, 2, 3, 7, 100, 1081, 4000)
        for (pw in sizes) for (ph in sizes) for (aw in sizes) for (ah in sizes) {
            val part = BackdropCrop.toFill(pw, ph, aw, ah)
            assertTrue("$pw x $ph into $aw x $ah gave $part", part.width >= 1 && part.height >= 1 && part.left >= 0 && part.top >= 0)
            assertTrue("$pw x $ph into $aw x $ah gave $part", part.left + part.width <= pw && part.top + part.height <= ph)
            // One side of the picture is used whole.
            assertTrue("$pw x $ph into $aw x $ah gave $part", part.width == pw || part.height == ph)
        }
        // Nothing to fill, or nothing to fill it with: the whole picture, such as it is.
        assertEquals(PicturePart(0, 0, 300, 200), BackdropCrop.toFill(300, 200, 0, 0))
        assertEquals(PicturePart(0, 0, 1, 1), BackdropCrop.toFill(0, 0, 100, 100))
    }
}
