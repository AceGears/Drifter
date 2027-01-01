package com.acegears.drifter.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ExportDao {

    @Query("SELECT * FROM exports ORDER BY created_at DESC, id DESC")
    abstract fun observeAll(): Flow<List<ExportEntity>>

    @Query("SELECT * FROM exports WHERE id = :id")
    abstract suspend fun find(id: Long): ExportEntity?

    /** The export that has waited longest. */
    @Query("SELECT * FROM exports WHERE status = 'QUEUED' ORDER BY created_at ASC, id ASC LIMIT 1")
    abstract suspend fun nextQueued(): ExportEntity?

    @Insert
    abstract suspend fun insert(export: ExportEntity): Long

    @Query("UPDATE exports SET status = :status, message = :message, finished_at = :finishedAtMs WHERE id = :id")
    abstract suspend fun setStatus(id: Long, status: String, message: String, finishedAtMs: Long)

    @Query(
        "UPDATE exports SET status = 'DONE', message = :message, output_uri = :outputUri, output_name = :outputName, " +
            "size_bytes = :sizeBytes, duration_ms = :durationMs, finished_at = :finishedAtMs WHERE id = :id",
    )
    abstract suspend fun setDone(id: Long, outputUri: String, outputName: String, sizeBytes: Long, durationMs: Long, finishedAtMs: Long, message: String)

    /** Only an export still waiting can be cancelled this way; a running one is stopped by its runner. */
    @Query("UPDATE exports SET status = 'CANCELLED', finished_at = :finishedAtMs WHERE id = :id AND status = 'QUEUED'")
    abstract suspend fun cancelQueued(id: Long, finishedAtMs: Long): Int

    /** After the app was killed mid-export: nothing is running any more, so say so. */
    @Query(
        "UPDATE exports SET status = 'INTERRUPTED', message = :message, finished_at = :finishedAtMs " +
            "WHERE (status = 'QUEUED' OR status = 'RUNNING') AND created_at < :createdBeforeMs",
    )
    abstract suspend fun markUnfinishedInterrupted(message: String, finishedAtMs: Long, createdBeforeMs: Long): Int

    /** Removes the record only. The exported file, if any, stays where it is. */
    @Query("DELETE FROM exports WHERE id = :id AND status != 'RUNNING' AND status != 'QUEUED'")
    abstract suspend fun deleteFinished(id: Long)
}
