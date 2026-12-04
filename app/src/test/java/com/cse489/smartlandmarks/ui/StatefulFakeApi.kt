package com.cse489.smartlandmarks.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** In-test stand-in for api.php with server-side state (soft delete, async jobs, uploads). */
class StatefulFakeApi(private val validKey: String) : Dispatcher() {

    data class Call(val method: String, val action: String, val contentType: String, val body: String, val query: String)

    private data class Row(val id: Int, val title: String, var lat: Double, var lon: Double, var score: Double, val visits: Int, var active: Boolean = true)

    val calls = CopyOnWriteArrayList<Call>()

    /** When true, every visit job resolves as "failed" (server could not process it). */
    @Volatile var failJobs = false

    /** Simulates someone else soft-deleting a landmark on the server. */
    fun deactivate(id: Int) {
        rows.first { it.id == id }.active = false
    }

    /** Simulates a score change on the server (for example after other people's visits). */
    @Synchronized
    fun setScore(id: Int, score: Double) {
        rows.first { it.id == id }.score = score
    }

    /** Puts a landmark at exactly the same coordinates as another one. */
    @Synchronized
    fun moveTo(id: Int, lat: Double, lon: Double) {
        rows.first { it.id == id }.apply { this.lat = lat; this.lon = lon }
    }
    private val rows = CopyOnWriteArrayList(
        listOf(
            Row(1, "Cox's Bazar Sea Beach", 21.4272, 92.0058, 67.5, 3),
            Row(2, "Sundarbans Mangrove Forest", 21.9497, 89.1833, 0.0, 0),
            Row(3, "Saint Martin's Island", 20.6229, 92.322, 12.44, 1),
            Row(4, "Jaflong", 25.1644, 92.0175, 128.37, 5),
            Row(5, "Sajek Valley", 23.381, 92.2936, 27.69, 2),
            Row(6, "Ahsan Manzil", 23.7086, 90.4066, 117.09, 2),
            Row(7, "National Parliament House", 23.7625, 90.3782, 48.46, 1),
            Row(8, "Ratargul Swamp Forest", 25.0672, 91.9539, 0.0, 0),
            Row(9, "Kuakata Sea Beach", 21.8167, 90.1194, 53.33, 4),
        ),
    )
    private val nextJob = AtomicInteger(41)
    private val jobPolls = HashMap<Int, Int>()
    private val image: ByteArray by lazy { solidJpeg() }

    @Synchronized
    override fun dispatch(request: RecordedRequest): MockResponse {
        val url = request.requestUrl!!
        if (url.encodedPath.startsWith("/uploads/")) {
            return MockResponse().setHeader("Content-Type", "image/jpeg").setBody(Buffer().write(image))
        }
        val action = url.queryParameter("action").orEmpty()
        val body = request.body.clone().readUtf8()
        calls += Call(request.method!!, action, request.getHeader("Content-Type").orEmpty(), body.take(4000), url.query.orEmpty())
        if (url.queryParameter("key") != validKey) return json("""{"error":"invalid_or_expired_key"}""", 403)
        return when (action) {
            "get_landmarks" -> json(
                rows.filter { it.active }.joinToString(",", "[", "]") {
                    """{"id":${it.id},"title":"${it.title}","lat":${it.lat},"lon":${it.lon},"image":"uploads/${it.id}.jpg",""" +
                        """"is_active":1,"visit_count":${it.visits},"avg_distance":0,"score":${it.score}}"""
                },
            )
            "visit_landmark" -> json("""{"job_id":${nextJob.incrementAndGet()},"status":"pending"}""")
            "get_job_status" -> {
                val id = url.queryParameter("job_id")!!.toInt()
                val polls = (jobPolls[id] ?: 0) + 1
                jobPolls[id] = polls
                when {
                    polls < 2 -> json("""{"job_id":$id,"status":"pending"}""")
                    failJobs -> json("""{"job_id":$id,"status":"failed","error":"landmark not found"}""")
                    else -> json("""{"job_id":$id,"status":"done","distance":812.35}""")
                }
            }
            "create_landmark" -> {
                val id = rows.maxOf { it.id } + 1
                rows += Row(id, "Test Landmark", 23.75, 90.39, 0.0, 0)
                json("""{"id":"$id"}""")
            }
            "delete_landmark", "restore_landmark" -> {
                val id = body.substringAfter("id=").toInt()
                rows.first { it.id == id }.active = action == "restore_landmark"
                json(if (action == "delete_landmark") """{"status":"deleted"}""" else """{"status":"restored"}""")
            }
            else -> json("""{"error":"unknown_action"}""", 400)
        }
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun solidJpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(46, 125, 107))
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }
}
