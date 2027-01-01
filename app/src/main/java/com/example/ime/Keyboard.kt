package com.example.ime

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The keyboard without its looks: which keys are there and what they do. Android's keyboard service opens it on a text
 * field, and [KeyboardView] shows it.
 */
class Keyboard(context: Context, scope: CoroutineScope, private val phone: Phone) : KeyActions {

    /** What only the keyboard service can do. */
    interface Phone {
        /** A tick under the finger. */
        fun vibrate()

        fun openSettings()

        /** Shows the list of all keyboards on this phone. */
        fun chooseKeyboard()
    }

    private val savedSettings = SavedKeyboardSettings(context)

    var settings by mutableStateOf(savedSettings.now)
        private set

    private var macros by mutableStateOf(emptyList<Macro>())

    /** Types into the open text field. Null before the first field is opened. */
    var typist by mutableStateOf<Typist?>(null)
        private set

    var page by mutableStateOf(Page.Letters)
        private set

    /** The keys and the letters are hard to see while this is on. They still work. */
    var isStealth by mutableStateOf(false)
        private set

    // The keys are drawn from these. They only change when something really looks different.
    val rows by derivedStateOf { typist?.let { rowsOf(page, it.field) }.orEmpty() }
    val shift by derivedStateOf { typist?.shift ?: Shift.Off }
    val enterAction by derivedStateOf { typist?.field?.enterAction }
    val enterLabel by derivedStateOf { typist?.field?.enterLabel }

    /** True after a sign on one of the symbol pages. The next space leads back to the letters. */
    private var hasTypedSign = false

    init {
        scope.launch { savedSettings.changes.collect { settings = it } }
        scope.launch { Macros(context).all.collect { macros = it } }
    }

    // --- The text field ---

    /** @param isSameField true if the app only starts its field again, as some do after every letter */
    fun open(connection: InputConnection, info: EditorInfo, isSameField: Boolean = false) {
        val last = typist
        last?.leave()
        val next = Typist(connection, info, { settings })
        if (isSameField && last?.shift == Shift.Locked) next.lockShift()
        if (!isSameField || last == null || last.field.wantsNumbers != next.field.wantsNumbers) page = openingPage(next.field)
        typist = next
    }

    /** The app says where its cursor is. */
    fun cursorMoved(start: Int, end: Int) {
        typist?.cursorReported(start, end)
    }

    fun close() {
        typist?.leave()
    }

    // --- Keys ---

    override fun touched(key: Key) {
        if (settings.vibration) phone.vibrate()
    }

    override fun press(key: Key) {
        val typist = typist ?: return
        when (key) {
            is Key.Sign -> {
                typist.type(key.text)
                if (page in SIGNS && !key.text.single().isDigit()) hasTypedSign = true
                if (page in SIGNS && key.text == "'") page = Page.Letters
            }
            is Key.Macro -> typist.insert(macroText(key.number))
            is Key.Turn -> turnTo(key.page)
            Key.Shift -> typist.tapShift()
            Key.Backspace -> typist.backspace()
            Key.Space -> {
                typist.space()
                if (page in SIGNS && hasTypedSign) turnTo(Page.Letters)
            }
            Key.Enter -> {
                typist.enter()
                if (page in SIGNS) turnTo(Page.Letters)
            }
        }
    }

    override fun hold(key: Key): Boolean {
        val typist = typist ?: return false
        val macro = macroOn(key)
        when {
            key == Key.Backspace -> typist.deleteWord()
            key == HIDE -> isStealth = true
            key == SHOW && isStealth -> isStealth = false
            macro != null -> typist.insert(macro)
            else -> return false
        }
        touched(key)
        return true
    }

    /** For the moment when somebody looks over the user's shoulder. */
    override fun swipeLeft(): Boolean {
        if (!settings.swipePurge) return false
        typist?.purge()
        touched(Key.Backspace)
        return true
    }

    /** What holding this key types. */
    fun macroOn(key: Key): String? =
        if (key is Key.Sign) macros.find { it.letter.equals(key.text, ignoreCase = true) && it.text.isNotEmpty() }?.text else null

    fun macroText(number: Int) = macros.getOrNull(number)?.text.orEmpty()

    private fun turnTo(next: Page) {
        page = next
        hasTypedSign = false
    }

    // --- The strip above the keys ---

    fun undo() {
        typist?.undo()
    }

    fun redo() {
        typist?.redo()
    }

    fun openSettings() = phone.openSettings()

    fun chooseKeyboard() = phone.chooseKeyboard()

    companion object {
        /** Hold this key to hide the keyboard from curious eyes. */
        val HIDE = Key.Sign("1")

        /** Hold this key to see it again. */
        val SHOW = Key.Sign("2")

        private val SIGNS = setOf(Page.Symbols, Page.MoreSymbols)
    }
}
