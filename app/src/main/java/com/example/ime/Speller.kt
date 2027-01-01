package com.example.ime

import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS
import android.view.textservice.SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.SecretList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the [Typist] asks about the words it types. */
interface Spelling {
    /** The right spelling of a word that is surely misspelled, or null. */
    fun correctionFor(word: String): String?

    /** The user took the correction of this word back. It is right the way it is. */
    fun keep(word: String)
}

/**
 * Finds typos with the phone's own spell checker, the one that the user picked in the phone's settings. It forgets
 * every word when the keyboard leaves the text field, except for those the user wants to keep.
 */
class Speller(context: Context, private val scope: CoroutineScope) : Spelling {
    private val checker = context.getSystemService(TextServicesManager::class.java)
    private val savedWords = SecretList(context, "kept_words")
    private var keptWords by mutableStateOf(emptySet<String>())

    /** The typos among the words typed so far. */
    private val typos = mutableStateMapOf<String, Typo>()
    private var talk: Talk? = null

    init {
        scope.launch { savedWords.all.collect { keptWords = it.toSet() } }
    }

    /** Asks about a word, so that the answer is there when it is needed. */
    fun ask(word: String) {
        val talk = talk ?: Talk().also { talk = it }
        talk.ask(word)
    }

    /** What the word could have been. Empty if it is right, and as long as there is no answer. */
    fun suggestionsFor(word: String): List<String> = typos[word]?.takeUnless { isKept(word) }?.suggestions.orEmpty()

    override fun correctionFor(word: String): String? = when {
        isKept(word) -> null
        word == "i" -> "I" // Spell checkers leave single letters alone.
        else -> typos[word]?.takeIf { it.isSure }?.suggestions?.firstOrNull()
    }

    override fun keep(word: String) {
        keptWords += word
        scope.launch { savedWords.change { (it - word + word).takeLast(MOST) } }
    }

    fun isKept(word: String) = word in keptWords

    fun forget() {
        talk?.close()
        talk = null
        typos.clear()
    }

    private class Typo(val suggestions: List<String>, val isSure: Boolean)

    /** One conversation with the spell checker. It lasts as long as the keyboard types into one field. */
    private inner class Talk : SpellCheckerSession.SpellCheckerSessionListener {
        private val asked = mutableListOf<String>()

        /** Null on a phone without a spell checker, or when it is switched off. */
        private val session = checker?.newSpellCheckerSession(null, null, this, true)

        fun ask(word: String) {
            if (session == null || word in asked) return
            asked += word
            session.getSentenceSuggestions(arrayOf(TextInfo(word, 0, asked.lastIndex)), SUGGESTIONS)
        }

        fun close() = session?.close()

        override fun onGetSentenceSuggestions(answers: Array<out SentenceSuggestionsInfo?>?) {
            if (talk !== this) return
            for (answer in answers.orEmpty().filterNotNull()) {
                for (i in 0 until answer.suggestionsCount) {
                    val verdict = answer.getSuggestionsInfoAt(i) ?: continue
                    val word = asked.getOrNull(verdict.sequence) ?: continue
                    // Some spell checkers take a word with an apostrophe apart. Half a word says nothing.
                    if (answer.getLengthAt(i) == word.length) read(word, verdict)
                }
            }
        }

        /** The answer to a way of asking that is not used here. */
        override fun onGetSuggestions(answers: Array<out SuggestionsInfo?>?) = Unit

        private fun read(word: String, verdict: SuggestionsInfo) {
            val isTypo = verdict.suggestionsAttributes and RESULT_ATTR_LOOKS_LIKE_TYPO != 0
            val isSure = verdict.suggestionsAttributes and RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS != 0
            val suggestions = List(verdict.suggestionsCount.coerceAtLeast(0), verdict::getSuggestionAt)
                .map { it.withCapitalsOf(word) }
                .distinct() - word
            if (isTypo && suggestions.isNotEmpty()) typos[word] = Typo(suggestions, isSure)
        }
    }

    private fun String.withCapitalsOf(word: String) = when {
        word.length > 1 && word == word.uppercase() -> uppercase()
        word.first().isUpperCase() -> replaceFirstChar(Char::uppercase)
        else -> this
    }

    companion object {
        private const val SUGGESTIONS = 3
        private const val MOST = 300

        /** False on a phone without a spell checker, or when it is switched off. */
        fun isAvailable(context: Context): Boolean {
            val nobody = object : SpellCheckerSession.SpellCheckerSessionListener {
                override fun onGetSentenceSuggestions(answers: Array<out SentenceSuggestionsInfo?>?) = Unit
                override fun onGetSuggestions(answers: Array<out SuggestionsInfo?>?) = Unit
            }
            val session = context.getSystemService(TextServicesManager::class.java)?.newSpellCheckerSession(null, null, nobody, true)
            session?.close()
            return session != null
        }
    }
}
