package com.example.data

import android.content.Context
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject

/**
 * What the user put into slot 4: a server that understands OpenAI's language, such as Proton's Lumo or a computer at home,
 * or the AI on the phone itself.
 *
 * @property address up to and with the version, such as https://lumo-api.proton.me/v1. Empty for the phone.
 */
data class SlotFour(val address: String, val model: String) {
    val isPhone get() = address.isEmpty()

    companion object {
        val Phone = SlotFour("", "")
        val Lumo = SlotFour("https://lumo-api.proton.me/v1", "lumo-lite")

        /** Ollama's own address and a model that fits on most computers. The user puts in the number of the computer. */
        val Home = SlotFour("http://192.168.1.10:11434/v1", "gemma4")
    }
}

class SavedSlotFour(context: Context) {
    private val vault = Vault(context)
    private val token = BrainKey(context, Brain.Custom)

    val changes: Flow<SlotFour?> = vault.values(NAME).map(::read)

    suspend fun get(): SlotFour? = read(vault.read(NAME))

    /** Returns what went wrong, or null when it is saved. An empty [key] keeps none. */
    suspend fun save(address: String, model: String, key: String): String? {
        val clean = address.trim().trimEnd('/').removeSuffix("/chat/completions")
        val problem = whyNot(clean) ?: if (model.isBlank()) "Which model should it use? Type its name." else null
        if (problem != null) return problem
        if (key.isBlank()) token.remove() else token.save(key)?.let { return it }
        return store(SlotFour(clean, model.trim()))
    }

    suspend fun savePhone(): String? {
        token.remove()
        return store(SlotFour.Phone)
    }

    suspend fun remove() {
        vault.remove(NAME)
        token.remove()
    }

    private suspend fun store(slot: SlotFour): String? {
        val text = JSONObject().put("address", slot.address).put("model", slot.model).toString()
        return if (vault.write(NAME, text)) null else "This phone could not save slot 4."
    }

    private fun read(text: String?): SlotFour? = try {
        text?.let(::JSONObject)?.let { SlotFour(it.getString("address"), it.getString("model")) }
    } catch (_: JSONException) {
        null
    }

    companion object {
        private const val NAME = "custom_slot"

        /** Null if a key may travel to this address. Without https, everybody on the way could read it, so only home may do that. */
        fun whyNot(address: String): String? {
            val uri = try {
                URI(address)
            } catch (_: URISyntaxException) {
                return "That is no web address."
            }
            val host = uri.host ?: return "That is no web address. It looks like this: ${SlotFour.Lumo.address}"
            return when {
                uri.userInfo != null -> "Leave the name and the password out of the address."
                uri.scheme == "https" -> null
                uri.scheme != "http" -> "The address has to start with https."
                isHome(host) -> null
                else -> "Only a computer in your own network may be reached without https. Put https in front."
            }
        }

        private fun isHome(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local")) return true
            val parts = host.split('.').map { it.toIntOrNull() ?: return false }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            return parts[0] == 10 || parts[0] == 127 || parts[0] == 192 && parts[1] == 168 || parts[0] == 172 && parts[1] in 16..31
        }
    }
}

/** Asks whoever stands in slot 4. */
class SlotFourBrain(context: Context, private val chat: ChatService = ChatService()) : CloudBrain {
    private val saved = SavedSlotFour(context)
    private val token = BrainKey(context, Brain.Custom)
    private val phone by lazy { LocalBrain(context) }

    var askPhone: suspend (Question) -> BrainReply = { phone.ask(it) }

    override suspend fun ask(question: Question): BrainReply {
        val slot = saved.get() ?: return BrainReply.Problem(EMPTY)
        if (slot.isPhone) return askPhone(question)
        if (question.file?.type == PickedFile.PDF) return BrainReply.Problem("Slot 4 can look at pictures, but not at PDF files. Ask another brain.")
        val order = JSONObject().put("model", slot.model).put("messages", ChatService.messages(question)).put("stream", false)
        return explaining(slot) { ChatService.read("Slot 4", chat.ask(slot.address, token.get(), order)) }
    }

    override suspend fun checkKey(): BrainReply {
        val slot = saved.get() ?: return BrainReply.Problem(EMPTY)
        if (slot.isPhone) return if (phone.also { it.look() }.state.value == LocalBrain.State.Ready) BrainReply.Answer("The phone's own AI is ready.") else BrainReply.Problem(NOT_READY)
        return explaining(slot) {
            val list = chat.look("${slot.address}/models", token.get()).optJSONArray("data")
            val models = List(list?.length() ?: 0) { list!!.optJSONObject(it)?.optString("id").orEmpty() }
            // Ollama adds ":latest" to a name. A server without a list can still be fine.
            if (models.isEmpty() || models.any { it == slot.model || it.substringBefore(':') == slot.model }) {
                BrainReply.Answer("Slot 4 answers.")
            } else {
                BrainReply.Problem("Slot 4 answers, but it has no model called ${slot.model}. It has: ${models.take(6).joinToString()}.")
            }
        }
    }

    private suspend fun explaining(slot: SlotFour, send: suspend () -> BrainReply) =
        ChatService.explaining("Slot 4", { explain(it, slot) }, "I can't reach ${slot.address}. Is the address right, and is that computer on?", send)

    private fun explain(no: ChatService.Refusal, slot: SlotFour) = when (no.status) {
        401, 403 -> "Slot 4 says the key doesn't work. Check it in the Tactical tab, under AI KEYS."
        402 -> "Slot 4 says that account has no credit left."
        404 -> "There is no AI at ${slot.address}, or it has no model called ${slot.model}."
        429 -> "Too many questions for slot 4 right now. Try again in a while."
        in 500..599 -> "Slot 4 is overloaded right now. Try again in a minute."
        else -> "Slot 4 refused this request (error ${no.status})."
    }

    private companion object {
        const val EMPTY = "Slot 4 is empty. Fill it in the Tactical tab, under AI KEYS."
        const val NOT_READY = "This phone has no AI of its own, or it is not ready yet. Look at pathway C."
    }
}
