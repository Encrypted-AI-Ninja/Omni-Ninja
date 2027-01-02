package com.example.ime

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A line of text inside the keyboard itself. Its own keys type into it just like into an app. */
internal class PromptLine(context: Context, private val onGo: () -> Unit) : BaseInputConnection(View(context), true) {
    var text by mutableStateOf("")
        private set

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

        override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit

        override fun afterTextChanged(line: Editable) {
            text = line.toString()
        }
    }

    init {
        editable.setSpan(watcher, 0, 0, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

    override fun getEditable(): Editable = super.getEditable()!!

    fun clear() {
        editable.delete(0, editable.length)
    }

    /** The undo button needs this. */
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int) = ExtractedText().also { it.text = text }

    override fun performEditorAction(action: Int): Boolean {
        onGo()
        return true
    }

    /** A key that the line has no use for, such as backspace at its start. It must not reach the app behind the keyboard. */
    override fun sendKeyEvent(event: KeyEvent?) = true

    /** Somebody who types into this line. */
    fun newTypist(settings: () -> KeyboardSettings, action: Int = EditorInfo.IME_ACTION_GO): Typist {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = action
            initialSelStart = 0
            initialSelEnd = 0
        }
        return Typist(this, info, settings)
    }
}
