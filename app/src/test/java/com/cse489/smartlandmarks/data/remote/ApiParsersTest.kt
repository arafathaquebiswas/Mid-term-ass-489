package com.cse489.smartlandmarks.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiParsersTest {

    private fun parse(json: String) = ApiParsers.parse(json)!!

    @Test
    fun `parses landmarks in the shape the live server sends (ints for score and avg_distance)`() {
        val list = ApiParsers.parseLandmarkList(
            parse(
                """[{"id":1,"title":"Cox's Bazar Sea Beach","lat":21.4272,"lon":92.0058,
                    "image":"uploads\/1796202261_3967.jpg","is_active":1,"visit_count":0,"avg_distance":0,"score":0}]""",
            ),
        )!!
        assertEquals(1, list.size)
        with(list.single()) {
            assertEquals(1, id)
            assertEquals("Cox's Bazar Sea Beach", title)
            assertEquals(21.4272, lat!!, 1e-9)
            assertEquals(92.0058, lon!!, 1e-9)
            assertEquals("uploads/1796202261_3967.jpg", image)
            assertTrue(isActive)
            assertEquals(0, visitCount)
            assertEquals(0.0, avgDistance!!, 0.0)
            assertEquals(0.0, score!!, 0.0)
        }
    }

    @Test
    fun `accepts numbers sent as strings and tolerates nulls and missing fields`() {
        val item = ApiParsers.parseLandmarkList(
            parse("""[{"id":"7","title":null,"lat":"23.75","lon":"90.39","image":"","score":"27.8","visit_count":"4","avg_distance":null}]"""),
        )!!.single()
        assertEquals(7, item.id)
        assertEquals("Untitled landmark #7", item.title)
        assertEquals(23.75, item.lat!!, 1e-9)
        assertNull(item.image)
        assertEquals(27.8, item.score!!, 1e-9)
        assertEquals(4, item.visitCount)
        assertNull(item.avgDistance)
        assertTrue(item.isActive)
    }

    @Test
    fun `missing score and visit count stay unknown instead of becoming zero`() {
        val item = ApiParsers.parseLandmarkList(parse("""[{"id":5,"title":"No stats"}]"""))!!.single()
        assertEquals(null, item.score)
        assertEquals(null, item.visitCount)
        assertEquals(null, item.avgDistance)
    }

    @Test
    fun `drops rows without a usable id and blanks invalid coordinates instead of crashing`() {
        val list = ApiParsers.parseLandmarkList(
            parse(
                """[{"title":"no id"},{"id":"abc"},{"id":2.5},"garbage",
                    {"id":3,"title":"Bad coords","lat":"north","lon":200},{"id":4,"title":"Half","lat":23.1}]""",
            ),
        )!!
        assertEquals(listOf(3, 4), list.map { it.id })
        assertTrue(list.all { it.lat == null && it.lon == null })
    }

    @Test
    fun `reads is_active flags in every common encoding`() {
        val list = ApiParsers.parseLandmarkList(
            parse("""[{"id":1,"is_active":0},{"id":2,"is_active":"0"},{"id":3,"is_active":false},{"id":4,"is_active":"1"}]"""),
        )!!
        assertEquals(listOf(false, false, false, true), list.map { it.isActive })
    }

    @Test
    fun `returns null for non-list roots but accepts a wrapped list`() {
        assertNull(ApiParsers.parseLandmarkList(parse("""{"error":"invalid_or_expired_key"}""")))
        assertEquals(1, ApiParsers.parseLandmarkList(parse("""{"data":[{"id":1}]}"""))!!.size)
        assertNull(ApiParsers.parse("<html>Fatal error</html>"))
        assertNull(ApiParsers.parse(""))
    }

    @Test
    fun `parses every job status shape`() {
        assertEquals(JobStatus.Pending, ApiParsers.parseJobStatus(parse("""{"job_id":42,"status":"pending"}""")))
        assertEquals(JobStatus.Done(123.45), ApiParsers.parseJobStatus(parse("""{"job_id":42,"status":"done","distance":123.45}""")))
        assertEquals(JobStatus.Done(9.5), ApiParsers.parseJobStatus(parse("""{"job_id":42,"status":"done","distance":"9.5"}""")))
        assertEquals(
            JobStatus.Failed("landmark not found"),
            ApiParsers.parseJobStatus(parse("""{"job_id":42,"status":"failed","error":"landmark not found"}""")),
        )
        assertEquals(JobStatus.Pending, ApiParsers.parseJobStatus(parse("""{"job_id":42,"status":"processing"}""")))
        assertNull(ApiParsers.parseJobStatus(parse("""{"job_id":42}""")))
    }

    @Test
    fun `parses job id, created id (a string) and error codes`() {
        assertEquals(42L, ApiParsers.parseJobId(parse("""{"job_id":42,"status":"pending"}""")))
        assertEquals(42L, ApiParsers.parseJobId(parse("""{"job_id":"42"}""")))
        assertEquals(CreatedLandmark(11), ApiParsers.parseCreated(parse("""{"id":"11"}""")))
        assertNull(ApiParsers.parseCreated(parse("""{"error":"missing_fields"}""")))
        assertEquals("job_not_found", ApiParsers.errorCode(parse("""{"error":"job_not_found"}""")))
        assertTrue(ApiParsers.isAcknowledged(parse("""{"status":"deleted"}""")))
        assertFalse(ApiParsers.isAcknowledged(parse("""{"error":"x"}""")))
    }
}
