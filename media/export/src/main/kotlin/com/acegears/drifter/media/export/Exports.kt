package com.acegears.drifter.media.export

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.acegears.drifter.core.common.ExportOutput
import com.acegears.drifter.core.common.FileNames
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectCodec
import com.acegears.drifter.core.common.ProjectDecodeResult
import com.acegears.drifter.core.database.ExportDao
import com.acegears.drifter.core.database.ExportEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class ExportStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED, INTERRUPTED }

/** One export, waiting, running or finished. */
data class ExportJob(
    val id: Long,
    val title: String,
    val isVideo: Boolean,
    val status: ExportStatus,
    /** Why it failed or stopped; for a finished one, something to know about its file; empty otherwise. */
    val message: String,
    val outputUri: String,
    val outputName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val createdAtMs: Long,
    val finishedAtMs: Long,
) {
    val isActive: Boolean get() = status == ExportStatus.QUEUED || status == ExportStatus.RUNNING

    /**
     * The saved file's id in Android's media library, or -1 when it was saved somewhere the
     * library does not index (a place the user chose).
     */
    val mediaStoreId: Long
        get() {
            val uri = Uri.parse(outputUri)
            if (uri.authority != MediaStore.AUTHORITY) return -1
            return try {
                ContentUris.parseId(uri)
            } catch (_: NumberFormatException) {
                -1
            } catch (_: UnsupportedOperationException) {
                -1
            }
        }
}

/** How far the running export is. [percent] is -1 while that is not known. */
/** [leftMs] is how long the export still has by its pace so far ([ExportEta]); null while that cannot be said. */
data class ExportProgress(val jobId: Long, val percent: Int, val saving: Boolean = false, val leftMs: Long? = null)

/** The export queue and its history, as the rest of the app sees them. */
@Singleton
class ExportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ExportDao,
    private val coordinator: ExportCoordinator,
    private val output: MediaOutput,
    private val pcm: PcmStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Newest first: waiting and running exports, then the history. */
    val jobs: Flow<List<ExportJob>> = dao.observeAll().map { rows -> rows.map { it.toJob() } }

    val progress: StateFlow<ExportProgress?> = coordinator.progress

    val hasDefaultLocation: Boolean get() = output.hasDefaultLocation

    fun defaultFolder(isVideo: Boolean): String = output.defaultFolder(isVideo)

    /**
     * Queues an export of [project] as it is now and starts the export service. [destination]
     * is a document the user created to save into, or null for Drifter's folder in Movies or
     * Music. Returns the new export's id.
     */
    suspend fun enqueue(project: Project, fileName: String, destination: Uri?): Long {
        val id = dao.insert(
            ExportEntity(
                title = FileNames.sanitize(fileName),
                kind = if (project.output == ExportOutput.AUDIO_ONLY || project.audioEdit != null) KIND_AUDIO else KIND_VIDEO,
                projectJson = ProjectCodec.encode(project),
                destinationUri = destination?.toString().orEmpty(),
                status = ExportStatus.QUEUED.name,
                createdAtMs = System.currentTimeMillis(),
            ),
        )
        if (!startService()) {
            // Nothing will run it; left waiting it would look as if it were on its way.
            coordinator.abandonQueue("Android did not let this export start. Open Drifter and run it again.")
        }
        return id
    }

    /** Stops an export that is waiting or running. A file already being written is removed. */
    suspend fun cancel(id: Long) {
        if (dao.cancelQueued(id, System.currentTimeMillis()) == 0) coordinator.cancelRunning(id)
    }

    /** Runs a finished, failed or interrupted export again, to Drifter's own folder. */
    suspend fun exportAgain(id: Long): Boolean {
        val row = dao.find(id) ?: return false
        val project = (ProjectCodec.decode(row.projectJson) as? ProjectDecodeResult.Ok)?.project ?: return false
        if (!output.hasDefaultLocation) return false
        // The document chosen the first time has been used; a second run must not write over it.
        enqueue(project, row.title, destination = null)
        return true
    }

    /** Removes the record from the history. The exported file stays where it is. */
    suspend fun removeFromHistory(id: Long) = dao.deleteFinished(id)

    /**
     * Call once when the app starts: exports that were waiting or running when the app was
     * last killed are marked as interrupted, and their partial files are removed.
     */
    fun recoverAfterRestart() {
        val startedAt = System.currentTimeMillis()
        scope.launch {
            // Only exports from before this start: one queued in the first moments of this run is live.
            dao.markUnfinishedInterrupted("Drifter was closed before this export finished. It can be run again.", startedAt, startedAt)
            coordinator.clearTemporaryFiles()
        }
    }

    /** Space used by working files: sounds decoded for editing, and partial exports. */
    suspend fun temporaryBytes(): Long = coordinator.temporaryBytes() + pcm.bytes()

    /** Removes working files. Nothing of the user's is touched; a sound is decoded again when next opened. */
    suspend fun clearTemporaryFiles(): Long = coordinator.clearTemporaryFiles() + pcm.clear()

    /**
     * False when Android refuses: from Android 12 a foreground service cannot be started by an
     * app that has been out of sight for more than a few seconds, and an export can be asked
     * for just before the app is left.
     */
    private fun startService(): Boolean = try {
        ContextCompat.startForegroundService(context, Intent(context, ExportService::class.java).setAction(ExportService.ACTION_RUN))
        true
    } catch (_: IllegalStateException) {
        false
    }

    private fun ExportEntity.toJob() = ExportJob(
        id = id,
        title = title,
        isVideo = kind != KIND_AUDIO,
        status = ExportStatus.entries.firstOrNull { it.name == status } ?: ExportStatus.FAILED,
        message = message,
        outputUri = outputUri,
        outputName = outputName,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        createdAtMs = createdAtMs,
        finishedAtMs = finishedAtMs,
    )

    internal companion object {
        const val KIND_VIDEO = "VIDEO"
        const val KIND_AUDIO = "AUDIO"
    }
}
