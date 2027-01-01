package com.acegears.drifter.media.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Project files on a real file system: saving, the backup, and recovery from a damaged save. */
@RunWith(AndroidJUnit4::class)
class ProjectStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = ProjectStore(context)
    private val directory = File(context.filesDir, "projects")

    private fun project(id: String, name: String) = Project(
        id = id,
        name = name,
        kind = ProjectKind.VIDEO,
        createdAtMs = 1_000,
        updatedAtMs = 2_000,
        clips = listOf(Clip("clip-1", "content://media/external/video/media/7", "holiday.mp4", 60_000, 5_000, 20_000, width = 1920, height = 1080)),
    )

    @Test
    fun aSavedProjectIsReadBackAsItWas() = runBlocking {
        val saved = project(store.newId(), "First cut")
        try {
            assertTrue(store.save(saved))
            val read = store.load(saved.id)
            assertEquals(saved, read.project)
            assertFalse(read.recovered)
            assertNull(read.problem)
            store.refresh()
            assertTrue(store.projects.value.any { it.id == saved.id })
        } finally {
            store.delete(saved.id)
        }
    }

    /** The least a JPEG can be and still say its size (600 by 400), with [mark] to tell two apart. */
    private fun jpeg(mark: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, 1, 0x90.toByte(), 2, 0x58, 3) +
        ByteArray(9) { mark.toByte() } + byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    @Test
    fun aCoverIsKeptBesideItsProjectCopiedWithItAndGoesWithIt() = runBlocking {
        val id = store.newId()
        var copyId: String? = null
        try {
            assertTrue(store.save(project(id, "With a cover")))
            assertNull(store.cover(id))
            // What is no JPEG is not kept, and nothing is left behind.
            assertFalse(store.setCover(id, ByteArray(40)))
            assertNull(store.cover(id))
            assertTrue(store.setCover(id, jpeg(1)))
            assertArrayEquals(jpeg(1), store.cover(id)?.jpeg)
            assertEquals(600 to 400, store.cover(id)?.let { it.width to it.height })
            // Another takes its place; the list of projects does not take the cover for a project.
            assertTrue(store.setCover(id, jpeg(2)))
            assertArrayEquals(jpeg(2), store.cover(id)?.jpeg)
            store.refresh()
            assertEquals(1, store.projects.value.count { it.id == id })
            assertEquals(listOf("$id.cover.jpg", "$id.json"), directory.list().orEmpty().filter { it.startsWith(id) }.sorted())
            // A copy of the project has a cover of its own.
            val copy = store.duplicate(id)?.id ?: throw AssertionError("the project was not copied")
            copyId = copy
            assertArrayEquals(jpeg(2), store.cover(copy)?.jpeg)
            store.clearCover(id)
            assertNull(store.cover(id))
            assertArrayEquals(jpeg(2), store.cover(copy)?.jpeg)
            // Deleting a project takes its cover with it.
            store.delete(copy)
            assertTrue(directory.list().orEmpty().none { it.startsWith(copy) })
            // An id that is not one of ours names no file.
            assertFalse(store.setCover("../outside", jpeg(1)))
            assertNull(store.cover("../outside"))
        } finally {
            store.delete(id)
            copyId?.let { store.delete(it) }
        }
    }

    @Test
    fun aDamagedSaveFallsBackToTheOneBefore() = runBlocking {
        val id = store.newId()
        try {
            assertTrue(store.save(project(id, "Before")))
            assertTrue(store.save(project(id, "After")))
            assertEquals("After", store.load(id).project?.name)

            // What a crash half-way through a write would leave if the swap were not atomic.
            File(directory, "$id.json").writeText("{\"format\":2,\"name\":\"Aft")
            val recovered = store.load(id)
            assertTrue(recovered.recovered)
            assertEquals("Before", recovered.project?.name)

            // Saving again must keep the good backup, not replace it with the damaged file.
            assertTrue(store.save(project(id, "Again")))
            assertEquals("Again", store.load(id).project?.name)
            File(directory, "$id.json").writeText("not a project")
            assertEquals("Before", store.load(id).project?.name)
        } finally {
            store.delete(id)
        }
    }

    @Test
    fun aProjectWithNoReadableFileSaysSoAndDeletingRemovesEveryFile() = runBlocking {
        val id = store.newId()
        assertTrue(store.save(project(id, "Doomed")))
        assertTrue(store.save(project(id, "Doomed twice")))
        File(directory, "$id.json").writeText("garbage")
        File(directory, "$id.json.bak").writeText("garbage")
        val entry = store.load(id)
        assertNull(entry.project)
        assertNotNull(entry.problem)

        store.delete(id)
        assertTrue(directory.listFiles().orEmpty().none { it.name.startsWith(id) })
    }

    @Test
    fun anIdThatIsNotOneOfOursIsNeverWritten() = runBlocking {
        assertFalse(store.save(project("../outside", "Escape")))
        assertFalse(File(directory.parentFile, "outside.json").exists())
    }
}
