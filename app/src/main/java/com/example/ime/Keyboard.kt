package com.example.ime

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.example.data.Brains
import com.example.data.LocalBrain
import com.example.data.LocalModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** What takes the place of the keys, or joins them. */
enum class Panel { None, Clips, AiCore }

/**
 * The keyboard without its looks: which keys are there and what they do. Android's keyboard service opens it on a text
 * field, and [KeyboardView] shows it.
 */
class Keyboard(
    private val context: Context,
    private val scope: CoroutineScope,
    private val phone: Phone,
    brains: Brains = Brains(context),
    localModel: LocalModel? = LocalModel.ofThisPhone(context),
) : KeyActions {

    /** What only the keyboard service can do. */
    interface Phone {
        /** What can be heard and felt when the user touches something. */
        fun feel(touch: Touch, settings: KeyboardSettings)

        fun openSettings()

        /** Where the user puts their keys for the AIs and switches offline mode. */
        fun openAiSettings()

        /** Shows the list of all keyboards on this phone. */
        fun chooseKeyboard()

        /** Asks the user whether the app may use it. Only needed once. */
        fun askForMicrophone()

        /** Does the work while this app is in front of the one with the text field. Null if the user stops it. */
        suspend fun <T : Any> inFront(work: suspend () -> T): T?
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

    private val local = LocalBrain(context, localModel) {
        isAway = true
        try {
            phone.inFront(it)
        } finally {
            isAway = false
            isBack = true
        }
    }

    val ai = AiCore(context, scope, brains, local) { settings }

    /** What the keys type into: the text field, or the prompt of the AI panel. */
    val target by derivedStateOf { if (panel == Panel.AiCore && ai.state == AiCore.State.Asking) ai.typist else typist }

    val dictation = Dictation(context, phone::askForMicrophone) { target }

    /** What the password manager offers for this field. */
    val logins = Logins(context)

    var page by mutableStateOf(Page.Letters)
        private set

    var panel by mutableStateOf(Panel.None)
        private set

    /** Somebody else may be holding the phone. Clips and macros stay out of sight until it is unlocked. */
    var isLocked by mutableStateOf(false)
        private set

    private var isOpen = false

    /** True while our own screen is in front of the text field, because the phone's own AI wants that. The field comes back. */
    private var isAway = false

    /**
     * True from then on until the user goes on. Android may open and close the field more than once on the way back, and the
     * answer has to outlast that.
     */
    private var isBack = false

    /** Nothing is remembered, suggested or sent: in passwords, in private tabs, on a locked phone, before curious eyes. */
    private val isDiscreet get() = isStealth || isLocked || typist?.field?.isPrivate == true

    /** The keys and the letters are hard to see while this is on. They still work. */
    var isStealth by mutableStateOf(false)
        private set

    // The keys are drawn from these. They only change when something really looks different.
    val rows by derivedStateOf { target?.let { rowsOf(page, it.field) }.orEmpty() }
    val shift by derivedStateOf { target?.shift ?: Shift.Off }
    val enterAction by derivedStateOf { target?.field?.enterAction }
    val enterLabel by derivedStateOf { target?.field?.enterLabel }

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
        // Our own screen in front of the field. It has nothing to type into.
        if (isAway && info.packageName == context.packageName && info.inputType == InputType.TYPE_NULL) return
        dictation.stop()
        val last = typist
        last?.leave()
        speller.forget()
        val next = Typist(connection, info, { settings }, speller)
        if (isSameField && last?.shift == Shift.Locked) next.lockShift()
        if (!isSameField || last == null || last.field.wantsNumbers != next.field.wantsNumbers) page = openingPage(next.field)
        if (!isSameField) {
            if (!isAway && !isBack || last?.field?.isSameAs(next.field) != true) {
                panel = Panel.None
                isBack = false
                ai.reset()
            }
        }
        typist = next
        isLocked = lock.isDeviceLocked
        isOpen = true
    }

    /** The app says where its cursor is. */
    fun cursorMoved(start: Int, end: Int) {
        val typist = typist ?: return
        val wasHearing = typist.isHearing
        typist.cursorReported(start, end)
        // The user tapped another place in the text. The rest of the sentence does not belong there.
        if (wasHearing && !typist.isHearing) dictation.stop()
    }

    fun close() {
        dictation.stop()
        typist?.leave()
        speller.forget()
        val isAnswered = isBack && ai.state !is AiCore.State.Thinking
        if (!isAway && !isAnswered) ai.stop()
        logins.clear()
        isOpen = false
    }

    // --- Keys ---

    override fun touched(key: Key) {
        phone.feel(
            when (key) {
                Key.Space -> Touch.Space
                Key.Enter -> Touch.Enter
                Key.Backspace -> Touch.Erase
                else -> Touch.Letter
            },
            settings,
        )
    }

    override fun press(key: Key) {
        val typist = target ?: return
        dictation.stop()
        isBack = false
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
        val typist = target ?: return false
        val macro = macroOn(key)
        dictation.stop()
        when {
            key == Key.Backspace -> typist.deleteWord()
            key == HIDE -> {
                isStealth = true
                show(Panel.None)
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
        dictation.stop()
        target?.purge()
        phone.feel(Touch.Star, settings)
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
        target?.undo()
    }

    fun redo() {
        target?.redo()
    }

    /** Listens and types what the user says. The words go where the keys type, so a panel that hides the keys closes. */
    fun startDictation() {
        if (panel != Panel.None && target === typist) show(Panel.None)
        dictation.start()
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
        dictation.stop()
        isBack = false
        panel = if (panel == next) Panel.None else next
        if (panel == Panel.AiCore) openAi() else ai.stop()
        target?.let { turnTo(openingPage(it.field)) }
    }

    private fun openAi() {
        val problem = whyNotAsk()
        ai.open(if (problem == null) typist?.textToWorkOn().orEmpty() else "", problem)
    }

    private fun whyNotAsk(): String? = when {
        isLocked -> AiCore.LOCKED
        isStealth -> AiCore.HIDDEN
        typist?.field?.isPrivate == true -> AiCore.PRIVATE
        else -> null
    }

    fun insertAnswer() {
        val answer = ai.state as? AiCore.State.Answer ?: return
        typist?.add(answer.text)
        leaveAi()
    }

    fun replaceWithAnswer() {
        val answer = ai.state as? AiCore.State.Answer ?: return
        if (typist?.replace(ai.source, answer.text) == true) leaveAi() else ai.noteTextChanged()
    }

    private fun leaveAi() {
        show(Panel.None)
        ai.reset()
    }

    fun openSettings() = phone.openSettings()

    fun openAiSettings() = phone.openAiSettings()

    fun chooseKeyboard() = phone.chooseKeyboard()

    // --- Clips ---

    /** A text was copied in some app. */
    private suspend fun keepCopy(text: String) {
        val isSecret = isStealth || lock.isDeviceLocked || isOpen && isDiscreet
        if (settings.keepsClips && !isSecret) savedClips.add(text)
    }

    fun useClip(clip: String) {
        typist?.insert(clip)
        show(Panel.None)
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
