package com.example.ime

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** What takes the place of the keys, or joins them. */
enum class Panel { None, Clips }

/**
 * The keyboard without its looks: which keys are there and what they do. Android's keyboard service opens it on a text
 * field, and [KeyboardView] shows it.
 */
class Keyboard(context: Context, private val scope: CoroutineScope, private val phone: Phone) : KeyActions {

    /** What only the keyboard service can do. */
    interface Phone {
        /** A tick under the finger. */
        fun vibrate()

        fun openSettings()

        /** Shows the list of all keyboards on this phone. */
        fun chooseKeyboard()
    }

    private val savedSettings = SavedKeyboardSettings(context)
    private val savedClips = Clips(context)
    private val speller = Speller(context, scope)
    private val lock = context.getSystemService(KeyguardManager::class.java)

    var settings by mutableStateOf(savedSettings.now)
        private set

    private var macros by mutableStateOf(emptyList<Macro>())

    /** What the user copied lately, newest first. */
    var clips by mutableStateOf(emptyList<String>())
        private set

    /** Types into the open text field. Null before the first field is opened. */
    var typist by mutableStateOf<Typist?>(null)
        private set

    var page by mutableStateOf(Page.Letters)
        private set

    var panel by mutableStateOf(Panel.None)
        private set

    /** Somebody else may be holding the phone. Clips and macros stay out of sight until it is unlocked. */
    var isLocked by mutableStateOf(false)
        private set

    private var isOpen = false

    /** Nothing is remembered, suggested or sent: in passwords, in private tabs, on a locked phone, before curious eyes. */
    private val isDiscreet get() = isStealth || isLocked || typist?.field?.isPrivate == true

    /** The keys and the letters are hard to see while this is on. They still work. */
    var isStealth by mutableStateOf(false)
        private set

    // The keys are drawn from these. They only change when something really looks different.
    val rows by derivedStateOf { typist?.let { rowsOf(page, it.field) }.orEmpty() }
    val shift by derivedStateOf { typist?.shift ?: Shift.Off }
    val enterAction by derivedStateOf { typist?.field?.enterAction }
    val enterLabel by derivedStateOf { typist?.field?.enterLabel }

    /** True once the letters stop coming. Otherwise suggestions would flash by while a word is being typed. */
    private var isPausing by mutableStateOf(false)

    /** Better spellings for the word at the cursor. They take the place of the tools. */
    val suggestions by derivedStateOf {
        val word = typist?.word.orEmpty()
        if (isPausing && settings.suggestions && !isDiscreet) speller.suggestionsFor(word) else emptyList()
    }

    /** True after a sign on one of the symbol pages. The next space leads back to the letters. */
    private var hasTypedSign = false

    init {
        scope.launch { savedSettings.changes.collect { settings = it } }
        scope.launch { Macros(context).all.collect { macros = it } }
        scope.launch { savedClips.all.collect { clips = it } }
        scope.launch { context.getSystemService(ClipboardManager::class.java).copies().collect { keepCopy(it) } }
        scope.launch { snapshotFlow { typist?.run { word to isWordFinished } }.collectLatest { checkWord() } }
    }

    // --- The text field ---

    /** @param isSameField true if the app only starts its field again, as some do after every letter */
    fun open(connection: InputConnection, info: EditorInfo, isSameField: Boolean = false) {
        val last = typist
        last?.leave()
        speller.forget()
        val next = Typist(connection, info, { settings }, speller)
        if (isSameField && last?.shift == Shift.Locked) next.lockShift()
        if (!isSameField || last == null || last.field.wantsNumbers != next.field.wantsNumbers) page = openingPage(next.field)
        if (!isSameField) panel = Panel.None
        typist = next
        isLocked = lock.isDeviceLocked
        isOpen = true
    }

    /** The app says where its cursor is. */
    fun cursorMoved(start: Int, end: Int) {
        typist?.cursorReported(start, end)
    }

    fun close() {
        typist?.leave()
        speller.forget()
        isOpen = false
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
            key == HIDE -> {
                isStealth = true
                panel = Panel.None
            }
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
        if (key is Key.Sign && !isLocked) macros.find { it.letter.equals(key.text, ignoreCase = true) && it.text.isNotEmpty() }?.text else null

    fun macroText(number: Int) = if (isLocked) "" else macros.getOrNull(number)?.text.orEmpty()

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

    // --- Spelling ---

    private suspend fun checkWord() {
        isPausing = false
        val typist = typist ?: return
        val isNeeded = settings.suggestions || settings.autoCorrect
        if (typist.word.isEmpty() || !isNeeded || isDiscreet) return
        speller.ask(typist.word)
        if (!typist.isWordFinished) delay(PAUSE)
        isPausing = true
    }

    fun useSuggestion(suggestion: String) {
        typist?.useSuggestion(suggestion)
    }

    /** Shows the tools again, until the next letter. */
    fun hideSuggestions() {
        isPausing = false
    }

    // --- Panels ---

    /** Opens a panel. The button of an open panel leads back to the keys. */
    fun show(next: Panel) {
        panel = if (panel == next) Panel.None else next
    }

    fun openSettings() = phone.openSettings()

    fun chooseKeyboard() = phone.chooseKeyboard()

    // --- Clips ---

    /** A text was copied in some app. */
    private suspend fun keepCopy(text: String) {
        val isSecret = isStealth || lock.isDeviceLocked || isOpen && isDiscreet
        if (settings.keepsClips && !isSecret) savedClips.add(text)
    }

    fun useClip(clip: String) {
        typist?.insert(clip)
        panel = Panel.None
    }

    fun deleteClip(clip: String) {
        scope.launch { savedClips.remove(clip) }
    }

    fun clearClips() {
        scope.launch { savedClips.clear() }
    }

    companion object {
        /** Hold this key to hide the keyboard from curious eyes. */
        val HIDE = Key.Sign("1")

        /** Hold this key to see it again. */
        val SHOW = Key.Sign("2")

        /** In milliseconds. Longer than most fingers need for the next letter. */
        private const val PAUSE = 600L

        private val SIGNS = setOf(Page.Symbols, Page.MoreSymbols)
    }
}
