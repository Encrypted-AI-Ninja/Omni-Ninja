package com.example.ime

import android.icu.text.BreakIterator

/** Rules about the text in front of the cursor. */
object TextRules {
    /** How much one backspace removes: a letter, or a whole picture that is made of several signs. */
    fun lengthOfLastSign(text: CharSequence): Int {
        val signs = BreakIterator.getCharacterInstance()
        signs.setText(text.toString())
        val end = signs.last()
        return end - signs.previous().coerceAtLeast(0)
    }

    /** True for one letter or one picture, such as a macro that is only an emoji. */
    fun isOneSign(text: String) = text.isNotEmpty() && lengthOfLastSign(text) == text.length

    /** The last words with the spaces between and behind them. */
    fun lengthOfLastWords(text: CharSequence, words: Int): Int {
        var at = text.length
        repeat(words) {
            while (at > 0 && text[at - 1].isWhitespace()) at--
            while (at > 0 && !text[at - 1].isWhitespace()) at--
        }
        // The text may start in the middle of a picture, because only its end was read.
        if (at == 0 && text.isNotEmpty() && text[0].isLowSurrogate()) at = 1
        return text.length - at
    }

    /** The word right before the cursor. Empty after a space or a sign. */
    fun lastWord(text: CharSequence): String {
        var at = text.length
        while (at > 0 && (text[at - 1].isLetter() || text[at - 1].isApostrophe() && at > 1 && text[at - 2].isLetter())) at--
        return text.substring(at)
    }

    /** True for "word ", where a second space means a full stop. */
    fun isFinishedWord(text: CharSequence): Boolean {
        if (!text.endsWith(" ") || text.length < 2) return false
        val last = text[text.length - 2]
        return last.isLetterOrDigit() || last in "\"')]}%"
    }

    fun continuesWord(sign: Char) = sign.isLetterOrDigit() || sign.isApostrophe()

    private fun Char.isApostrophe() = this == '\'' || this == '’'
}
