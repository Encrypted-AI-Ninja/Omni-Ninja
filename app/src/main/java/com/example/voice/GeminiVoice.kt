package com.example.voice

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.RetrofitClient
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Google's neural voices, with the user's own Gemini key.
 *
 * Free on Google's free plan. With billing switched on, ten seconds of speech cost about half a cent.
 */
class GeminiVoice(context: Context, private val http: OkHttpClient = client) {
    private val key = BrainKey(context, Brain.Gemini)

    /** @param voice one of Google's voices, or the number of a voice that the user has made in AI Studio, such as voice_abc123 */
    suspend fun read(words: String, voice: String, style: String): Sound? {
        val key = key.get() ?: return null
        val text = JSONObject().put("type", "text").put("text", words)
            .put("annotations", JSONArray().put(JSONObject().put("type", "speech_metadata").put("style", style)))
        val order = JSONObject()
            .put("model", MODEL)
            .put("input", JSONArray().put(JSONObject().put("type", "user_input").put("content", JSONArray().put(text))))
            .put("response_format", JSONObject().put("type", "audio"))
            .put("generation_config", JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", voice))))
            // Google would keep the text and the sound otherwise.
            .put("store", false)
        val request = Request.Builder().url(ADDRESS).header("x-goog-api-key", key).post(order.toString().toRequestBody(JSON)).build()
        return send(request)?.let(::sound)
    }

    private suspend fun send(request: Request): String? = suspendCancellableCoroutine { done ->
        val call = http.newCall(request)
        done.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.w(TAG, "No voice from Google: ${e.javaClass.simpleName}")
                if (done.isActive) done.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val text = try {
                    response.use { if (it.isSuccessful) it.body?.string() else null.also { _ -> Log.w(TAG, "Google's voice answered with error ${response.code}") } }
                } catch (_: IOException) {
                    null
                }
                if (done.isActive) done.resume(text)
            }
        })
    }

    private fun sound(answer: String): Sound? = try {
        val steps = JSONObject(answer).optJSONArray("steps") ?: JSONArray()
        val audio = (0 until steps.length()).mapNotNull { steps.optJSONObject(it) }.filter { it.optString("type") == "model_output" }
            .flatMap { step -> step.optJSONArray("content")?.let { c -> (0 until c.length()).mapNotNull { c.optJSONObject(it) } }.orEmpty() }
            .lastOrNull { it.optString("type") == "audio" }
        val bytes = audio?.optString("data")?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
        bytes?.let { Sound.ofWav(it) ?: Sound.ofPcm(it, 24_000) }
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private const val TAG = "GeminiVoice"
        private const val MODEL = "gemini-3.8-flash-tts"
        private const val ADDRESS = "https://generativelanguage.googleapis.com/v1beta/interactions"
        private val JSON = "application/json".toMediaType()

        val client: OkHttpClient by lazy { RetrofitClient.http.newBuilder().readTimeout(90, TimeUnit.SECONDS).build() }

        /** Google's ready-made voices, each with its own word for it. */
        val VOICES = mapOf(
            "Fenrir" to "excitable", "Charon" to "informative", "Algenib" to "gravelly", "Orus" to "firm", "Iapetus" to "clear", "Puck" to "upbeat",
            "Achird" to "friendly", "Zubenelgenubi" to "casual", "Sadaltager" to "knowledgeable", "Sadachbia" to "lively", "Gacrux" to "mature",
            "Kore" to "firm", "Zephyr" to "bright", "Leda" to "youthful", "Aoede" to "breezy", "Laomedeia" to "upbeat", "Sulafat" to "warm", "Vindemiatrix" to "gentle",
        )
    }
}
