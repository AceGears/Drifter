package com.acegears.drifter.media.export

import android.content.Context
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectCodec
import com.acegears.drifter.core.common.ProjectDecodeResult
import com.acegears.drifter.core.common.ProjectEditor
import com.acegears.drifter.core.common.SoundCover
import com.acegears.drifter.core.common.SoundCovers
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One saved project as found on disk. [project] is null when its file cannot be used. */
data class ProjectEntry(
    val id: String,
    val project: Project?,
    /** Why the project cannot be opened, in words for the user; null when it can. */
    val problem: String? = null,
    /** True when the newest save was damaged and the one before it was loaded instead. */
    val recovered: Boolean = false,
    val sizeBytes: Long = 0,
)

/**
 * Editing projects, one small text file each in the app's private storage. A project holds
 * references to source files and the edits made, never the media itself, so saving, copying
 * or deleting a project never touches a source file.
 *
 * Saves are atomic (written beside the file, then swapped in) and the previous save is kept
 * as a backup, so a crash or a full disk mid-save leaves a project that still opens.
 */
@Singleton
class ProjectStore @Inject constructor(@ApplicationContext context: Context) {
    private val directory = File(context.filesDir, "projects")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    private val pendingLock = Any()
    private val pending = HashMap<String, Job>()

    private val _projects = MutableStateFlow<List<ProjectEntry>>(emptyList())

