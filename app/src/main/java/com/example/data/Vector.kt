package com.example.data

import android.content.Context
import org.json.JSONException
import org.json.JSONObject

/** OpenAI's AI. Every question costs the owner of the key a little money. */
class Vector(context: Context, private val chat: ChatService = ChatService()) : CloudBrain {
    private val savedKey = BrainKey(context, Brain.OpenAi)

    override suspend fun ask(question: Question): BrainReply = request { key ->
        val order = JSONObject()
            .put("model", OPENAI_MODEL)
            .put("messages", ChatService.messages(question))
            // Its thoughts count too.
            .put("max_completion_tokens", MOST_TOKENS)
            .put("reasoning_effort", if (question.isQuick) "low" else "medium")
            .put("store", false)
        ChatService.read("Vector", chat.ask(BASE, key, order))
    }

    override suspend fun checkKey(): BrainReply = request { key ->
        chat.look("$BASE/models/$OPENAI_MODEL", key)
        BrainReply.Answer("The key works.")
    }

    private suspend fun request(send: suspend (key: String) -> BrainReply): BrainReply {
        val key = savedKey.get() ?: return BrainReply.Problem(NO_KEY)
        return ChatService.explaining("Vector", ::explain, NO_CONNECTION) { send(key) }
    }

    private fun explain(no: ChatService.Refusal) = when (no.status) {
        401 -> "OpenAI says this key doesn't work. Check it in the Tactical tab, under AI KEYS."
        403, 404 -> "This OpenAI key may not use the model that this app asks for."
        413 -> "That text is too long for Vector."
        429 -> if (codeOf(no.details) == "insufficient_quota") NO_CREDIT else "Too many questions for this OpenAI key right now. Try again in a while."
        in 500..599 -> "Vector is overloaded right now. Try again in a minute."
        else -> "OpenAI refused this request (error ${no.status})."
    }

    private fun codeOf(details: String): String? = try {
        JSONObject(details).optJSONObject("error")?.optString("code")
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val BASE = "https://api.openai.com/v1"
        const val OPENAI_MODEL = "gpt-6.2-sol"
        const val MOST_TOKENS = 16_000
        const val NO_KEY = "There is no key for Vector yet. Add yours in the Tactical tab, under AI KEYS."
        const val NO_CREDIT = "Your OpenAI account has no credit left. You can add some at platform.openai.com."
        const val NO_CONNECTION = "I can't reach OpenAI. Check the internet connection."
    }
}
