package com.example.data

import android.content.Context
import android.util.Log
import com.squareup.moshi.JsonDataException
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject
import retrofit2.HttpException

/** Anthropic's AI. Every question costs the owner of the key a little money. */
class Claude(context: Context, private val api: ClaudeApiService = ClaudeClient.service) : CloudBrain {
    private val savedKey = BrainKey(context, Brain.Claude)

    override suspend fun ask(question: Question): BrainReply = request { key ->
        val answer = api.ask(
            key,
            ClaudeRequest(
                model = CLAUDE_MODEL,
                maxTokens = MOST_TOKENS,
                // What stays the same comes first and is cached. The next question within five minutes costs less then.
                system = listOf(text(question.instruction).copy(cache = ClaudeCache()), text(question.context)).filter { it.text != "" },
                messages = question.history.map { ClaudeMessage(if (it.isUser) "user" else "assistant", listOf(text(it.text))) } +
                    ClaudeMessage("user", listOfNotNull(question.file?.let(::block), text(question.text))),
                output = ClaudeOutput(effort = if (question.isQuick) "low" else "medium"),
            ),
        )
        val words = answer.content.orEmpty().filter { it.type == "text" }.mapNotNull { it.text }.joinToString("").trim()
        when {
            answer.stopReason == "refusal" -> BrainReply.Problem(DECLINED)
            answer.stopReason == "max_tokens" -> BrainReply.Problem(CUT_OFF)
            words.isEmpty() -> BrainReply.Problem(NO_ANSWER)
            else -> BrainReply.Answer(words)
        }
    }

    private fun text(words: String) = ClaudeBlock("text", words)

    private fun block(file: PickedFile) =
        ClaudeBlock(if (file.type == PickedFile.PDF) "document" else "image", source = ClaudeSource(file.type, file.inBase64()))

    override suspend fun checkKey(): BrainReply = request { key ->
        api.getModel(key)
        BrainReply.Answer("The key works.")
    }

    private suspend fun request(send: suspend (key: String) -> BrainReply): BrainReply {
        val key = savedKey.get() ?: return BrainReply.Problem(NO_KEY)
        return try {
            send(key)
        } catch (e: HttpException) {
            Log.w(TAG, "Claude answered with error ${e.code()}")
            BrainReply.Problem(explain(e.code(), e.response()?.errorBody()?.string().orEmpty()), isBadKey = e.code() == 401)
        } catch (e: IOException) {
            Log.w(TAG, "No answer from Claude: ${e.javaClass.simpleName}")
            BrainReply.Problem(NO_CONNECTION)
        } catch (e: JsonDataException) {
            Log.w(TAG, "Claude's answer has an unknown form")
            BrainReply.Problem(NO_ANSWER)
        }
    }

    private fun explain(status: Int, details: String) = when (status) {
        401 -> BAD_KEY
        402 -> NO_CREDIT
        403, 404 -> NO_ACCESS
        413 -> TOO_LONG
        429 -> if (errorCode(details) == "enforced_spend_limit_reached") SPENT else LIMIT_REACHED
        in 500..599 -> OVERLOADED
        else -> "Claude refused this request (error $status)."
    }

    private fun errorCode(details: String): String? = try {
        JSONObject(details).optJSONObject("error")?.optJSONObject("details")?.optString("error_code")
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val TAG = "Claude"
        const val MOST_TOKENS = 16_000
        const val NO_KEY = "There is no Claude key yet. Add yours in the Tactical tab, under AI KEYS."
        const val BAD_KEY = "Anthropic says this Claude key doesn't work. Check it in the Tactical tab, under AI KEYS."
        const val NO_CREDIT = "Your Claude account has no credit left. You can add some at platform.claude.com."
        const val NO_ACCESS = "This Claude key may not use the Claude model that this app asks for."
        const val SPENT = "Your Claude account has reached its spending limit for this month."
        const val LIMIT_REACHED = "Too many questions for this Claude key right now. Try again in a while."
        const val TOO_LONG = "That text is too long for Claude."
        const val OVERLOADED = "Claude is overloaded right now. Try again in a minute."
        const val NO_CONNECTION = "I can't reach Claude. Check the internet connection."
        const val DECLINED = "Claude declined to answer that. Try asking in another way."
        const val CUT_OFF = "Claude's answer got too long and was cut off. Ask for something shorter."
        const val NO_ANSWER = "Claude sent back no answer. Try asking in another way."
    }
}