    /** Every saved project, most recently changed first. Call [refresh] to read them from disk. */
    val projects: StateFlow<List<ProjectEntry>> = _projects.asStateFlow()

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val ids = directory.listFiles().orEmpty()
            .mapNotNull { file -> file.name.removeSuffix(BACKUP).removeSuffix(MAIN).takeIf { it != file.name && ID.matches(it) } }
            .distinct()
        _projects.value = ids.map(::read).sortedByDescending { it.project?.updatedAtMs ?: 0 }
    }

    suspend fun load(id: String): ProjectEntry = withContext(Dispatchers.IO) { read(id) }

    /** Saves now. False when the file could not be written; the previous save is then still in place. */
    suspend fun save(project: Project): Boolean {
        val saved = withContext(Dispatchers.IO) { writeLock.withLock { write(project) } }
        refresh()
        return saved
    }

    /**
     * Saves a moment after the last change, so a burst of edits becomes one write. This is the
     * automatic saving: screens call it on every edit and never ask the user to save.
     */
    fun autosave(project: Project) {
        synchronized(pendingLock) {
            pending.remove(project.id)?.cancel()
            pending[project.id] = scope.launch {
                delay(AUTOSAVE_DELAY_MS)
                save(project)
            }
        }
    }

    /** Waits for automatic saves that are still due, for example before a project is exported. */
    suspend fun flush() {
        val jobs = synchronized(pendingLock) { pending.values.toList() }
        jobs.joinAll()
    }

    suspend fun rename(id: String, name: String): Boolean {
        val project = load(id).project ?: return false
        return save(ProjectEditor.rename(project, name).copy(updatedAtMs = System.currentTimeMillis()))
    }

    /** A second project with the same clips and settings. The source files are shared, not copied. */
    suspend fun duplicate(id: String): Project? {
        val project = load(id).project ?: return null
        val now = System.currentTimeMillis()
        val copy = project.copy(id = newId(), name = ("${project.name} copy").take(80), createdAtMs = now, updatedAtMs = now)
        if (!save(copy)) return null
        // A cover is the project's own file, so the copy gets one of its own.
        cover(id)?.let { setCover(copy.id, it.jpeg) }
        return copy
    }

    /** The cover picture kept beside the project [id], or null: there is none, or the file is no cover. */
    suspend fun cover(id: String): SoundCover? = withContext(Dispatchers.IO) {
        if (!ID.matches(id)) return@withContext null
        val file = File(directory, id + COVER)
        try {
            if (file.isFile && file.length() <= SoundCovers.MAX_BYTES) SoundCovers.of(file.readBytes()) else null
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Keeps [jpeg] beside the project [id] as its cover, in the place of one that was there.
     * False when it is no cover or could not be written; an earlier cover then stays.
     */
    suspend fun setCover(id: String, jpeg: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (!ID.matches(id) || SoundCovers.of(jpeg) == null) return@withContext false
        writeLock.withLock {
            val temp = File(directory, id + COVER_TEMP)
            try {
                directory.mkdirs()
                FileOutputStream(temp).use { out ->
                    out.write(jpeg)
                    out.fd.sync()
                }
                // One step, so that there is a whole cover, the old or the new, at every moment.
                temp.renameTo(File(directory, id + COVER)).also { taken -> if (!taken) temp.delete() }
            } catch (_: IOException) {
                temp.delete()
                false
            }
        }
    }

    /** Removes the project's cover. The picture it was made from is not touched. */
    suspend fun clearCover(id: String) {
        withContext(Dispatchers.IO) {
            writeLock.withLock { if (ID.matches(id)) File(directory, id + COVER).delete() }
        }
    }

    /** Removes the project's own files. The media it refers to is not touched. */
    suspend fun delete(id: String) {
        synchronized(pendingLock) { pending.remove(id)?.cancel() }
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                if (ID.matches(id)) listOf(MAIN, BACKUP, TEMP, COVER, COVER_TEMP).forEach { File(directory, id + it).delete() }
            }
        }
        refresh()
    }

    /** Bytes used by all project files. */
    suspend fun storageBytes(): Long = withContext(Dispatchers.IO) { directory.listFiles().orEmpty().sumOf { it.length() } }

    private fun read(id: String): ProjectEntry {
        val main = File(directory, id + MAIN)
        val backup = File(directory, id + BACKUP)
        val size = main.length() + backup.length()
        val newest = decode(main)
        if (newest is ProjectDecodeResult.Ok) return ProjectEntry(id, newest.project, sizeBytes = size)
        val previous = decode(backup)
        if (previous is ProjectDecodeResult.Ok) return ProjectEntry(id, previous.project, recovered = true, sizeBytes = size)
        val problem = when (newest ?: previous) {
            is ProjectDecodeResult.NewerFormat -> "This project was made by a newer version of Drifter."
            else -> "This project's file is damaged and cannot be opened."
        }
        return ProjectEntry(id, null, problem = problem, sizeBytes = size)
    }

    private fun decode(file: File): ProjectDecodeResult? = try {
        if (file.isFile && file.length() <= MAX_PROJECT_BYTES) ProjectCodec.decode(file.readText()) else null
    } catch (_: IOException) {
        null
    }

    private fun write(project: Project): Boolean {
        if (!ID.matches(project.id)) return false
        val main = File(directory, project.id + MAIN)
        val backup = File(directory, project.id + BACKUP)
        val temp = File(directory, project.id + TEMP)
        try {
            directory.mkdirs()
            FileOutputStream(temp).use { out ->
                out.write(ProjectCodec.encode(project).toByteArray(Charsets.UTF_8))
                // On disk before the swap, so a power cut cannot leave an empty file in its place.
                out.fd.sync()
            }
            if (main.exists()) {
                // Keep the last save that is known to read as the backup; a damaged file must not replace it.
                if (decode(main) is ProjectDecodeResult.Ok) {
                    backup.delete()
                    if (!main.renameTo(backup)) {
                        temp.delete()
                        return false
                    }
                } else {
                    main.delete()
                }
            }
            if (!temp.renameTo(main)) {
                if (!main.exists()) backup.renameTo(main)
                temp.delete()
                return false
            }
            return true
        } catch (_: IOException) {
            temp.delete()
            return false
        }
    }

    private companion object {
        const val MAIN = ".json"
        const val BACKUP = ".json.bak"
        const val TEMP = ".json.tmp"
        const val COVER = ".cover.jpg"
        const val COVER_TEMP = ".cover.tmp"
        const val AUTOSAVE_DELAY_MS = 800L
        const val MAX_PROJECT_BYTES = 8L * 1024 * 1024
        val ID = Regex("[A-Za-z0-9-]{1,64}")
    }
}
