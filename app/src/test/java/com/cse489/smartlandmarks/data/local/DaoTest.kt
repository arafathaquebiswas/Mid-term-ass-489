package com.cse489.smartlandmarks.data.local

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class DaoTest {

    private lateinit var db: AppDatabase
    private val landmarks get() = db.landmarkDao()
    private val visits get() = db.visitDao()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private fun entity(id: Int, score: Double = 1.0, title: String = "L$id") =
        LandmarkEntity(id, title, 23.0, 90.0, null, score, 0, null, isActive = true, deletedAt = null, fetchedAt = 0)

    @Test
    fun replaceActive_mirrorsServerList_andKeepsLocallyDeletedRows() = runBlocking {
        landmarks.replaceActive(listOf(entity(1), entity(2), entity(3)))
        landmarks.markDeleted(2, deletedAt = 100)

        // Server now returns 1 (updated score) and 4; 3 vanished; 2 is soft-deleted so not returned.
        landmarks.replaceActive(listOf(entity(1, score = 9.0), entity(4)))

        assertEquals(listOf(1, 4), landmarks.observeActive().first().map { it.id })
        assertEquals(9.0, landmarks.getById(1)!!.score!!, 0.0)
        assertNull(landmarks.getById(3))
        assertEquals(listOf(2), landmarks.observeDeleted().first().map { it.id })
    }

    @Test
    fun deletedLandmarksDisappearFromActiveList_andComeBackWhenRestored() = runBlocking {
        landmarks.replaceActive(listOf(entity(1), entity(2)))
        landmarks.markDeleted(1, deletedAt = 5)
        assertEquals(listOf(2), landmarks.observeActive().first().map { it.id })
        assertNull(landmarks.observeById(1).first()?.takeIf { it.isActive })

        landmarks.markRestored(1)
        assertEquals(listOf(1, 2), landmarks.observeActive().first().map { it.id })
    }

    @Test
    fun restoredElsewhere_isReactivatedByTheNextRefresh() = runBlocking {
        landmarks.replaceActive(listOf(entity(1)))
        landmarks.markDeleted(1, deletedAt = 5)
        landmarks.replaceActive(listOf(entity(1)))
        assertEquals(listOf(1), landmarks.observeActive().first().map { it.id })
        assertEquals(emptyList<Int>(), landmarks.observeDeleted().first().map { it.id })
    }

    @Test
    fun emptyServerList_clearsActiveRows() = runBlocking {
        landmarks.replaceActive(listOf(entity(1)))
        landmarks.replaceActive(emptyList())
        assertEquals(0, landmarks.observeActive().first().size)
    }

    @Test
    fun visitQueue_statusTransitions_history_andRequeue() = runBlocking {
        val a = visits.insert(VisitEntity(landmarkId = 1, landmarkTitle = "A", userLat = 1.0, userLon = 2.0, createdAt = 10, status = VisitStatus.QUEUED))
        val b = visits.insert(VisitEntity(landmarkId = 2, landmarkTitle = "B", userLat = 1.0, userLon = 2.0, createdAt = 20, status = VisitStatus.QUEUED))
        assertEquals(2, visits.outstandingCount())

        visits.markPending(a, jobId = 42, now = 11)
        visits.markDone(a, distance = 123.45, now = 12)
        visits.markFailed(b, "boom", now = 21)

        assertEquals(0, visits.outstandingCount())
        assertEquals(listOf(b, a), visits.observeRecent().first().map { it.localId }) // newest first
        with(visits.getById(a)!!) {
            assertEquals(VisitStatus.DONE, status)
            assertEquals(42L, jobId)
            assertEquals(123.45, distance!!, 0.0)
        }

        assertEquals(0, visits.requeue(a, now = 30)) // DONE visits can't be re-queued
        assertEquals(1, visits.requeue(b, now = 30))
        assertEquals(VisitStatus.QUEUED, visits.getById(b)!!.status)
        assertEquals(listOf(b), visits.withStatus(VisitStatus.QUEUED).map { it.localId })

        visits.clearFinished()
        assertEquals(listOf(b), visits.observeRecent().first().map { it.localId })
    }
}
