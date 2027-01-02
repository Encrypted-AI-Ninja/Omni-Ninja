package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * What the AIs should always know about the user: a text that they bring along, such as the memory of another AI. It is
 * encrypted, and goes along with questions to the cloud.
 */
class Soul(context: Context) {
    private val vault = Vault(context)

    val changes: Flow<String?> = vault.values(NAME)

    suspend fun get(): String? = vault.read(NAME)

    /** Returns what went wrong, or null when the memory is saved. */
    suspend fun save(text: String): String? {
        val memory = text.trim()
        return when {
            memory.isEmpty() -> "That memory is empty."
            memory.any { it == '\u0000' || it == '\uFFFD' } -> "That is not a text. Pick a text file, such as Soul.md."
            memory.length > LONGEST -> "That memory is too long: %,d letters. Up to %,d fit.".format(memory.length, LONGEST)
            Scrubber.holdsKey(memory) -> "There is a key or a token in that text. Take it out first, because the memory goes to the AIs."
            vault.write(NAME, memory) -> null
            else -> "This phone could not save the memory."
        }
    }

    suspend fun remove() = vault.remove(NAME)

    companion object {
        /** In letters. It travels with every question, and with Claude that costs money each time. */
        const val LONGEST = 40_000

        private const val NAME = "soul"
    }
}
