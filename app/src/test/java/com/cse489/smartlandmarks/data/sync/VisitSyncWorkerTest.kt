package com.cse489.smartlandmarks.data.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.cse489.smartlandmarks.data.local.AppDatabase
import com.cse489.smartlandmarks.data.local.VisitEntity
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.remote.NetworkModule
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.data.sync.FakeApiDispatcher.Companion.json
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class VisitSyncWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var api: FakeApiDispatcher
    private lateinit var remote: LandmarkRemoteDataSource
    private lateinit var landmarks: LandmarkRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        api = FakeApiDispatcher()
        server = MockWebServer().apply { dispatcher = api; start() }
        val client = NetworkModule.createApiClient({ "TESTKEY" }, enableLogging = false)
        remote = LandmarkRemoteDataSource(NetworkModule.createApi(server.url("/").toString(), client))
        landmarks = LandmarkRepository(remote, db.landmarkDao(), imageBaseUrl = server.url("/").toString())
    }

    @After
    fun tearDown() {
        db.close()
        runCatching { server.shutdown() }
    }

    private fun worker(maxPollRounds: Int = 10) = TestListenableWorkerBuilder<VisitSyncWorker>(context)
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                VisitSyncWorker(appContext, workerParameters, db.visitDao(), remote, landmarks, pollIntervalMs = 10, maxPollRounds = maxPollRounds)
        })
        .build()

    private fun queueVisit(): Long = runBlocking {
        db.visitDao().insert(
            VisitEntity(landmarkId = 1, landmarkTitle = "Ahsan Manzil", userLat = 23.7, userLon = 90.4, createdAt = 1, status = VisitStatus.QUEUED),
        )
    }

    private fun visit(id: Long) = runBlocking { db.visitDao().getById(id)!! }

    @Test
    fun queuedVisit_isSubmitted_polledUntilDone_andCacheRefreshed() = runBlocking {
        api.jobResponses = listOf(
            json("""{"job_id":42,"status":"pending"}"""),
            json("""{"job_id":42,"status":"pending"}"""),
            json("""{"job_id":42,"status":"done","distance":123.45}"""),
        )
        val id = queueVisit()

        val result = worker().doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        with(visit(id)) {
            assertEquals(VisitStatus.DONE, status)
            assertEquals(42L, jobId)
            assertEquals(123.45, distance!!, 1e-9)
        }
        // Never assumes the distance is in the visit response: it polled get_job_status until done.
        assertEquals(listOf("visit_landmark", "get_job_status", "get_job_status", "get_job_status", "get_landmarks"), api.actions.toList())
        assertEquals(12.5, landmarks.activeLandmarks.first().single().score!!, 0.0)
    }

    @Test
    fun offline_keepsVisitQueued_andAsksWorkManagerToRetry() = runBlocking {
        val id = queueVisit()
        server.shutdown() // connection refused == no internet

        val result = worker().doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(VisitStatus.QUEUED, visit(id).status)
        assertEquals(0, visit(id).attempts) // lost connectivity never counts as a failed attempt
    }

    @Test
    fun serverError_isRetriedWithBackoff_andCounted() = runBlocking {
        api.visitResponse = { json("""{"error":"db_down"}""", 503) }
        val id = queueVisit()

        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        assertEquals(VisitStatus.QUEUED, visit(id).status)
        assertEquals(1, visit(id).attempts)
    }

    @Test
    fun invalidKey_failsTheVisitPermanently() = runBlocking {
        api.visitResponse = { json("""{"error":"invalid_or_expired_key"}""", 403) }
        val id = queueVisit()

        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(VisitStatus.FAILED, visit(id).status)
        assertTrue(visit(id).error!!.contains("invalid or expired"))
    }

    @Test
    fun failedJob_andUnknownJob_areReportedAsFailures() = runBlocking {
        api.jobResponses = listOf(json("""{"job_id":42,"status":"failed","error":"landmark not found"}"""))
        val failed = queueVisit()
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(VisitStatus.FAILED, visit(failed).status)
        assertTrue(visit(failed).error!!.contains("landmark not found"))

        api.jobResponses = listOf(json("""{"error":"job_not_found"}""", 404))
        val unknown = queueVisit()
        worker().doWork()
        assertEquals(VisitStatus.FAILED, visit(unknown).status)
        assertTrue(visit(unknown).error!!.contains("no record"))
    }

    @Test
    fun jobStillPendingAfterThePollingBudget_staysPending_andRetriesLater() = runBlocking {
        api.jobResponses = listOf(json("""{"job_id":42,"status":"pending"}"""))
        val id = queueVisit()

        assertEquals(ListenableWorker.Result.retry(), worker(maxPollRounds = 3).doWork())
        assertEquals(VisitStatus.PENDING, visit(id).status)

        // Next run (e.g. after backoff or an app restart) resumes polling the same job.
        api.jobResponses = listOf(json("""{"job_id":42,"status":"done","distance":5.5}"""))
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(VisitStatus.DONE, visit(id).status)
        assertEquals(1, api.actions.count { it == "visit_landmark" }) // the visit was not sent twice
    }
}
