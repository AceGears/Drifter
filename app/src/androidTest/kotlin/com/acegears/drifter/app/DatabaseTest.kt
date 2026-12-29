package com.acegears.drifter.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.database.DrifterDatabase
import com.acegears.drifter.core.database.ExportEntity
import com.acegears.drifter.core.database.FavoriteEntity
import com.acegears.drifter.core.database.LyricsEntity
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
            .addMigrations(DrifterDatabase.MIGRATION_1_2, DrifterDatabase.MIGRATION_2_3, DrifterDatabase.MIGRATION_3_4)
            .build()

    @Before
    @After
    fun removeTheFile() {
        context.deleteDatabase(name)
    }

    /**
     * Versions 2, 3 and 4 each only added a table. A version 1 file is therefore today's
     * file without those three tables; it is made that way here, with a favourite in it,
     * and then opened by the app's own code. Room runs the three migrations and afterwards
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
            raw.execSQL("DROP TABLE exports")
            raw.execSQL("DROP TABLE video_state")
            raw.execSQL("DROP TABLE lyrics")
            raw.version = 1
        }

        val migrated = open()
        try {
            assertEquals(4, migrated.openHelper.writableDatabase.version)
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

            dao.setDone(first, "content://out/1", "First.mp4", 1_234, 5_000, 500)
            val done = dao.find(first)
            assertEquals("DONE", done?.status)
            assertEquals(1_234L, done?.sizeBytes)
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
