package com.acegears.drifter.media.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import java.io.File
import kotlinx.coroutines.runBlocking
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
