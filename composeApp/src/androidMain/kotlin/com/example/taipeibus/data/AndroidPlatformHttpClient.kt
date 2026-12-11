package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.platform.HttpByteResponse
import com.example.taipeibus.platform.PlatformHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

class AndroidPlatformHttpClient(
    context: Context,
    baseUrl: String,
    private val apiKey: String,
) : PlatformHttpClient {

    private val client = NetworkClient.getClient(context.applicationContext)
    private val normalizedBaseUrl = baseUrl.trimEnd('/')

    override suspend fun getBytes(
        path: String,
        ifNoneMatch: String?,
        queryParams: Map<String, String>,
    ): HttpByteResponse {
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        val urlBuilder = "$normalizedBaseUrl$normalizedPath".toHttpUrl().newBuilder()
        for ((k, v) in queryParams) {
            urlBuilder.addQueryParameter(k, v)
        }
        val reqBuilder = Request.Builder().url(urlBuilder.build())
        if (apiKey.isNotBlank()) {
            reqBuilder.header("X-Api-Key", apiKey)
        }
        if (!ifNoneMatch.isNullOrBlank()) {
            reqBuilder.header("If-None-Match", ifNoneMatch)
        }
        client.newCall(reqBuilder.build()).execute().use { response ->
            return HttpByteResponse(
                code = response.code,
                etag = response.header("ETag"),
                body = if (response.isSuccessful) response.body.bytes() else null,
            )
        }
    }
}
