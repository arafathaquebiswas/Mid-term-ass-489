package com.cse489.smartlandmarks.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Locale

class LandmarkRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var remote: LandmarkRemoteDataSource
    private var key = "TESTKEY"

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val client = NetworkModule.createApiClient({ key }, enableLogging = false)
        remote = LandmarkRemoteDataSource(NetworkModule.createApi(server.url("/cse489/exm3/").toString(), client))
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `get_landmarks is a GET to api_php with action and key on the query string`() = runTest {
        server.enqueue(json("""[{"id":1,"title":"A","lat":23.0,"lon":90.0,"score":5}]"""))
        val result = remote.fetchLandmarks()
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/cse489/exm3/api.php", request.requestUrl!!.encodedPath)
        assertEquals("get_landmarks", request.requestUrl!!.queryParameter("action"))
        assertEquals("TESTKEY", request.requestUrl!!.queryParameter("key"))
        assertEquals(1, (result as ApiResult.Success).value.size)
    }

    @Test
    fun `HTTP 403 maps to InvalidKey`() = runTest {
        server.enqueue(json("""{"error":"invalid_or_expired_key"}""", 403))
        assertEquals(ApiResult.Failure(ApiError.InvalidKey), remote.fetchLandmarks())
    }

    @Test
    fun `a 403 for another reason is not blamed on the key`() = runTest {
        server.enqueue(json("""{"error":"create_not_allowed"}""", 403))
        server.enqueue(json("", 403))
        assertEquals(ApiResult.Failure(ApiError.Forbidden("create_not_allowed")), remote.createLandmark("t", 1.0, 2.0, null))
        // A 403 that is not the documented JSON (e.g. nginx's HTML page) is not blamed on the key.
        assertEquals(ApiResult.Failure(ApiError.Forbidden(null)), remote.fetchLandmarks())
    }

    @Test
    fun `an error body with HTTP 200 is still reported as an error`() = runTest {
        server.enqueue(json("""{"error":"invalid_or_expired_key"}"""))
        assertEquals(ApiResult.Failure(ApiError.InvalidKey), remote.fetchLandmarks())
    }

    @Test
    fun `visit_landmark posts a JSON body and returns the job id`() = runTest {
        server.enqueue(json("""{"job_id":42,"status":"pending"}"""))
        val result = remote.submitVisit(landmarkId = 3, userLat = 23.7, userLon = 90.4)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("visit_landmark", request.requestUrl!!.queryParameter("action"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = ApiParsers.parse(request.body.readUtf8())!!
        assertEquals(3, (body as kotlinx.serialization.json.JsonObject)["landmark_id"].asIntOrNull())
        assertEquals(23.7, body["user_lat"].asDoubleOrNull()!!, 1e-9)
        assertEquals(90.4, body["user_lon"].asDoubleOrNull()!!, 1e-9)
        assertEquals(ApiResult.Success(42L), result)
    }

    @Test
    fun `get_job_status sends job_id and maps 404 job_not_found`() = runTest {
        server.enqueue(json("""{"job_id":42,"status":"done","distance":123.45}"""))
        server.enqueue(json("""{"error":"job_not_found"}""", 404))
        assertEquals(ApiResult.Success(JobStatus.Done(123.45)), remote.jobStatus(42))
        assertEquals("42", server.takeRequest().requestUrl!!.queryParameter("job_id"))
        assertEquals(ApiResult.Failure(ApiError.NotFound("job_not_found")), remote.jobStatus(999))
    }

    @Test
    fun `create_landmark is multipart form-data with title, lat, lon and image parts`() = runTest {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY) // decimal comma locale must not leak into the request
        try {
            server.enqueue(json("""{"id":"11"}"""))
            val image = File.createTempFile("landmark", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val result = remote.createLandmark("Test Landmark", 23.75, 90.39, image)
            val request = server.takeRequest()
            val contentType = request.getHeader("Content-Type")!!
            val body = request.body.readUtf8()
            assertEquals("POST", request.method)
            assertEquals("create_landmark", request.requestUrl!!.queryParameter("action"))
            assertTrue(contentType, contentType.startsWith("multipart/form-data"))
            assertTrue(body.contains("name=\"title\""))
            assertTrue(body.contains("Test Landmark"))
            assertTrue(body.contains("name=\"lat\""))
            assertTrue(body, body.contains("23.750000"))
            assertTrue(body.contains("90.390000"))
            assertTrue(body.contains("name=\"image\"; filename=\"${image.name}\""))
            // Firewall-safe shape (the faculty server's nginx rejects parts with this header):
            assertFalse(body, body.contains("Content-Transfer-Encoding"))
            assertFalse("text fields carry no content type", body.contains("text/plain"))
            assertTrue(body.contains("Content-Type: image/jpeg"))
            assertEquals(ApiResult.Success(CreatedLandmark(11)), result)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `delete and restore are form-urlencoded with the id`() = runTest {
        server.enqueue(json("""{"status":"deleted"}"""))
        server.enqueue(json("""{"status":"restored"}"""))
        assertEquals(ApiResult.Success(Unit), remote.deleteLandmark(5))
        val delete = server.takeRequest()
        assertEquals("delete_landmark", delete.requestUrl!!.queryParameter("action"))
        assertTrue(delete.getHeader("Content-Type")!!.startsWith("application/x-www-form-urlencoded"))
        assertEquals("id=5", delete.body.readUtf8())
        assertEquals(ApiResult.Success(Unit), remote.restoreLandmark(5))
        assertEquals("restore_landmark", server.takeRequest().requestUrl!!.queryParameter("action"))
    }

    @Test
    fun `server errors, garbage and lost connections become typed failures`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
        server.enqueue(MockResponse().setBody("<html>PHP warning</html>"))
        assertEquals(ApiResult.Failure(ApiError.Server(500, null)), remote.fetchLandmarks())
        val garbage = remote.fetchLandmarks()
        assertTrue(garbage.toString(), (garbage as ApiResult.Failure).error is ApiError.Unexpected)

        server.shutdown() // connection refused == offline
        val offline = remote.fetchLandmarks()
        assertTrue(offline.toString(), (offline as ApiResult.Failure).error is ApiError.Network)
    }

    @Test
    fun `the current key is read for every request`() = runTest {
        server.enqueue(json("[]"))
        server.enqueue(json("[]"))
        remote.fetchLandmarks()
        key = "OTHER"
        remote.fetchLandmarks()
        assertEquals("TESTKEY", server.takeRequest().requestUrl!!.queryParameter("key"))
        assertEquals("OTHER", server.takeRequest().requestUrl!!.queryParameter("key"))
    }

    @Test
    fun `the key is redacted from log lines`() {
        assertEquals(
            "--> GET https://x/api.php?action=get_landmarks&key=<redacted>",
            NetworkModule.redactKey("--> GET https://x/api.php?action=get_landmarks&key=SECRET123"),
        )
    }
}
