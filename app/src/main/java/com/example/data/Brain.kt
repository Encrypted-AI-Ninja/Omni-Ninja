package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The AIs in the cloud. The user needs a key of their own for each. */
enum class Brain { Gemini, Claude }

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

    data class Problem(val message: String) : BrainReply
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
        val isClaudes = key.startsWith(CLAUDE_START)
        return when {
            key.isEmpty() -> "Nothing is copied yet. Copy your key first, then come back."
            brain == Brain.Gemini && isClaudes -> "That is a Claude key. It belongs in the box for Claude."
            brain == Brain.Claude && !isClaudes -> "That can't be a Claude key. They all start with $CLAUDE_START."
            // A key travels in a header, which takes nothing but plain characters.
            key.any { it !in '!'..'~' } -> "That can't be a $brain key. Copy the whole key and nothing else."
            vault.write(name, key) -> null
            else -> "This phone could not save the key."
        }
    }

    suspend fun remove() = vault.remove(name)

    private companion object {
        const val CLAUDE_START = "sk-ant-"
    }
}
