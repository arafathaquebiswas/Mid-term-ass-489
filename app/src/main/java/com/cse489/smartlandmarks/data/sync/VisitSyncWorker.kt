package com.cse489.smartlandmarks.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.cse489.smartlandmarks.data.local.VisitDao
import com.cse489.smartlandmarks.data.local.VisitEntity
import com.cse489.smartlandmarks.data.remote.ApiError
import com.cse489.smartlandmarks.data.remote.ApiResult
import com.cse489.smartlandmarks.data.remote.JobStatus
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * The single background mechanism required by the exam (requirements 8 and 10):
 *
 *  1. Drains the offline queue: every QUEUED visit is sent to visit_landmark and gets a job_id.
 *  2. Polls get_job_status for every PENDING job until it is done/failed, writing the distance
 *     (or the failure) into Room, which the UI observes.
 *
 * It runs only with network connectivity (WorkManager constraint), never on the UI thread, and
 * survives process death because WorkManager persists it. Network/server failures return
 * Result.retry(), so WorkManager re-runs it with exponential backoff.
 */
class VisitSyncWorker(
    context: Context,
    params: WorkerParameters,
    private val visitDao: VisitDao,
    private val remote: LandmarkRemoteDataSource,
    private val landmarkRepository: LandmarkRepository,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val maxPollRounds: Int = DEFAULT_MAX_POLL_ROUNDS,
    private val clock: () -> Long = System::currentTimeMillis,
) : CoroutineWorker(context, params) {

    private data class Outcome(
        val networkDown: Boolean = false,
        val transientError: Boolean = false,
        val resolved: Int = 0,
    )

    override suspend fun doWork(): Result {
        var resolvedAny = false
        var round = 0
        while (true) {
            val submitted = submitQueuedVisits()
            val polled = if (submitted.networkDown) Outcome(networkDown = true) else pollPendingJobs()
            if (polled.resolved > 0) resolvedAny = true

            val mustBackOff = submitted.networkDown || polled.networkDown ||
                submitted.transientError || polled.transientError
            if (mustBackOff || visitDao.outstandingCount() == 0) break
            if (++round >= maxPollRounds) break
            delay(pollIntervalMs) // jobs need a few seconds on the server; poll again shortly
        }

        // Visits change score / visit_count / avg_distance server-side: refresh the cache.
        if (resolvedAny) landmarkRepository.refresh()

        return if (visitDao.outstandingCount() == 0) Result.success() else Result.retry()
    }

    private suspend fun submitQueuedVisits(): Outcome {
        var transient = false
        for (visit in visitDao.withStatus(VisitStatus.QUEUED)) {
            when (val result = remote.submitVisit(visit.landmarkId, visit.userLat, visit.userLon)) {
                is ApiResult.Success -> visitDao.markPending(visit.localId, result.value, clock())
                is ApiResult.Failure -> when {
                    result.error is ApiError.Network -> return Outcome(networkDown = true)
                    result.error.isTransient -> {
                        transient = true
                        recordTransientFailure(visit, result.error)
                    }
                    else -> visitDao.markFailed(visit.localId, result.error.userMessage(), clock())
                }
            }
        }
        return Outcome(transientError = transient)
    }

    private suspend fun pollPendingJobs(): Outcome {
        var transient = false
        var resolved = 0
        for (visit in visitDao.withStatus(VisitStatus.PENDING)) {
            val jobId = visit.jobId
            if (jobId == null) {
                visitDao.markFailed(visit.localId, "Missing job id", clock())
                continue
            }
            when (val result = remote.jobStatus(jobId)) {
                is ApiResult.Success -> when (val status = result.value) {
                    is JobStatus.Done -> {
                        visitDao.markDone(visit.localId, status.distance, clock())
                        resolved++
                    }
                    is JobStatus.Failed -> {
                        val reason = status.reason?.let { "The server could not process the visit: $it" }
                            ?: "The server could not process the visit."
                        visitDao.markFailed(visit.localId, reason, clock())
                        resolved++
                    }
                    JobStatus.Pending -> Unit // still processing; checked again next round
                }
                is ApiResult.Failure -> when {
                    result.error is ApiError.Network -> return Outcome(networkDown = true, resolved = resolved)
                    result.error.isTransient -> {
                        transient = true
                        recordTransientFailure(visit, result.error)
                    }
                    else -> visitDao.markFailed(visit.localId, result.error.userMessage(), clock())
                }
            }
        }
        return Outcome(transientError = transient, resolved = resolved)
    }

    /** Server errors are retried with backoff, but not forever. Lost connectivity never counts. */
    private suspend fun recordTransientFailure(visit: VisitEntity, error: ApiError) {
        if (visit.attempts + 1 >= MAX_ATTEMPTS) {
            visitDao.markFailed(visit.localId, "Gave up after $MAX_ATTEMPTS attempts: ${error.userMessage()}", clock())
        } else {
            visitDao.recordAttempt(visit.localId, error.userMessage(), clock())
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "visit-sync"
        const val DEFAULT_POLL_INTERVAL_MS = 2_000L
        const val DEFAULT_MAX_POLL_ROUNDS = 30
        const val MAX_ATTEMPTS = 8

        fun buildRequest(): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<VisitSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .addTag(UNIQUE_WORK_NAME)
                .build()
    }
}
