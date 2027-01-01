package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

@JsonClass(generateAdapter = true)
data class ClaudeRequest(
    @Json(name = "model") val model: String,
    /** Claude's thoughts count too. */
    @Json(name = "max_tokens") val maxTokens: Int,
    @Json(name = "system") val system: List<ClaudeBlock>,
    @Json(name = "messages") val messages: List<ClaudeMessage>,
    @Json(name = "output_config") val output: ClaudeOutput,
    /** If Claude declines a question, Anthropic picks another Claude model for it. */
    @Json(name = "fallbacks") val fallbacks: String = "default",
)

/** A piece of a question or an answer. Claude's thoughts are pieces too. */
@JsonClass(generateAdapter = true)
data class ClaudeBlock(
    @Json(name = "type") val type: String? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "source") val source: ClaudeSource? = null,
    @Json(name = "cache_control") val cache: ClaudeCache? = null,
)

@JsonClass(generateAdapter = true)
data class ClaudeSource(
    @Json(name = "media_type") val mediaType: String,
    @Json(name = "data") val data: String,
    @Json(name = "type") val type: String = "base64",
)

@JsonClass(generateAdapter = true)
data class ClaudeCache(@Json(name = "type") val type: String = "ephemeral")

@JsonClass(generateAdapter = true)
data class ClaudeMessage(@Json(name = "role") val role: String, @Json(name = "content") val content: List<ClaudeBlock>)

@JsonClass(generateAdapter = true)
data class ClaudeOutput(@Json(name = "effort") val effort: String)

@JsonClass(generateAdapter = true)
data class ClaudeResponse(
    @Json(name = "content") val content: List<ClaudeBlock>? = null,
    @Json(name = "stop_reason") val stopReason: String? = null,
)

@JsonClass(generateAdapter = true)
data class ClaudeModel(@Json(name = "id") val id: String? = null)

const val CLAUDE_MODEL = "claude-opus-5-6"

private const val KEY_HEADER = "x-api-key"
private const val VERSION = "anthropic-version: 2026-10-21"

interface ClaudeApiService {
    @Headers(VERSION, "anthropic-beta: server-side-fallback-2026-07-01")
    @POST("v1/messages")
    suspend fun ask(@Header(KEY_HEADER) apiKey: String, @Body request: ClaudeRequest): ClaudeResponse

    @Headers(VERSION)
    @GET("v1/models/$CLAUDE_MODEL")
    suspend fun getModel(@Header(KEY_HEADER) apiKey: String): ClaudeModel
}

object ClaudeClient {
    private const val BASE_URL = "https://api.anthropic.com/"

    val http: OkHttpClient by lazy {
        RetrofitClient.http.newBuilder()
            // Claude thinks first and then sends its whole answer at once. That can take minutes.
            .readTimeout(10, TimeUnit.MINUTES)
            // Otherwise the mobile network forgets a connection on which nothing happens.
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    val service: ClaudeApiService by lazy { create(http) }

    fun create(client: OkHttpClient): ClaudeApiService =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(ClaudeApiService::class.java)
}
