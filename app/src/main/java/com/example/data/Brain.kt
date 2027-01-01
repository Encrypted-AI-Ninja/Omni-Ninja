package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The AIs that work for the ninja. The user needs a key of their own for each.
 *
 * @property agent the name that the user gave it
 * @property maker whose AI it is
 */
enum class Brain(val agent: String, val maker: String) {
    Gemini("Cypher", "Google Gemini"),
    Claude("Sugartaint", "Anthropic Claude"),
    OpenAi("Vector", "OpenAI ChatGPT"),

    /** Whatever the user puts there: see [SlotFour]. */
    Custom("Slot 4", "Your own AI"),
}

/** What one of them is asked. */
data class Question(
    val text: String,
    /** How to behave. Stays the same from question to question. */
    val instruction: String,
    /** What is true right now. */
    val context: String = "",
    /** What was said before in the same conversation. */
    val history: List<Turn> = emptyList(),
    /** What the question is about: a document or a picture. */
    val file: PickedFile? = null,
    /** True for small work on a text, where the user waits for the answer with a finger over the screen. */
    val isQuick: Boolean = false,
)

/** Something that the user or the AI said. */
data class Turn(val isUser: Boolean, val text: String)

/** What came back: an answer, or the reason in plain words why there is none. */
sealed interface BrainReply {
    data class Answer(val text: String) : BrainReply

    /** @property isBadKey true if the maker of the AI says that the key is wrong */
    data class Problem(val message: String, val isBadKey: Boolean = false) : BrainReply
}

interface CloudBrain {
    suspend fun ask(question: Question): BrainReply

    /** Finds out whether the key works. Sends no text and costs nothing. */
    suspend fun checkKey(): BrainReply
}

/** The user's own key for one of the AIs. It is typed into the app and kept in the vault, and nowhere else. */
class BrainKey(context: Context, private val brain: Brain) {
    private val vault = Vault(context)
    private val name = "${brain.name.lowercase()}_key"

    /** True while there is a key that this phone can read. */
    val isSaved: Flow<Boolean> = vault.values(name).map { it != null }

    suspend fun get(): String? = vault.read(name)

    /** Returns what went wrong, or null when the key is saved. */
    suspend fun save(text: String): String? {
        val key = text.filterNot { it.isWhitespace() }
        val owner = ownerOf(key)
        return when {
            key.isEmpty() -> "Nothing is copied yet. Copy your key first, then come back."
            brain == Brain.Custom || owner == null || owner == brain -> when {
                brain == Brain.Claude && owner == null -> "That can't be a key for Sugartaint. Claude keys all start with $CLAUDE_START."
                brain == Brain.OpenAi && owner == null -> "That can't be a key for Vector. OpenAI keys all start with $OPENAI_START."
                // A key travels in a header, which takes nothing but plain characters.
                key.any { it !in '!'..'~' } -> "That can't be a key for ${brain.agent}. Copy the whole key and nothing else."
                vault.write(name, key) -> null
                else -> "This phone could not save the key."
            }
            else -> "That is a ${owner.maker} key. It belongs in the box for ${owner.agent}."
        }
    }

    suspend fun remove() = vault.remove(name)

    private companion object {
        const val CLAUDE_START = "sk-ant-"
        const val OPENAI_START = "sk-"

        /** Null if the key does not say whose it is. */
        fun ownerOf(key: String): Brain? = when {
            key.startsWith(CLAUDE_START) -> Brain.Claude
            key.startsWith(OPENAI_START) -> Brain.OpenAi
            key.startsWith("AIza") || key.startsWith("AQ.") -> Brain.Gemini
            else -> null
        }
    }
}
