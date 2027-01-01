package com.example.data

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.squareup.moshi.JsonDataException
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

/** What came back from Gemini: an answer, or the reason in plain words why there is none. */
sealed interface GeminiReply {
    data class Answer(val text: String) : GeminiReply

    data class Problem(val message: String) : GeminiReply
}

/** The user's own Gemini key. It is typed into the app and kept in the vault. */
class GeminiKey(context: Context) {
    private val vault = Vault(context)

    /** True while there is a key that works on this phone. */
    val isSaved: Flow<Boolean> = vault.values(NAME).map { it != null }

    /** The saved key. Without one, the key that was built into the app. */
    suspend fun get(): String? =
        vault.read(NAME) ?: BuildConfig.GEMINI_API_KEY.takeUnless { it.isBlank() || it == "MY_GEMINI_API_KEY" }

    /** Returns what went wrong, or null when the key is saved. */
    suspend fun save(text: String): String? {
        val key = text.filterNot { it.isWhitespace() }
        return when {
            key.isEmpty() -> "Nothing is copied yet. Copy your key first, then come back."
            // A key travels in a header, which takes nothing but plain characters.
            key.any { it !in '!'..'~' } -> "That can't be a Gemini key. Copy the whole key and nothing else."
            vault.write(NAME, key) -> null
            else -> "This phone could not save the key."
        }
    }

    suspend fun remove() = vault.remove(NAME)

    private companion object {
        const val NAME = "gemini_key"
    }
}

class Gemini(context: Context, private val api: GeminiApiService = RetrofitClient.service) {
    private val savedKey = GeminiKey(context)

    suspend fun ask(prompt: String, instruction: String): GeminiReply = request { key ->
        val question = GenerateContentRequest(contents = listOf(text(prompt)), systemInstruction = text(instruction))
        val parts = api.generateContent(key, question).candidates?.firstOrNull()?.content?.parts.orEmpty()
        val answer = parts.filter { it.thought != true }.mapNotNull { it.text }.joinToString("").trim()
        if (answer.isEmpty()) GeminiReply.Problem(NO_ANSWER) else GeminiReply.Answer(answer)
    }

    /** Asks Google whether the key works. Sends no text and uses up nothing. */
    suspend fun checkKey(): GeminiReply = request { key ->
        api.getModel(key)
        GeminiReply.Answer("The key works.")
    }

    private suspend fun request(send: suspend (key: String) -> GeminiReply): GeminiReply {
        val key = savedKey.get() ?: return GeminiReply.Problem(NO_KEY)
        return try {
            send(key)
        } catch (e: HttpException) {
            Log.w(TAG, "Gemini answered with error ${e.code()}")
            GeminiReply.Problem(explain(e.code(), e.response()?.errorBody()?.string().orEmpty()))
        } catch (e: IOException) {
            Log.w(TAG, "No answer from Gemini: ${e.javaClass.simpleName}")
            GeminiReply.Problem(NO_CONNECTION)
        } catch (e: JsonDataException) {
            Log.w(TAG, "Gemini's answer has an unknown form")
            GeminiReply.Problem(NO_ANSWER)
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

    private fun text(words: String) = Content(parts = listOf(Part(text = words)))

    private companion object {
        const val TAG = "Gemini"
        const val NO_KEY = "There is no Gemini key yet. Add yours in the Tactical tab, under GEMINI KEY."
        const val BAD_KEY =
            "Google says this Gemini key doesn't work. Check it in the Tactical tab, under GEMINI KEY. " +
                "A brand new key can need a minute."
        const val NO_CREDIT = "Google says this Gemini key has no credit left."
        const val LIMIT_REACHED = "This Gemini key has reached Google's limit for now. Try again in a while."
        const val OVERLOADED = "Gemini is overloaded right now. Try again in a minute."
        const val MODEL_GONE = "Google no longer has the Gemini model that this app asks for. The app needs an update."
        const val NO_CONNECTION = "I can't reach Gemini. Check the internet connection."
        const val NO_ANSWER = "Gemini sent back no answer. Try asking in another way."
    }
}
