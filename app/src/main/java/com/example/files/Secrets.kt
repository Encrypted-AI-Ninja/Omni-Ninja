package com.example.files

import android.content.Context
import com.example.data.Scrubber

/** Finds what must never lie around in the open: keys for AIs and accounts, private keys, and the words that open a wallet. */
class Secrets(private val context: Context) {
    /** The 2048 words from which wallets make their seed phrases. */
    private val list by lazy { context.assets.open("words/bip39_english.txt").bufferedReader().useLines { it.map(String::trim).toHashSet() } }

    /** What is in the text, in words that the user can read. Null if there is nothing. */
    fun find(text: String): String? = when {
        PRIVATE.containsMatchIn(text) -> PRIVATE_KEY
        Scrubber.holdsKey(text) && KEYS.containsMatchIn(text) -> KEY
        holdsSeed(text) -> SEED_PHRASE
        else -> null
    }

    /**
     * At least twelve words in a row that are all on the list. Numbers between them don't count, because people number them. Ordinary
     * sentences never get that far: "the", "and", "of", "is" and "to" are not on the list.
     */
    private fun holdsSeed(text: String): Boolean {
        val run = ArrayDeque<String>()
        for (found in WORD.findAll(text)) {
            val word = found.value.lowercase()
            if (word !in list) {
                run.clear()
                continue
            }
            run += word
            if (run.size > SHORTEST) run.removeFirst()
            // A piece of the list itself is in alphabetical order.
            if (run.size == SHORTEST && run.zipWithNext().any { (a, b) -> a >= b }) return true
        }
        return false
    }

    companion object {
        const val KEY = "It holds a secret key"
        const val PRIVATE_KEY = "It holds a private key"
        const val SEED_PHRASE = "It holds the secret words of a wallet"

        private const val SHORTEST = 12
        private val WORD = Regex("\\p{L}+")
        private val PRIVATE = Regex("-----BEGIN [A-Z ]*PRIVATE KEY")

        /** Stricter than the scrubber with a bare "sk-", which also begins the names of things on web pages. */
        private val KEYS = Regex("""\b(?:sk-ant-[\w.-]{7,}|sk-(?=[\w-]*\d)(?=[\w-]*[A-Za-z0-9]{12})[\w-]{16,}|(?:pst_|AQ\.|AIza|ghp_|github_pat_|xox[abp]-)[\w.-]{7,}\w)""")
    }
}
