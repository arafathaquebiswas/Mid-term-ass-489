package com.cse489.smartlandmarks.data.remote

import com.cse489.smartlandmarks.domain.Formatters
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Talks to the faculty API and turns every outcome into an [ApiResult]. Never throws
 * (except cancellation), so callers — UI and background workers — can handle failures uniformly.
 */
class LandmarkRemoteDataSource(
    private val api: LandmarkApi,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun fetchLandmarks(): ApiResult<List<RemoteLandmark>> =
        execute({ api.getLandmarks() }) { ApiParsers.parseLandmarkList(it) }

    suspend fun submitVisit(landmarkId: Int, userLat: Double, userLon: Double): ApiResult<Long> {
        val payload = buildJsonObject {
            put("landmark_id", landmarkId)
            put("user_lat", userLat)
            put("user_lon", userLon)
        }
        val body = payload.toString().toRequestBody(JSON)
        return execute({ api.visitLandmark(body) }) { ApiParsers.parseJobId(it) }
    }

    suspend fun jobStatus(jobId: Long): ApiResult<JobStatus> =
        execute({ api.getJobStatus(jobId) }) { ApiParsers.parseJobStatus(it) }

    suspend fun createLandmark(
        title: String,
        lat: Double,
        lon: Double,
        image: File?,
        imageMimeType: String = "image/jpeg",
    ): ApiResult<CreatedLandmark> {
        val imagePart = image?.let {
            MultipartBody.Part.createFormData("image", it.name, it.asRequestBody(imageMimeType.toMediaType()))
        }
        // Plain form fields (Content-Disposition only), exactly like a browser or curl sends them.
        return execute({
            api.createLandmark(
                title = MultipartBody.Part.createFormData("title", title),
                lat = MultipartBody.Part.createFormData("lat", Formatters.coordinate(lat)),
                lon = MultipartBody.Part.createFormData("lon", Formatters.coordinate(lon)),
                image = imagePart,
            )
        }) { ApiParsers.parseCreated(it) }
    }

    suspend fun deleteLandmark(id: Int): ApiResult<Unit> =
        execute({ api.deleteLandmark(id) }) { root -> Unit.takeIf { ApiParsers.isAcknowledged(root) } }

    suspend fun restoreLandmark(id: Int): ApiResult<Unit> =
        execute({ api.restoreLandmark(id) }) { root -> Unit.takeIf { ApiParsers.isAcknowledged(root) } }

    private suspend fun <T : Any> execute(
        call: suspend () -> Response<ResponseBody>,
        parse: (JsonElement) -> T?,
    ): ApiResult<T> = withContext(ioDispatcher) {
        val response = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return@withContext ApiResult.Failure(ApiError.Network(e.message))
        } catch (e: Exception) {
            return@withContext ApiResult.Failure(ApiError.Unexpected(e.message ?: e.javaClass.simpleName))
        }

        val text = try {
            (if (response.isSuccessful) response.body() else response.errorBody())?.use { it.string() }
        } catch (e: IOException) {
            return@withContext ApiResult.Failure(ApiError.Network(e.message))
        }
        val root = ApiParsers.parse(text)
        val serverError = ApiParsers.errorCode(root)
        val code = response.code()

        val httpError: ApiError? = when {
            // Only the documented JSON reply means a bad key. Any other 403 (e.g. the server's
            // firewall answering with an HTML page) is reported as a refusal, not blamed on the key.
            code == 403 && serverError == "invalid_or_expired_key" -> ApiError.InvalidKey
            code == 403 -> ApiError.Forbidden(serverError)
            code == 404 -> ApiError.NotFound(serverError)
            code in 500..599 -> ApiError.Server(code, serverError)
            code in 400..499 -> ApiError.BadRequest(serverError ?: "HTTP $code")
            !response.isSuccessful -> ApiError.Unexpected("HTTP $code")
            else -> null
        }
        if (httpError != null) return@withContext ApiResult.Failure(httpError)

        val parsed = root?.let(parse)
        when {
            parsed != null -> ApiResult.Success(parsed)
            // Some PHP errors arrive with HTTP 200 and an {"error": "..."} body.
            serverError == "invalid_or_expired_key" -> ApiResult.Failure(ApiError.InvalidKey)
            serverError != null && serverError.endsWith("not_found") -> ApiResult.Failure(ApiError.NotFound(serverError))
            serverError != null -> ApiResult.Failure(ApiError.BadRequest(serverError))
            root == null -> ApiResult.Failure(ApiError.Unexpected("response was not JSON"))
            else -> ApiResult.Failure(ApiError.Unexpected("unrecognised JSON"))
        }
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
