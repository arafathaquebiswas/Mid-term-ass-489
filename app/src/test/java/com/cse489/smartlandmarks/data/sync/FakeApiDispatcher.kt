package com.cse489.smartlandmarks.data.sync

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList

/** Routes MockWebServer requests by the API's `action` parameter, like api.php does. */
class FakeApiDispatcher : Dispatcher() {

    val actions = CopyOnWriteArrayList<String>()

    var visitResponse: () -> MockResponse = { json("""{"job_id":42,"status":"pending"}""") }

    /** Responses returned for successive get_job_status calls; the last one repeats. */
    var jobResponses: List<MockResponse> = listOf(json("""{"job_id":42,"status":"done","distance":123.45}"""))
    private var jobCalls = 0

    var landmarksResponse: () -> MockResponse = {
        json("""[{"id":1,"title":"Ahsan Manzil","lat":23.7086,"lon":90.4066,"score":12.5,"visit_count":1,"avg_distance":123.45}]""")
    }

    override fun dispatch(request: RecordedRequest): MockResponse {
        val action = request.requestUrl?.queryParameter("action").orEmpty()
        actions += action
        return when (action) {
            "visit_landmark" -> visitResponse()
            "get_job_status" -> jobResponses[minOf(jobCalls++, jobResponses.lastIndex)]
            "get_landmarks" -> landmarksResponse()
            else -> json("""{"error":"unknown_action"}""", 400)
        }
    }

    companion object {
        fun json(body: String, code: Int = 200): MockResponse =
            MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    }
}
