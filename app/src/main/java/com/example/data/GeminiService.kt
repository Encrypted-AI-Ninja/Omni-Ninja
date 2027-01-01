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
import retrofit2.http.POST

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "role") val role: String? = null,
    @Json(name = "parts") val parts: List<Part>? = null
)

@JsonClass(generateAdapter = true)
data class Part(
    @Json(name = "text") val text: String? = null,
    @Json(name = "thought") val thought: Boolean? = null,
    @Json(name = "inlineData") val file: FilePart? = null
)

@JsonClass(generateAdapter = true)
data class FilePart(
    @Json(name = "mimeType") val type: String,
    @Json(name = "data") val data: String
)

@JsonClass(generateAdapter = true)
data class GenerationConfig(
    @Json(name = "temperature") val temperature: Float? = 0.7f,
    @Json(name = "topP") val topP: Float? = 0.95f,
    @Json(name = "topK") val topK: Int? = 40
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    @Json(name = "candidates") val candidates: List<Candidate>? = null
)

@JsonClass(generateAdapter = true)
data class Candidate(
    @Json(name = "content") val content: Content? = null
)

@JsonClass(generateAdapter = true)
data class GeminiModel(
    @Json(name = "name") val name: String? = null
)

/** Google retires models after about a year. Put the next one here. */
private const val MODEL = "gemini-3.8-flash"

/** The key goes into a header and not into the address, because addresses end up in logs. */
private const val KEY_HEADER = "x-goog-api-key"

interface GeminiApiService {
    @POST("v1beta/models/$MODEL:generateContent")
    suspend fun generateContent(
        @Header(KEY_HEADER) apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse

    @GET("v1beta/models/$MODEL")
    suspend fun getModel(@Header(KEY_HEADER) apiKey: String): GeminiModel
}

object RetrofitClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            // Gemini thinks first and then sends its whole answer at once.
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val service: GeminiApiService by lazy { create(http) }

    fun create(client: OkHttpClient): GeminiApiService =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GeminiApiService::class.java)
}
