package com.example.ime

import android.content.Context
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ears.Waiting

/** A short answer to a message that waits, typed right above the keys. The app of the message sends it, not this one. */
class Replies(private val context: Context, private val onSent: () -> Unit = {}, private val settings: () -> KeyboardSettings) {
    private val line = PromptLine(context) { send() }

    /** Who is being answered. */
    var to by mutableStateOf<Waiting?>(null)
        private set

    var typist by mutableStateOf(newTypist())
        private set

    /** What became of the last answer. */
    var news by mutableStateOf<String?>(null)
        private set

    val words get() = line.text

    fun answer(message: Waiting) {
        clear()
        to = message
        news = null
    }

    /** Puts one of the saved answers into the line. It can still be changed. */
    fun say(answer: String) {
        if (to != null && answer.isNotBlank()) typist.add(answer)
    }

    fun send() {
        val message = to ?: return
        if (words.isBlank()) return
        val isSent = message.answer(context, words.trim())
        news = if (isSent) "Sent to ${message.from}." else GONE
        if (isSent) onSent()
        clear()
    }

    /** Back to the list. */
    fun clear() {
        to = null
        line.clear()
        typist = newTypist()
    }

    fun reset() {
        clear()
        news = null
    }

    private fun newTypist() = line.newTypist(settings, EditorInfo.IME_ACTION_SEND)

    private companion object {
        const val GONE = "That message is gone, so nothing was sent."
    }
}
