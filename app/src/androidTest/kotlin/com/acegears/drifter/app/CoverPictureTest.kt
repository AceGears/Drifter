package com.acegears.drifter.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.core.common.SoundCovers
import com.acegears.drifter.core.designsystem.makeCoverJpeg
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A chosen picture made into the JPEG that is kept as a sound project's cover, from a file
 * the test makes: its size, that it is still the picture, and what becomes of what was
 * see-through. The chooser cannot be pressed by a test, so the export dialog's own row is
 * not reached; what a chosen picture is turned into is.
 */
@RunWith(AndroidJUnit4::class)
class CoverPictureTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val made = ArrayList<File>()

    @After
    fun removeThePictures() {
        made.forEach { it.delete() }
    }

    /** A PNG file of [width] by [height] whose colour at each point, see-through or not, is [colour]'s; its address. */
    private fun pictureFile(name: String, width: Int, height: Int, colour: (x: Int, y: Int) -> Int): String {
        val pixels = IntArray(width * height) { colour(it % width, it / width) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        val file = File(context.cacheDir, "Drifter test cover $name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        made += file
        return Uri.fromFile(file).toString()
    }

    @Test
    fun aLargePictureBecomesAJpegOfACoversSizeAndIsStillThePicture() = runBlocking {
        // Red on the left, blue on the right.
        val uri = pictureFile("large", 1_500, 900) { x, _ -> if (x < 750) 0xFFC03020.toInt() else 0xFF2040C0.toInt() }
        val jpeg = makeCoverJpeg(context, uri)
        assertNotNull("the picture was not read", jpeg)
        val cover = SoundCovers.of(jpeg!!)
        assertNotNull("what was made is no JPEG that says its size", cover)
        assertEquals(1_000 to 600, cover!!.width to cover.height)
        assertEquals(24, cover.depth)
        val seen = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(1_000 to 600, seen.width to seen.height)
        val left = seen.getPixel(250, 300)
        val right = seen.getPixel(750, 300)
        assertTrue("the left is not red: ${Integer.toHexString(left)}", Color.red(left) > Color.blue(left) + 80)
        assertTrue("the right is not blue: ${Integer.toHexString(right)}", Color.blue(right) > Color.red(right) + 80)
    }

    @Test
    fun aSmallPictureKeepsItsSizeAndWhatWasSeeThroughIsWhite() = runBlocking {
        // Nothing at all on the left, green on the right.
        val uri = pictureFile("small", 200, 100) { x, _ -> if (x < 100) 0x00000000 else 0xFF20A040.toInt() }
        val jpeg = makeCoverJpeg(context, uri)
        assertNotNull("the picture was not read", jpeg)
        val cover = SoundCovers.of(jpeg!!)!!
        assertEquals(200 to 100, cover.width to cover.height)
        val seen = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        val left = seen.getPixel(40, 50)
        val right = seen.getPixel(160, 50)
        assertTrue("what was see-through is not white: ${Integer.toHexString(left)}", Color.red(left) > 235 && Color.green(left) > 235 && Color.blue(left) > 235)
        assertTrue("the right is not green: ${Integer.toHexString(right)}", Color.green(right) > Color.red(right) + 60)
    }

    @Test
    fun whatIsNoPictureIsNoCover() = runBlocking {
        val words = File(context.cacheDir, "Drifter test cover words.png").also { it.writeText("not a picture") }
        made += words
        assertNull(makeCoverJpeg(context, Uri.fromFile(words).toString()))
        assertNull(makeCoverJpeg(context, Uri.fromFile(File(context.cacheDir, "Drifter test cover gone.png")).toString()))
    }
}
