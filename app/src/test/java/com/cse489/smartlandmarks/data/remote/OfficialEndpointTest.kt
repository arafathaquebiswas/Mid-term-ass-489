package com.cse489.smartlandmarks.data.remote

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cse489.smartlandmarks.AppContainer
import com.cse489.smartlandmarks.BuildConfig
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Proves the shipped configuration sends all six operations to the official faculty API with the
 * configured student key. Requests are captured inside the real OkHttp chain (after the key
 * interceptor) and answered locally, so NOTHING reaches the network and no real data is changed.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class OfficialEndpointTest {

    @Test
    fun theAppIsWiredToTheOfficialServerAndTheConfiguredKey() {
        assertEquals("https://labs.anontech.info/cse489/exm3/", BuildConfig.API_BASE_URL)
        val container = AppContainer(ApplicationProvider.getApplicationContext())
        assertEquals(BuildConfig.API_BASE_URL, container.baseUrl)
        assertEquals(BuildConfig.DEFAULT_API_KEY, container.settings.currentKey())
        container.database.close()
    }

    @Test
    fun allSixOperationsTargetTheOfficialApiPhpWithTheKey() = runBlocking {
        val key = BuildConfig.DEFAULT_API_KEY
        assumeTrue("set CSE489_API_KEY in local.properties to run this check", key.isNotBlank())
        val seen = CopyOnWriteArrayList<Request>()
        val captureInsteadOfNetwork = Interceptor { chain ->
            seen += chain.request()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("captured")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }
        val client = NetworkModule.createApiClient({ key }, enableLogging = false)
            .newBuilder().addInterceptor(captureInsteadOfNetwork).build()
        val remote = LandmarkRemoteDataSource(NetworkModule.createApi(BuildConfig.API_BASE_URL, client))

        remote.fetchLandmarks()
        remote.submitVisit(landmarkId = 1, userLat = 23.7, userLon = 90.4)
        remote.jobStatus(42)
        remote.createLandmark("t", 23.7, 90.4, image = null)
        remote.deleteLandmark(1)
        remote.restoreLandmark(1)

        assertEquals(
            listOf("get_landmarks", "visit_landmark", "get_job_status", "create_landmark", "delete_landmark", "restore_landmark"),
            seen.map { it.url.queryParameter("action") },
        )
        assertEquals(listOf("GET", "POST", "GET", "POST", "POST", "POST"), seen.map { it.method })
        for (request in seen) {
            assertEquals("https", request.url.scheme)
            assertEquals("labs.anontech.info", request.url.host)
            assertEquals("/cse489/exm3/api.php", request.url.encodedPath)
            assertEquals(key, request.url.queryParameter("key"))
        }
    }
}
