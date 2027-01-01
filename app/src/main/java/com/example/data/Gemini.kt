package com.example.data

import android.content.Context
import android.util.Log
import com.squareup.moshi.JsonDataException
import java.io.IOException
import retrofit2.HttpException

/** Google's AI. Its free plan costs nothing. */
class Gemini(context: Context, private val api: GeminiApiService = RetrofitClient.service) : CloudBrain {
    private val savedKey = BrainKey(context, Brain.Gemini)

    override suspend fun ask(question: Question): BrainReply = request { key ->
        val order = GenerateContentRequest(
            contents = question.history.map { Content(if (it.isUser) "user" else "model", parts(it.text)) } +
                Content("user", listOfNotNull(question.file?.let { Part(file = FilePart(it.type, it.inBase64())) }) + parts(question.text)),
            systemInstruction = Content(parts = parts(question.instruction, question.context)),
        )
        val pieces = api.generateContent(key, order).candidates?.firstOrNull()?.content?.parts.orEmpty()
        val answer = pieces.filter { it.thought != true }.mapNotNull { it.text }.joinToString("").trim()
        if (answer.isEmpty()) BrainReply.Problem(NO_ANSWER) else BrainReply.Answer(answer)
    }

    override suspend fun checkKey(): BrainReply = request { key ->
        api.getModel(key)
        BrainReply.Answer("The key works.")
    }

    private suspend fun request(send: suspend (key: String) -> BrainReply): BrainReply {
        val key = savedKey.get() ?: return BrainReply.Problem(NO_KEY)
        return try {
            send(key)
        } catch (e: HttpException) {
            Log.w(TAG, "Gemini answered with error ${e.code()}")
            explain(e.code(), e.response()?.errorBody()?.string().orEmpty()).let { BrainReply.Problem(it, isBadKey = it == BAD_KEY) }
        } catch (e: IOException) {
            Log.w(TAG, "No answer from Gemini: ${e.javaClass.simpleName}")
            BrainReply.Problem(NO_CONNECTION)
        } catch (e: JsonDataException) {
            Log.w(TAG, "Gemini's answer has an unknown form")
            BrainReply.Problem(NO_ANSWER)
        }
    }

    private fun explain(code: Int, details: String) = when {
        code == 401 || code == 403 || "API_KEY_INVALID" in details -> BAD_KEY
        code == 402 -> NO_CREDIT
        code == 404 -> MODEL_GONE
        code == 429 -> LIMIT_REACHED
        code >= 500 -> OVERLOADED
        else -> "Gemini refused this request (error $code)."
    }

    private fun parts(vararg words: String) = words.filter { it.isNotEmpty() }.map { Part(text = it) }

    private companion object {
        const val TAG = "Gemini"
        const val NO_KEY = "There is no Gemini key yet. Add yours in the Tactical tab, under AI KEYS."
        const val BAD_KEY =
            "Google says this Gemini key doesn't work. Check it in the Tactical tab, under AI KEYS. " +
                "A brand new key can need a minute."
        const val NO_CREDIT = "Google says this Gemini key has no credit left."
        const val LIMIT_REACHED = "This Gemini key has reached Google's limit for now. Try again in a while."
        const val OVERLOADED = "Gemini is overloaded right now. Try again in a minute."
        const val MODEL_GONE = "Google no longer has the Gemini model that this app asks for. The app needs an update."
        const val NO_CONNECTION = "I can't reach Gemini. Check the internet connection."
        const val NO_ANSWER = "Gemini sent back no answer. Try asking in another way."
    }
}
