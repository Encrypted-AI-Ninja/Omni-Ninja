package com.example.data

import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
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

/** Talks to every server that speaks the language of OpenAI's "chat completions". Many do, also at home. */
class ChatService(private val http: OkHttpClient = chatHttp) {
    /** The server said no. */
    class Refusal(val status: Int, val details: String) : IOException("error $status")

    /** What came back is not in the form that was agreed on. */
    class Nonsense : Exception("unknown form")

    suspend fun ask(base: String, key: String?, order: JSONObject): JSONObject =
        send(request("$base/chat/completions", key).post(order.toString().toRequestBody(JSON)).build())

    /** Costs nothing. */
    suspend fun look(address: String, key: String?): JSONObject = send(request(address, key).build())

    private fun request(address: String, key: String?) =
        Request.Builder().url(address).apply { if (!key.isNullOrEmpty()) header("Authorization", "Bearer $key") }

    private suspend fun send(request: Request): JSONObject = suspendCancellableCoroutine { waiting ->
        val call = http.newCall(request)
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use { it.body?.string().orEmpty() }
                    if (response.isSuccessful) waiting.resume(JSONObject(text)) else waiting.resumeWithException(Refusal(response.code, text))
                } catch (_: JSONException) {
                    waiting.resumeWithException(Nonsense())
                } catch (e: IOException) {
                    waiting.resumeWithException(e)
                }
            }
        })
    }

    companion object {
        private val JSON = "application/json".toMediaType()

        /** Waits long enough for an AI that thinks first, or for a computer at home. */
        val chatHttp: OkHttpClient by lazy {
            RetrofitClient.http.newBuilder().readTimeout(10, TimeUnit.MINUTES).pingInterval(20, TimeUnit.SECONDS).build()
        }

        /** The conversation in OpenAI's form. Plain texts stay plain, because small servers understand nothing else. */
        fun messages(question: Question): JSONArray {
            val rules = listOf(question.instruction, question.context).filter { it.isNotEmpty() }.joinToString("\n\n")
            val messages = JSONArray()
            if (rules.isNotEmpty()) messages.put(JSONObject().put("role", "system").put("content", rules))
            for (turn in question.history) messages.put(JSONObject().put("role", if (turn.isUser) "user" else "assistant").put("content", turn.text))
            val words = question.file?.let { file -> JSONArray().put(part(file)).put(JSONObject().put("type", "text").put("text", question.text)) }
            return messages.put(JSONObject().put("role", "user").put("content", words ?: question.text))
        }

        private fun part(file: PickedFile): JSONObject {
            val data = "data:${file.type};base64,${file.inBase64()}"
            return if (file.type == PickedFile.PDF) {
                JSONObject().put("type", "file").put("file", JSONObject().put("filename", file.name).put("file_data", data))
            } else {
                JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", data))
            }
        }

        /** Turns what went wrong into words for the user. */
        suspend fun explaining(who: String, explain: (Refusal) -> String, unreachable: String, work: suspend () -> BrainReply): BrainReply = try {
            work()
        } catch (e: Refusal) {
            Log.w("Chat", "$who answered with error ${e.status}")
            BrainReply.Problem(explain(e), isBadKey = e.status == 401)
        } catch (e: IOException) {
            Log.w("Chat", "No answer from $who: ${e.javaClass.simpleName}")
            BrainReply.Problem(unreachable)
        } catch (_: Nonsense) {
            BrainReply.Problem(noAnswer(who))
        }

        fun read(who: String, answer: JSONObject): BrainReply {
            val choice = answer.optJSONArray("choices")?.optJSONObject(0)
            val message = choice?.optJSONObject("message")
            val words = message?.takeUnless { it.isNull("content") }?.optString("content").orEmpty().trim()
            val isDeclined = choice?.optString("finish_reason") == "content_filter" || message != null && !message.isNull("refusal") && message.optString("refusal").isNotEmpty()
            return when {
                isDeclined -> BrainReply.Problem("$who declined to answer that. Try asking in another way.")
                choice?.optString("finish_reason") == "length" -> BrainReply.Problem("$who's answer got too long and was cut off. Ask for something shorter.")
                words.isEmpty() -> BrainReply.Problem(noAnswer(who))
                else -> BrainReply.Answer(words)
            }
        }

        private fun noAnswer(who: String) = "$who sent back no answer. Try asking in another way."
    }
}
