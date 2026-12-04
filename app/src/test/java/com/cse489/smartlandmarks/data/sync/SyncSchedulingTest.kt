package com.cse489.smartlandmarks.data.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.cse489.smartlandmarks.data.local.AppDatabase
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.remote.NetworkModule
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.data.repository.VisitRepository
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** End-to-end through real WorkManager: queue offline → constraint met (online) → job drained. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class SyncSchedulingTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var repository: VisitRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { dispatcher = FakeApiDispatcher(); start() }
        val client = NetworkModule.createApiClient({ "TESTKEY" }, enableLogging = false)
        val remote = LandmarkRemoteDataSource(NetworkModule.createApi(server.url("/").toString(), client))
        val landmarks = LandmarkRepository(remote, db.landmarkDao(), server.url("/").toString())
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                VisitSyncWorker(appContext, workerParameters, db.visitDao(), remote, landmarks, pollIntervalMs = 10)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(factory).build(),
        )
        repository = VisitRepository(db.visitDao(), WorkManagerSyncScheduler(context))
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun syncWork(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(VisitSyncWorker.UNIQUE_WORK_NAME).get()

    /** CoroutineWorker runs on its own dispatcher, so wait (bounded) for the run to finish. */
    private fun awaitFinished(timeoutMs: Long = 10_000): WorkInfo {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            ShadowLooper.idleMainLooper()
            val info = syncWork().single()
            if (info.state.isFinished || System.currentTimeMillis() > deadline) return info
            Thread.sleep(25)
        }
    }

    @Test
    fun queuedVisit_waitsForNetwork_thenSyncsWhenConnectivityReturns() = runBlocking {
        val id = repository.queueVisit(1, "Ahsan Manzil", 23.7, 90.4)

        val pending = syncWork().single()
        assertEquals(WorkInfo.State.ENQUEUED, pending.state) // offline: blocked by the constraint
        assertEquals(NetworkType.CONNECTED, pending.constraints.requiredNetworkType)
        assertEquals(VisitStatus.QUEUED, db.visitDao().getById(id)!!.status)

        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(pending.id) // back online

        assertEquals(WorkInfo.State.SUCCEEDED, awaitFinished().state)
        with(db.visitDao().getById(id)!!) {
            assertEquals(VisitStatus.DONE, status)
            assertEquals(123.45, distance!!, 1e-9)
        }
    }

    @Test
    fun syncRequest_usesExponentialBackoff() {
        val request = VisitSyncWorker.buildRequest()
        assertEquals(BackoffPolicy.EXPONENTIAL, request.workSpec.backoffPolicy)
        assertTrue(request.tags.contains(VisitSyncWorker.UNIQUE_WORK_NAME))
    }

    @Test
    fun ensureScheduled_doesNothingWhenQueueIsEmpty() = runBlocking {
        repository.ensureSyncScheduled()
        assertTrue(syncWork().isEmpty())
    }
}
