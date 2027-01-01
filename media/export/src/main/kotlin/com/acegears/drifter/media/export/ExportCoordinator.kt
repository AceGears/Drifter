package com.acegears.drifter.media.export

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.ExportEta
import com.acegears.drifter.core.common.ExportPace
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.ProjectCodec
import com.acegears.drifter.core.common.ProjectDecodeResult
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.database.ExportDao
import com.acegears.drifter.core.database.ExportEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Runs queued exports one at a time. The export service calls [runQueue] and stays in the
 * foreground until it returns. All of it runs on the main thread except file copying.
 */
@Singleton
class ExportCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ExportDao,
    private val engine: ExportEngine,
    private val audioEngine: AudioEditExporter,
    private val projects: ProjectStore,
    private val output: MediaOutput,
) {
    private val tempDirectory = File(context.cacheDir, "export-tmp")
    private var runningId = -1L
    private var running: Deferred<ExportOutcome>? = null
    private var runningFile: File? = null

    private val _progress = MutableStateFlow<ExportProgress?>(null)
    val progress: StateFlow<ExportProgress?> = _progress.asStateFlow()

    /** Exports everything that is queued, oldest first, and returns when nothing is left. */
    suspend fun runQueue(
        onProgress: (title: String, percent: Int) -> Unit,
        onResult: (title: String, succeeded: Boolean, detail: String) -> Unit,
    ) = withContext(Dispatchers.Main) {
        while (true) {
            val next = dao.nextQueued() ?: break
            runOne(next, onProgress)
            // Cancelled exports say nothing: the user just asked for that.
            val ended = dao.find(next.id)
            when (ended?.status) {
                ExportStatus.DONE.name -> onResult(ended.outputName.ifEmpty { next.title }, true, "")
                ExportStatus.FAILED.name -> onResult(next.title, false, ended.message)
                else -> Unit
            }
        }
    }

    /** Marks every export that is waiting as interrupted, with the reason; they can be run again. */
    suspend fun abandonQueue(message: String) {
        dao.markUnfinishedInterrupted(message, now(), Long.MAX_VALUE)
    }

    /** Stops the export with this id if it is the one running. */
    fun cancelRunning(id: Long) {
        if (id == runningId) running?.cancel()
    }

    suspend fun temporaryBytes(): Long = withContext(Dispatchers.IO) { tempDirectory.listFiles().orEmpty().sumOf { it.length() } }

    /** Deletes leftover partial exports, never the one being written. Returns the bytes freed. */
    suspend fun clearTemporaryFiles(): Long {
        val keep = runningFile
        return withContext(Dispatchers.IO) {
            var freed = 0L
            for (file in tempDirectory.listFiles().orEmpty()) {
                if (file == keep) continue
                val size = file.length()
                if (file.delete()) freed += size
            }
            freed
        }
    }

    private suspend fun runOne(row: ExportEntity, onProgress: (String, Int) -> Unit) {
        dao.setStatus(row.id, ExportStatus.RUNNING.name, "", 0)
        val project = (ProjectCodec.decode(row.projectJson) as? ProjectDecodeResult.Ok)?.project
        if (project == null || !project.isExportable) {
            fail(row.id, "This export's settings could not be read.")
            return
        }
        val isVideo = row.kind != ExportRepository.KIND_AUDIO
        val needed = ExportPlan.estimateBytes(project) * 2 + SPACE_MARGIN_BYTES
        val temp = File(tempDirectory, "export-${row.id}.mp4")
        val free = withContext(Dispatchers.IO) {
            tempDirectory.mkdirs()
            temp.delete()
            tempDirectory.usableSpace
        }
        // The file is written once to working storage and then copied to where it is kept.
        if (free < needed) {
            fail(row.id, "Not enough free storage: about ${VideoLabels.size(needed)} is needed, ${VideoLabels.size(free)} is free.")
            return
        }
        runningId = row.id
        runningFile = temp
        _progress.value = ExportProgress(row.id, -1)
        onProgress(row.title, -1)
        try {
            // A cancelled export ends the await below with a CancellationException. That is
            // only the user's Cancel if this coroutine itself is still alive; if it is not,
            // the whole queue is being shut down and the exception continues upward.
            val outcome = try {
                coroutineScope {
                    // The engines report about twice a second, also when the figure has not moved,
                    // so what is left is worked out anew each time and a stalled export shows as one.
                    var pace = ExportPace()
                    val report: (Int) -> Unit = { percent ->
                        val now = SystemClock.elapsedRealtime()
                        pace = ExportEta.note(pace, percent, now)
                        _progress.value = ExportProgress(row.id, percent, leftMs = ExportEta.leftMs(pace, now))
                        onProgress(row.title, percent)
                    }
                    // A Music Editor project is rendered by Drifter's own sample engine; everything else by Transformer.
                    val task = async {
                        if (project.audioEdit != null) {
                            // The cover is the project's own file, read now: a project deleted or given
                            // another cover since the export was asked for is exported as it is now.
                            val cover = if (project.audio.cover) projects.cover(project.id) else null
                            val made = audioEngine.run(project, temp, cover, report)
                            if (made is ExportOutcome.Done && project.audio.cover && cover == null && project.audio.format != AudioFormat.WAV) {
                                made.copy(note = listOf(made.note, COVER_GONE).filter { it.isNotEmpty() }.joinToString(" "))
                            } else {
                                made
                            }
                        } else {
                            engine.run(project, temp, report)
                        }
                    }
                    running = task
                    task.await()
                }
            } catch (stopped: CancellationException) {
                if (!currentCoroutineContext().isActive) {
                    withContext(NonCancellable) {
                        dao.setStatus(row.id, ExportStatus.INTERRUPTED.name, "The export was stopped before it finished. It can be run again.", now())
                    }
                    throw stopped
                }
                dao.setStatus(row.id, ExportStatus.CANCELLED.name, "", now())
                return
            }
            when (outcome) {
                is ExportOutcome.Failed -> fail(row.id, outcome.message)
                is ExportOutcome.Done -> {
                    _progress.value = ExportProgress(row.id, 100, saving = true)
                    val format = if (project.audioEdit != null) project.audio.format else AudioFormat.M4A
                    val fileName = row.title + if (isVideo) ".mp4" else ".${format.extension}"
                    val mimeType = if (isVideo) "video/mp4" else format.mimeType
                    val destination = row.destinationUri.takeIf { it.isNotEmpty() }?.let(Uri::parse)
                    // Checked before it is copied to where it is kept: nothing unplayable is saved or called done.
                    val problem = withContext(Dispatchers.IO) { ExportCheck.problem(temp, expectPicture = isVideo) }
                    if (problem != null) {
                        fail(row.id, problem)
                    } else {
                        when (val saved = output.publish(temp, fileName, isVideo, mimeType, destination)) {
                            is PublishResult.Saved -> dao.setDone(row.id, saved.uri, saved.name, saved.sizeBytes, outcome.durationMs, now(), outcome.note)
                            is PublishResult.Failed -> fail(row.id, saved.message)
                        }
                    }
                }
            }
        } finally {
            running = null
            runningId = -1
            runningFile = null
            _progress.value = null
            withContext(NonCancellable + Dispatchers.IO) { temp.delete() }
        }
    }

    private suspend fun fail(id: Long, message: String) = dao.setStatus(id, ExportStatus.FAILED.name, message, now())

    private fun now(): Long = System.currentTimeMillis()

    private companion object {
        const val SPACE_MARGIN_BYTES = 32L * 1024 * 1024
        const val COVER_GONE = "Its cover picture was no longer with the project and is not in the file."
    }
}
