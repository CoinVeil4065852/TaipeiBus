package com.example.taipeibus.data

import com.example.taipeibus.platform.HttpByteResponse
import com.example.taipeibus.platform.PlatformHttpClient
import com.example.taipeibus.platform.WebIoBridge
import com.example.taipeibus.platform.toByteArray
import kotlinx.coroutines.await

class WebPlatformHttpClient(
    baseUrl: String,
) : PlatformHttpClient {

    private val normalizedBaseUrl = baseUrl.trimEnd('/')

    override suspend fun getBytes(
        path: String,
        ifNoneMatch: String?,
        queryParams: Map<String, String>,
    ): HttpByteResponse {
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        val url = buildString {
            append(normalizedBaseUrl)
            append(normalizedPath)
            if (queryParams.isNotEmpty()) {
                append('?')
                var first = true
                for ((k, v) in queryParams) {
                    if (!first) append('&')
                    first = false
                    append(WebIoBridge.encodeUrlComponent(k))
                    append('=')
                    append(WebIoBridge.encodeUrlComponent(v))
                }
            }
        }
        val response = WebIoBridge.httpGetBytes(url, ifNoneMatch.orEmpty()).await<com.example.taipeibus.platform.JsHttpResponse>()
        val etag = response.etag.takeIf { it.isNotBlank() }
        val bytes = response.bytes?.toByteArray()
        return HttpByteResponse(
            code = response.code,
            etag = etag,
            body = bytes,
        )
    }
}
