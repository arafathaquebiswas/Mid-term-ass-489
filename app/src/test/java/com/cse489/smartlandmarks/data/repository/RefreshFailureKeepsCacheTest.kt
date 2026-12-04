package com.cse489.smartlandmarks.data.repository

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cse489.smartlandmarks.data.local.AppDatabase
import com.cse489.smartlandmarks.data.remote.ApiError
import com.cse489.smartlandmarks.data.remote.ApiResult
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.remote.NetworkModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * Requirement 8/9: a failed refresh — server error, firewall page, rejected key, garbage, timeout or
 * an unreachable server — must neither crash nor erase the landmarks already cached.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class RefreshFailureKeepsCacheTest {

    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var repository: LandmarkRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
        val client = NetworkModule.createApiClient({ "KEY" }, enableLogging = false).newBuilder()
            .readTimeout(500, TimeUnit.MILLISECONDS) // so the timeout case finishes quickly
            .build()
        val remote = LandmarkRemoteDataSource(NetworkModule.createApi(server.url("/").toString(), client))
        repository = LandmarkRepository(remote, db.landmarkDao(), server.url("/").toString())
    }

    @After
    fun tearDown() {
        db.close()
        runCatching { server.shutdown() }
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun cachedIds() = runBlocking { repository.activeLandmarks.first().map { it.id } }

    @Test
    fun everyKindOfFailureKeepsThePreviouslyCachedLandmarks() = runBlocking {
        server.enqueue(json("""[{"id":1,"title":"A","lat":23.0,"lon":90.0,"score":8},{"id":2,"title":"B","lat":22.0,"lon":91.0,"score":0}]"""))
        assertEquals(ApiResult.Success(2), repository.refresh())
        assertEquals(listOf(1, 2), cachedIds())

        val failures = listOf(
            "server error 503" to MockResponse().setResponseCode(503).setBody("busy"),
            "firewall HTML 403" to MockResponse().setResponseCode(403).setBody("<html><h1>403 Forbidden</h1>nginx</html>"),
            "rejected key" to json("""{"error":"invalid_or_expired_key"}""", 403),
            "malformed reply" to MockResponse().setBody("<html>PHP warning</html>"),
            "timeout" to json("[]").setHeadersDelay(3, TimeUnit.SECONDS),
        )
        for ((name, response) in failures) {
            server.enqueue(response)
            val result = repository.refresh()
            assertTrue("$name must fail, got $result", result is ApiResult.Failure)
            assertEquals("$name must not erase the cache", listOf(1, 2), cachedIds())
        }

        server.shutdown() // server unreachable (connection refused)
        val unreachable = repository.refresh()
        assertTrue("unreachable → Network error, got $unreachable", (unreachable as ApiResult.Failure).error is ApiError.Network)
        assertEquals("unreachable server must not erase the cache", listOf(1, 2), cachedIds())
    }
}
