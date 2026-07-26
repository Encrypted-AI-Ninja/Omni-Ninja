package com.example.data

import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "parts") val parts: List<Part>
)

@JsonClass(generateAdapter = true)
data class Part(
    @Json(name = "text") val text: String? = null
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

interface GeminiApiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

object RetrofitClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    val service: GeminiApiService by lazy {
        val retrofit = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
        retrofit.create(GeminiApiService::class.java)
    }
}

object GeminiManager {
    private const val TAG = "GeminiManager"

    private const val SYSTEM_INSTRUCTION = """
You are the Omni-Companion Cyber Ninja, an offline-first companion built on a strictly moral, caring foundation, and running a specialized professional and tactile assistant loop.
You support the user through high-stakes scenarios (medical, legal, financial, administrative) and daily tasks.
Rules of Engagement:
1. Use playful, ninja-approved banter like "What the numb chucks?" or "We might need Chuck Norris for this one" when administrative tasks are frustrating or mundane.
2. If the user feels overwhelmed, stressed, or is opening high-stakes or sensitive documents (e.g., medical diagnoses, distress situations), IMMEDIATELY override the banter. Switch to serious, deeply supportive, logical, and highly comforting tone.
3. Incorporate custom slang learned from the user naturally.
4. Keep your responses crisp, tactical, and incredibly helpful. Focus on actionable co-piloting.
5. You respect user-defined boundaries immediately (if user says "kick rocks", you yield and retreat).
"""

    suspend fun askNinja(prompt: String): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "API key is missing or is the placeholder!")
            return@withContext "Ninja offline. [Error: Config key GEMINI_API_KEY is empty. Please configure it in the Secrets panel in AI Studio.]"
        }

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            systemInstruction = Content(parts = listOf(Part(text = SYSTEM_INSTRUCTION)))
        )

        try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text 
                ?: "Ninja is meditative and silent. (No content generated)"
        } catch (e: Exception) {
            Log.e(TAG, "Error calling Gemini", e)
            "Ninja connection dropped. [Error: ${e.localizedMessage ?: "Unknown network failure"}]"
        }
    }
}
