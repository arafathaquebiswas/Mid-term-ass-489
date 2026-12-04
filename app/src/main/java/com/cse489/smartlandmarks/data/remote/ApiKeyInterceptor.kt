package com.cse489.smartlandmarks.data.remote

import okhttp3.Interceptor
import okhttp3.Response

/** Adds the student key (`key` query parameter) to every API request. */
class ApiKeyInterceptor(private val keyProvider: () -> String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.newBuilder()
            .setQueryParameter("key", keyProvider().trim())
            .build()
        return chain.proceed(request.newBuilder().url(url).build())
    }
}
