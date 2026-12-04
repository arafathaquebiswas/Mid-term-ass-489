package com.cse489.smartlandmarks.data.remote

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

object NetworkModule {

    private val KEY_PARAM = Regex("""([?&]key=)[^&\s]*""")

    /** Never let the student key reach logcat. */
    fun redactKey(line: String): String = KEY_PARAM.replace(line, "$1<redacted>")

    fun createApiClient(keyProvider: () -> String, enableLogging: Boolean): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(ApiKeyInterceptor(keyProvider))
            .apply {
                if (enableLogging) {
                    val logger = HttpLoggingInterceptor { message -> Log.d("LandmarkApi", redactKey(message)) }
                    logger.level = HttpLoggingInterceptor.Level.BASIC
                    addInterceptor(logger)
                }
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

    fun createApi(baseUrl: String, client: OkHttpClient): LandmarkApi =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .build()
            .create(LandmarkApi::class.java)
}
