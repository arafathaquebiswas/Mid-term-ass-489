package com.cse489.smartlandmarks.data.sync

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager

interface SyncScheduler {
    /** A visit was queued or retried: make sure a sync run follows (after any run in progress). */
    fun scheduleSync()

    /** App start / connectivity regained: start a run only if none is already pending. */
    fun ensureScheduled()
}

class WorkManagerSyncScheduler(private val context: Context) : SyncScheduler {

    // APPEND_OR_REPLACE: a run in progress is never cancelled mid-request (that could lose a job_id);
    // the new run is chained after it instead.
    override fun scheduleSync() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)

    override fun ensureScheduled() = enqueue(ExistingWorkPolicy.KEEP)

    private fun enqueue(policy: ExistingWorkPolicy) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(VisitSyncWorker.UNIQUE_WORK_NAME, policy, VisitSyncWorker.buildRequest())
    }
}
