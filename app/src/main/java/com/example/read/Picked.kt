package com.example.read

import android.content.Intent
import android.os.BadParcelableException

/**
 * A text that the user has highlighted in another app, or shared from there.
 *
 * @property mayReplace true if the other app takes a new text in its place
 * @property isOnlyAddress true if a browser has shared where the page is, and not what stands on it
 * @property isCutOff true if the end of it is probably missing
 */
class Picked(private val own: String, val mayReplace: Boolean = false, val isOnlyAddress: Boolean = false, val isCutOff: Boolean = false) {
    val words = own.trim()

    /** A new text for the same place. The spaces around it stay, or else it would stick to its neighbors. */
    fun inPlace(new: String) = own.takeWhile(Char::isWhitespace) + new + own.takeLastWhile(Char::isWhitespace)

    companion object {
        /** Android cuts a highlighted text off after so many letters. */
        private const val MOST = 100_000
        private val ADDRESS = Regex("https?://\\S+$")

        /** @param isAwaited true if the other app waits for a result */
        fun of(intent: Intent, isAwaited: Boolean): Picked {
            fun text(name: String) = try {
                intent.getCharSequenceExtra(name)?.toString().orEmpty()
            } catch (_: BadParcelableException) { // Something that only the other app knows.
                ""
            }
            if (intent.action == Intent.ACTION_PROCESS_TEXT) {
                val words = text(Intent.EXTRA_PROCESS_TEXT)
                val isCutOff = words.length >= MOST
                // A text that was cut off is not replaced. Its end would be gone.
                val mayReplace = isAwaited && !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) && words.isNotBlank() && !isCutOff
                return Picked(words, mayReplace, isCutOff = isCutOff)
            }
            val words = text(Intent.EXTRA_TEXT)
            val title = ADDRESS.find(words.trim())?.let { words.trim().take(it.range.first).trim() }
            return Picked(words, isOnlyAddress = title != null && title.length < 200 && '\n' !in title && title.lastOrNull() !in setOf('"', '”'))
        }
    }
}
