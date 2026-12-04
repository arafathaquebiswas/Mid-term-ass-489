package com.cse489.smartlandmarks.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface VisitDao {

    @Insert
    suspend fun insert(visit: VisitEntity): Long

    @Query("SELECT * FROM visits ORDER BY createdAt DESC, localId DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<VisitEntity>>

    @Query("SELECT * FROM visits WHERE localId = :localId")
    suspend fun getById(localId: Long): VisitEntity?

    @Query("SELECT * FROM visits WHERE status = :status ORDER BY createdAt ASC, localId ASC")
    suspend fun withStatus(status: VisitStatus): List<VisitEntity>

    @Query("SELECT COUNT(*) FROM visits WHERE status IN ('QUEUED', 'PENDING')")
    fun observeOutstandingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM visits WHERE status IN ('QUEUED', 'PENDING')")
    suspend fun outstandingCount(): Int

    @Query("UPDATE visits SET status = 'PENDING', jobId = :jobId, error = NULL, updatedAt = :now WHERE localId = :localId")
    suspend fun markPending(localId: Long, jobId: Long, now: Long)

    @Query("UPDATE visits SET status = 'DONE', distance = :distance, error = NULL, updatedAt = :now WHERE localId = :localId")
    suspend fun markDone(localId: Long, distance: Double?, now: Long)

    @Query("UPDATE visits SET status = 'FAILED', error = :error, updatedAt = :now WHERE localId = :localId")
    suspend fun markFailed(localId: Long, error: String, now: Long)

    @Query("UPDATE visits SET attempts = attempts + 1, error = :error, updatedAt = :now WHERE localId = :localId")
    suspend fun recordAttempt(localId: Long, error: String, now: Long)

    /** Puts a failed visit back in the queue. Returns the number of rows changed (0 or 1). */
    @Query(
        "UPDATE visits SET status = 'QUEUED', jobId = NULL, error = NULL, attempts = 0, updatedAt = :now " +
            "WHERE localId = :localId AND status = 'FAILED'",
    )
    suspend fun requeue(localId: Long, now: Long): Int

    @Query("DELETE FROM visits WHERE status IN ('DONE', 'FAILED')")
    suspend fun clearFinished()
}
