package com.acegears.drifter.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.TrackArtwork
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.TrackEntity
import com.acegears.drifter.core.database.toModel
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.artworkAccent
import com.acegears.drifter.core.testing.TestMedia
import com.acegears.drifter.media.library.LibrarySyncer
import com.acegears.drifter.media.library.MediaStoreAudioSource
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Each track shows the cover that is in its own file. Found on a phone: a folder of songs
 * without an album tag is one album to Android, and every song in it was shown with the
 * one picture Android keeps for that album.
 */
@RunWith(AndroidJUnit4::class)
class TrackArtworkTest {
    private val prefix = "Drifter test cover"
    private val folder = "Music/DrifterTestCovers"
    private val mime = "audio/mpeg"

    @Before
    fun putThreeSongsInOneFolder() {
        assumeTrue("these tests add files to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
        // About ten seconds each; no album and no artist in any of them.
        song("red", picture(0xFFE01010.toInt()))
        song("blue", picture(0xFF1010E0.toInt()))
        song("bare", null)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        TestMedia.removeFromLibrary(appContext, mime, folder, prefix)
    }

    private fun picture(argb: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun song(name: String, cover: ByteArray?) {
        val file = TestMedia.scratch(appContext, "cover-$name.mp3")
        TestMedia.writeSilentMp3(file, frames = 400, title = "$prefix $name", picture = cover)
        TestMedia.addToLibrary(appContext, file, "$prefix $name.mp3", mime, folder)
    }

    /** The three songs as the library's own reading of the phone lists them, in [database]. */
    private suspend fun theSongs(database: DrifterDatabase): Map<String, TrackEntity> {
        val syncer = LibrarySyncer(MediaStoreAudioSource(appContext), database, UserPreferencesRepository(appContext))
        val deadline = System.currentTimeMillis() + 60_000
        var listed = emptyList<TrackEntity>()
        // Android lists a new file a moment after it is added, and its length a moment after that.
        while (System.currentTimeMillis() < deadline) {
            syncer.sync()
            listed = database.trackDao().visible().filter { it.fileName.startsWith(prefix) }
            if (listed.size == 3) return listed.associateBy { it.fileName.removePrefix("$prefix ").substringBefore('.') }
            Thread.sleep(500)
        }
        throw AssertionError("the library listed ${listed.map { it.fileName }} of the three test songs")
    }

    /** How many bytes Android gives for [address], or -1 when it has nothing there. */
    private fun opened(address: String): Int = try {
        appContext.contentResolver.openInputStream(Uri.parse(address))?.use { it.readBytes().size } ?: -1
    } catch (_: IOException) {
        -1
    }

    @Test
    fun songsOfOneAlbumEachShowTheCoverInTheirOwnFile() = runBlocking {
        val name = "drifter-test-covers.db"
        appContext.deleteDatabase(name)
        val database = Room.databaseBuilder(appContext, DrifterDatabase::class.java, name).addMigrations(*DrifterDatabase.MIGRATIONS).build()
        try {
            val songs = theSongs(database)
            val red = songs.getValue("red")
            val blue = songs.getValue("blue")
            val bare = songs.getValue("bare")
            // What made the fault: to Android the three are one album, which has one picture.
            assertEquals("the songs of one folder are not one album to Android here", red.albumId, blue.albumId)
            assertEquals("the songs of one folder are not one album to Android here", red.albumId, bare.albumId)

            // Each song's picture has an address of its own.
            val addresses = listOf(red, blue, bare).map { it.toModel().artworkUri }
            assertEquals("the three songs share a picture's address: $addresses", 3, addresses.toSet().size)

            // And what is loaded from it, the way every screen loads a picture, is the song's own cover.
            val black = Color.Black
            val ofRed = artworkAccent(appContext, addresses[0], black)
            val ofBlue = artworkAccent(appContext, addresses[1], black)
            assertTrue("the red song's cover gives $ofRed", ofRed != null && ofRed.red > ofRed.blue + 0.3f && ofRed.red > ofRed.green + 0.3f)
            assertTrue("the blue song's cover gives $ofBlue", ofBlue != null && ofBlue.blue > ofBlue.red + 0.3f && ofBlue.blue > ofBlue.green + 0.3f)
            assertNotEquals(ofRed, ofBlue)

            // A song without a cover, in a file that names no album, borrows no other song's.
            assertNull("the song without a cover shows a picture", artworkAccent(appContext, addresses[2], black))

            // Outside Drifter the address is opened as it stands. Android goes by the path, so it
            // gives for a track's address what it gives for the album's (a picture or none).
            val asAlbum = opened(TrackArtwork.albumOf(addresses[0]))
            val asTrack = opened(addresses[0])
            assertEquals("Android opens a track's address otherwise than its album's", asAlbum, asTrack)
            TestMedia.writeReport(
                appContext,
                "track-artwork.txt",
                "Android ${android.os.Build.VERSION.RELEASE}: the album's picture as Android gives it is $asAlbum bytes (-1: none), and the same under a track's address.",
            )
        } finally {
            database.close()
            appContext.deleteDatabase(name)
        }
    }
}
