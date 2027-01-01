package com.acegears.drifter.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.TrackEdit
import com.acegears.drifter.core.database.AlbumEditEntity
import com.acegears.drifter.core.database.BookmarkEntity
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.ExportEntity
import com.acegears.drifter.core.database.FavoriteEntity
import com.acegears.drifter.core.database.LyricsEntity
import com.acegears.drifter.core.database.TrackEditEntity
import com.acegears.drifter.core.database.VideoPlaylistEntity
import com.acegears.drifter.core.database.toEntity
import com.acegears.drifter.core.database.toModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The database on Android's own SQLite: the migrations, and the queries exports depend on. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "drifter-test.db"

    private fun open(): DrifterDatabase =
        Room.databaseBuilder(context, DrifterDatabase::class.java, name)
            .addMigrations(*DrifterDatabase.MIGRATIONS)
            .build()

    @Before
    @After
    fun removeTheFile() {
        context.deleteDatabase(name)
    }

    /**
     * Versions 2, 3, 4, 6, 7 and 8 each only added a table, and version 5 two more and a column
     * of a table version 1 did not have. A version 1 file is therefore today's file without
     * those eight tables; it is made that way here, with a favourite in it,
     * and then opened by the app's own code. Room runs the seven migrations and afterwards
     * compares every table with what the code expects: a migration whose SQL differed from
     * its entity by one column or one NOT NULL would fail right there.
     */
    @Test
    fun aVersionOneDatabaseIsBroughtUpToDateWithItsDataKept() = runBlocking {
        open().apply {
            userStateDao().addFavorite(FavoriteEntity(trackId = 7, addedAtMs = 123))
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE track_bookmarks")
            raw.execSQL("DROP TABLE album_edits")
            raw.execSQL("DROP TABLE track_edits")
            raw.execSQL("DROP TABLE video_playlist_items")
            raw.execSQL("DROP TABLE video_playlists")
            raw.execSQL("DROP TABLE exports")
            raw.execSQL("DROP TABLE video_state")
            raw.execSQL("DROP TABLE lyrics")
            raw.version = 1
        }

        val migrated = open()
        try {
            assertEquals(8, migrated.openHelper.writableDatabase.version)
            assertEquals(listOf(7L), migrated.userStateDao().observeFavoriteIds().first())
            // The tables the migrations made can be used through their DAOs.
            migrated.lyricsDao().put(LyricsEntity(trackId = 7, text = "la la", source = "EDITED", offsetMs = 0))
            assertEquals("la la", migrated.lyricsDao().find(7)?.text)
            val id = migrated.exportDao().insert(queued("Holiday", createdAtMs = 10))
            assertEquals("Holiday", migrated.exportDao().find(id)?.title)
        } finally {
            migrated.close()
        }
    }

    /**
     * Version 5 changed a table that holds what the user did: a version 4 file is made with a
     * video's saved place and favourite in it (the table rebuilt without the new column, as
     * it was), and opened. The row must come through whole, with "no delay" in the new column.
     */
    @Test
    fun aVersionFourDatabaseKeepsWhatWasRememberedAboutVideos() = runBlocking {
        open().apply {
            videoStateDao().saveProgress(videoId = 9, positionMs = 61_000, durationMs = 300_000, playedAtMs = 77, completed = false)
            videoStateDao().setFavorite(9, true)
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE track_bookmarks")
            raw.execSQL("DROP TABLE album_edits")
            raw.execSQL("DROP TABLE track_edits")
            raw.execSQL("DROP TABLE video_playlist_items")
            raw.execSQL("DROP TABLE video_playlists")
            raw.execSQL("ALTER TABLE video_state RENAME TO video_state_now")
            raw.execSQL(
                "CREATE TABLE `video_state` (`video_id` INTEGER NOT NULL, `position_ms` INTEGER NOT NULL, " +
                    "`duration_ms` INTEGER NOT NULL, `last_played_at` INTEGER NOT NULL, `completed` INTEGER NOT NULL, " +
                    "`favorite` INTEGER NOT NULL, `hidden` INTEGER NOT NULL, `subtitle_uri` TEXT NOT NULL, PRIMARY KEY(`video_id`))",
            )
            raw.execSQL(
                "INSERT INTO video_state SELECT video_id, position_ms, duration_ms, last_played_at, completed, favorite, " +
                    "hidden, subtitle_uri FROM video_state_now",
            )
            raw.execSQL("DROP TABLE video_state_now")
            raw.version = 4
        }

        val migrated = open()
        try {
            assertEquals(8, migrated.openHelper.writableDatabase.version)
            val kept = migrated.videoStateDao().find(9)
            assertEquals(61_000L, kept?.positionMs)
            assertEquals(true, kept?.favorite)
            assertEquals(0L, kept?.subtitleDelayMs)

            // The new column is written by itself and leaves the rest of the row alone.
            migrated.videoStateDao().setSubtitleDelay(9, -500)
            val delayed = migrated.videoStateDao().find(9)
            assertEquals(-500L, delayed?.subtitleDelayMs)
            assertEquals(61_000L, delayed?.positionMs)
            migrated.videoStateDao().setSubtitleDelay(12, 300)
            assertEquals(300L, migrated.videoStateDao().find(12)?.subtitleDelayMs)
        } finally {
            migrated.close()
        }
    }

    /** Version 6 added a table: a version 5 file is today's without it. What was there stays, and edits can be kept. */
    @Test
    fun aVersionFiveDatabaseIsBroughtUpToDateAndKeepsEditedDetails() = runBlocking {
        open().apply {
            userStateDao().addFavorite(FavoriteEntity(trackId = 7, addedAtMs = 123))
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE track_bookmarks")
            raw.execSQL("DROP TABLE album_edits")
            raw.execSQL("DROP TABLE track_edits")
            raw.version = 5
        }

        val migrated = open()
        try {
            assertEquals(8, migrated.openHelper.writableDatabase.version)
            assertEquals(listOf(7L), migrated.userStateDao().observeFavoriteIds().first())

            val dao = migrated.trackEditDao()
            assertNull(dao.find(7))
            dao.put(TrackEditEntity(trackId = 7, title = "Morning", artist = null, albumArtist = null, genre = "Jazz", year = 1999, trackNumber = null))
            assertEquals(TrackEdit(title = "Morning", genre = "Jazz", year = 1999), dao.find(7)?.toModel())
            // Edited again, the row is replaced whole: a field put back is empty again.
            dao.put(TrackEdit(artist = "Someone").toEntity(7))
            assertEquals(TrackEdit(artist = "Someone"), dao.find(7)?.toModel())
            assertEquals(listOf(7L), dao.all().map { it.trackId })
            dao.delete(7)
            assertNull(dao.find(7))
            assertTrue(dao.all().isEmpty())
        } finally {
            migrated.close()
        }
    }

    /** Version 7 added a table: a version 6 file is today's without it. An edited track stays edited, and an album can be named. */
    @Test
    fun aVersionSixDatabaseIsBroughtUpToDateAndKeepsAlbumNames() = runBlocking {
        open().apply {
            trackEditDao().put(TrackEdit(title = "Morning").toEntity(7))
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE track_bookmarks")
            raw.execSQL("DROP TABLE album_edits")
            raw.version = 6
        }

        val migrated = open()
        try {
            assertEquals(8, migrated.openHelper.writableDatabase.version)
            val dao = migrated.trackEditDao()
            assertEquals(TrackEdit(title = "Morning"), dao.find(7)?.toModel())

            assertNull(dao.albumTitle(4))
            dao.putAlbum(AlbumEditEntity(albumId = 4, title = "Live at Home"))
            dao.putAlbum(AlbumEditEntity(albumId = 9, title = "Demos"))
            assertEquals("Live at Home", dao.albumTitle(4))
            // Named again, the name is replaced; taken away, only that album's goes.
            dao.putAlbum(AlbumEditEntity(albumId = 4, title = "Live"))
            assertEquals(mapOf(4L to "Live", 9L to "Demos"), dao.albums().associate { it.albumId to it.title })
            dao.deleteAlbum(4)
            assertNull(dao.albumTitle(4))
            assertEquals("Demos", dao.albumTitle(9))
        } finally {
            migrated.close()
        }
    }

    /** Version 8 added a table: a version 7 file is today's without it. A named album stays named, and places in tracks can be kept. */
    @Test
    fun aVersionSevenDatabaseIsBroughtUpToDateAndKeepsBookmarks() = runBlocking {
        open().apply {
            trackEditDao().putAlbum(AlbumEditEntity(albumId = 4, title = "Live at Home"))
            close()
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE track_bookmarks")
            raw.version = 7
        }

        val migrated = open()
        try {
            assertEquals(8, migrated.openHelper.writableDatabase.version)
            assertEquals("Live at Home", migrated.trackEditDao().albumTitle(4))

            val dao = migrated.bookmarkDao()
            assertEquals(emptyList<BookmarkEntity>(), dao.of(7))
            val solo = dao.insert(BookmarkEntity(trackId = 7, positionMs = 95_000, label = "The solo", createdAtMs = 2))
            val start = dao.insert(BookmarkEntity(trackId = 7, positionMs = 5_000, label = "", createdAtMs = 3))
            dao.insert(BookmarkEntity(trackId = 9, positionMs = 1_000, label = "Another track", createdAtMs = 4))
            // Each has an id of its own, and a track's are given in the track's order.
            assertTrue("ids $solo and $start", solo > 0 && start > 0 && solo != start)
            assertEquals(listOf(5_000L to "", 95_000L to "The solo"), dao.of(7).map { it.positionMs to it.label })
            assertEquals(listOf(start, solo), dao.observe(7).first().map { it.id })
            // Removing one takes that one only.
            dao.delete(start)
            assertEquals(listOf("The solo"), dao.of(7).map { it.label })
            assertEquals(listOf("Another track"), dao.of(9).map { it.label })
        } finally {
            migrated.close()
        }
    }

    @Test
    fun aVideoPlaylistKeepsItsOrderAndGoesWithoutTakingAnythingElse() = runBlocking {
        val database = open()
        try {
            val dao = database.videoPlaylistDao()
            database.videoStateDao().setFavorite(3, true)
            val trips = dao.insert(VideoPlaylistEntity(name = "Trips", createdAtMs = 1, updatedAtMs = 1))
            val kids = dao.insert(VideoPlaylistEntity(name = "kids", createdAtMs = 2, updatedAtMs = 2))
            dao.setVideos(trips, listOf(3, 1, 2), nowMs = 10)
            dao.setVideos(kids, listOf(2), nowMs = 10)
            assertEquals(listOf(3L, 1L, 2L), dao.videoIds(trips))
            // By name, whatever the letters' case.
            assertEquals(listOf("kids", "Trips"), dao.observePlaylists().first().map { it.name })

            // Written again as a whole: places have no gaps and nothing is left over.
            dao.setVideos(trips, listOf(1, 3), nowMs = 20)
            assertEquals(listOf(1L, 3L), dao.videoIds(trips))
            assertEquals(listOf(0, 1), dao.observeItems().first().filter { it.playlistId == trips }.map { it.position })
            dao.rename(trips, "Journeys", nowMs = 30)
            assertEquals("Journeys", dao.name(trips))

            // Deleting one playlist takes its list and nothing else.
            dao.delete(trips)
            assertNull(dao.name(trips))
            assertEquals(listOf(kids), dao.observeItems().first().map { it.playlistId })
            assertEquals(true, database.videoStateDao().find(3)?.favorite)
        } finally {
            database.close()
        }
    }

    @Test
    fun exportsRunOldestFirstAndUnfinishedOnesAreMarkedAfterARestart() = runBlocking {
        val database = open()
        try {
            val dao = database.exportDao()
            val second = dao.insert(queued("Second", createdAtMs = 200))
            val first = dao.insert(queued("First", createdAtMs = 100))
            assertEquals(first, dao.nextQueued()?.id)

            dao.setStatus(first, "RUNNING", "", 0)
            assertEquals(second, dao.nextQueued()?.id)
            // A running export cannot be removed from the list, a queued one can be cancelled.
            dao.deleteFinished(first)
            assertNotNull(dao.find(first))
            assertEquals(1, dao.cancelQueued(second, finishedAtMs = 300))
            assertEquals(0, dao.cancelQueued(first, finishedAtMs = 300))
            assertNull(dao.nextQueued())

            // The app was killed: what was still running then is marked, not left "running".
            val marked = dao.markUnfinishedInterrupted("stopped", finishedAtMs = 400, createdBeforeMs = 1_000)
            assertEquals(1, marked)
            assertEquals("INTERRUPTED", dao.find(first)?.status)
            assertEquals("CANCELLED", dao.find(second)?.status)

            // A finished export says nothing of why it had stopped before, unless there is something to know of its file.
            dao.setDone(first, "content://out/1", "First.mp4", 1_234, 5_000, 500, "")
            val done = dao.find(first)
            assertEquals("DONE", done?.status)
            assertEquals(1_234L, done?.sizeBytes)
            assertEquals("", done?.message)
            dao.setDone(first, "content://out/1", "First.mp4", 1_234, 5_000, 500, "Made without its details.")
            assertEquals("Made without its details.", dao.find(first)?.message)
            dao.deleteFinished(first)
            assertNull(dao.find(first))
            assertTrue(dao.observeAll().first().all { it.id == second })
        } finally {
            database.close()
        }
    }

    private fun queued(title: String, createdAtMs: Long) =
        ExportEntity(title = title, kind = "VIDEO", projectJson = "{}", destinationUri = "", status = "QUEUED", createdAtMs = createdAtMs)
}
