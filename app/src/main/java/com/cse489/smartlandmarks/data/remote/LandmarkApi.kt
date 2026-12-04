package com.cse489.smartlandmarks.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * The faculty API is a single script (api.php) routed by the `action` query parameter.
 * The `key` parameter is added to every request by [ApiKeyInterceptor].
 * Bodies are returned raw so [LandmarkRemoteDataSource] can parse them leniently.
 */
interface LandmarkApi {

    @GET("api.php?action=get_landmarks")
    suspend fun getLandmarks(): Response<ResponseBody>

    /** JSON body {"landmark_id":1,"user_lat":23.7,"user_lon":90.4}; answers with a job to poll. */
    @POST("api.php?action=visit_landmark")
    suspend fun visitLandmark(@Body body: RequestBody): Response<ResponseBody>

    @GET("api.php?action=get_job_status")
    suspend fun getJobStatus(@Query("job_id") jobId: Long): Response<ResponseBody>

    /**
     * Must be multipart/form-data: the server reads the image from PHP's $_FILES.
     * Every field is a ready-made [MultipartBody.Part]: Retrofit's `@Part("name") RequestBody` form
     * adds a `Content-Transfer-Encoding: binary` header to each part, which the faculty server's
     * nginx firewall rejects with an HTML 403 (verified 3 Dec 2026).
     */
    @Multipart
    @POST("api.php?action=create_landmark")
    suspend fun createLandmark(
        @Part title: MultipartBody.Part,
        @Part lat: MultipartBody.Part,
        @Part lon: MultipartBody.Part,
        @Part image: MultipartBody.Part?,
    ): Response<ResponseBody>

    /** Soft delete; application/x-www-form-urlencoded body `id=<int>`. */
    @FormUrlEncoded
    @POST("api.php?action=delete_landmark")
    suspend fun deleteLandmark(@Field("id") id: Int): Response<ResponseBody>

    @FormUrlEncoded
    @POST("api.php?action=restore_landmark")
    suspend fun restoreLandmark(@Field("id") id: Int): Response<ResponseBody>
}
