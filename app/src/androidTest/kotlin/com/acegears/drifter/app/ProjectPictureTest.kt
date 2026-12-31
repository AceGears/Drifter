package com.acegears.drifter.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.ProjectPicture
import com.acegears.drifter.core.common.ProjectPictures
import com.acegears.drifter.core.designsystem.projectStill
import com.acegears.drifter.core.testing.TestMedia
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The small picture beside a saved video project is a still of its first clip, read from
 * the clip's own file: the right file, the right way up, small, and nothing when the file
 * has gone.
 */
@RunWith(AndroidJUnit4::class)
class ProjectPictureTest {
    private fun brightness(picture: Bitmap, quarter: Int): Int {
        val pixel = picture.getPixel(picture.width * (if (quarter % 2 == 0) 1 else 3) / 4, picture.height * (if (quarter < 2) 1 else 3) / 4)
        return (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
    }

    @Test
    fun aVideoProjectsPictureIsASmallStillOfItsFirstClipAndNothingWhenTheFileHasGone() = runBlocking {
        // A second of video whose four quarters have four brightnesses, wider than high.
        val file = TestMedia.scratch(appContext, "project-picture.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(file, 320, 240, frames = 30, quadrants = true))
        assumeTrue("this device gives no frame to look at", TestMedia.quarterBrightness(file) != null)
        val uri = Uri.fromFile(file).toString()
        val project = Project(
            id = "picture", name = "Drifter test picture", kind = ProjectKind.VIDEO, createdAtMs = 1, updatedAtMs = 2,
            clips = listOf(Clip(id = "one", sourceUri = uri, sourceName = "project-picture.mp4", sourceDurationMs = 1_000, startMs = 0, endMs = 1_000)),
        )

        // The rule names the file and a moment in it; the reader gives that picture.
        assertEquals(ProjectPicture.Still(uri, 500), ProjectPictures.of(project))
        val picture = ProjectPictures.of(project) as ProjectPicture.Still
        val still = checkNotNull(projectStill(appContext, picture.uri, picture.atMs, sidePx = 96)) { "no picture was read from the clip's file" }

        // Small, and in the video's own shape (four to three), not squeezed into a square.
        assertTrue("the still is ${still.width} × ${still.height}", still.width <= 96 && still.height <= 96)
        assertTrue("the still is ${still.width} × ${still.height}, not four to three", still.width * 3 in (still.height * 4 - 12)..(still.height * 4 + 12))

        // The right way up and the right way round: darkest top left, then top right, bottom left, bottom right.
        val found = (0 until 4).map { brightness(still, it) }
        assertTrue("the quarters are $found", found[0] < found[1] && found[1] < found[2] && found[2] < found[3])
        for (quarter in 0 until 4) {
            assertTrue("quarter $quarter is ${found[quarter]}, made as ${TestMedia.QUADRANTS[quarter]}", found[quarter] in (TestMedia.QUADRANTS[quarter] - 30)..(TestMedia.QUADRANTS[quarter] + 30))
        }

        // The clip's file has gone: no picture, and nothing thrown (the row shows its sign).
        val gone = Uri.fromFile(TestMedia.scratch(appContext, "project-picture-gone.mp4")).toString()
        assertNull(projectStill(appContext, gone, 500, sidePx = 96))
    }
}
