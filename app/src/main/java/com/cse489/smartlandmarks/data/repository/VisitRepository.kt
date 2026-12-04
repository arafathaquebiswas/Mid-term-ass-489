package com.cse489.smartlandmarks.data.repository

import com.cse489.smartlandmarks.data.local.VisitDao
import com.cse489.smartlandmarks.data.local.VisitEntity
import com.cse489.smartlandmarks.data.local.toDomain
import com.cse489.smartlandmarks.data.sync.SyncScheduler
import com.cse489.smartlandmarks.domain.Visit
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Every visit is first written to Room as QUEUED and then handed to the background sync
 * (WorkManager). The same path works online and offline: offline the work simply waits for
 * connectivity, and it survives app restarts because both the row and the work are persisted.
 */
class VisitRepository(
    private val dao: VisitDao,
    private val scheduler: SyncScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    val history: Flow<List<Visit>> = dao.observeRecent().map { rows -> rows.map { it.toDomain() } }

    val outstandingCount: Flow<Int> = dao.observeOutstandingCount()

    suspend fun queueVisit(landmarkId: Int, landmarkTitle: String, userLat: Double, userLon: Double): Long {
        val id = dao.insert(
            VisitEntity(
                landmarkId = landmarkId,
                landmarkTitle = landmarkTitle,
                userLat = userLat,
                userLon = userLon,
                createdAt = clock(),
                status = VisitStatus.QUEUED,
            ),
        )
        scheduler.scheduleSync()
        return id
    }

    /** Re-queues a FAILED visit. Returns false if it was not in the FAILED state. */
    suspend fun retry(localId: Long): Boolean {
        val changed = dao.requeue(localId, clock()) > 0
        if (changed) scheduler.scheduleSync()
        return changed
    }

    /** Called on app start / reconnect so outstanding work is never forgotten. */
    suspend fun ensureSyncScheduled() {
        if (dao.outstandingCount() > 0) scheduler.ensureScheduled()
    }

    suspend fun clearFinished() = dao.clearFinished()
}
