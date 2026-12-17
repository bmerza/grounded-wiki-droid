package com.groundedwiki.app.data

import com.groundedwiki.app.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class GroundedWikiApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
) {
    suspend fun ask(baseUrl: String, query: String, limit: Int = 3): AskResponse =
        withContext(Dispatchers.IO) {
            val url = "${AppUrl.normalize(baseUrl)}/api/ask"
            val payload = json.encodeToString(AskRequest.serializer(), AskRequest(query = query, limit = limit))
            val request = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw apiException(response.code, body)
                json.decodeFromString(AskResponse.serializer(), body)
            }
        }

    suspend fun health(baseUrl: String): HealthResponse =
        withContext(Dispatchers.IO) {
            val url = "${AppUrl.normalize(baseUrl)}/api/health"
            val request = Request.Builder().url(url).header("Accept", "application/json").build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw apiException(response.code, body)
                json.decodeFromString(HealthResponse.serializer(), body)
            }
        }

    private fun apiException(code: Int, body: String): IOException {
        val message = runCatching {
            json.decodeFromString(ApiErrorBody.serializer(), body).error?.message
        }.getOrNull()
        return IOException(message ?: "Request failed ($code)")
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

object AppUrl {
    fun normalize(baseUrl: String): String = AppSettings.normalizeBaseUrl(baseUrl)

    /** Resolve a server-relative path like /api/asset/... or /article/... against the configured base URL. */
    fun resolve(baseUrl: String, pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) return pathOrUrl
        val base = normalize(baseUrl)
        return if (pathOrUrl.startsWith("/")) base + pathOrUrl else "$base/$pathOrUrl"
    }
}
