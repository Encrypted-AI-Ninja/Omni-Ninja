package com.example.ime

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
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
import com.example.data.SavedSwitch
import com.example.debug.DebugDrop
import com.example.debug.RoninDebugChopperWorker
import com.example.dictionary.VoiceCoach
import com.example.ears.Call
import com.example.ears.Unread
import com.example.ears.Waiting
import com.example.files.OrganizerActivity
import com.example.grab.CaptureActivity
import com.example.grab.Catch
import com.example.grab.Catches
import com.example.grab.SnipActivity
import com.example.grab.TextReader
import com.example.paper.PaperActivity
import com.example.voice.CypherLine
import com.example.voice.MemoRecorder
import com.example.voice.Talker
import com.example.voice.Voices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What takes the place of the keys, or joins them. */
enum class Panel { None, Clips, AiCore, Drawer, Review, Messages, Diagnostics }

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

        /** One of the lines that the user has recorded. Returns how long it takes in milliseconds, or zero if nothing is said. */
        fun say(line: CypherLine): Long = 0

        fun openSettings()

        /** Where the user puts their keys for the AIs and switches offline mode. */
        fun openAiSettings()

        /** Shows the list of all keyboards on this phone. */
        fun chooseKeyboard()

        /** Asks the user whether the app may use it. Only needed once. */
        fun askForMicrophone()

        /** Opens a screen of this app or of another one. The keyboard goes away by itself. */
        fun start(screen: Intent)

        /** Does the work while this app is in front of the one with the text field. Null if the user stops it. */
        suspend fun <T : Any> inFront(work: suspend () -> T): T?
    }

    private val savedSettings = SavedKeyboardSettings(context)
    private val incognito = SavedSwitch.incognito(context)
    private val savedClips = Clips(context)
    private val speller = Speller(context, scope)
    private val lock = context.getSystemService(KeyguardManager::class.java)
    private val clipboard = context.getSystemService(ClipboardManager::class.java)

    var settings by mutableStateOf(savedSettings.now)
        private set

    private var macros by mutableStateOf(emptyList<Macro>())

    /** What the user says when there is no time to type. */
    var quickAnswers by mutableStateOf(QuickAnswers.FIRST)
        private set

    /** Which of the three buttons has opened the messages. Null means that all of them are shown. */
    var comm by mutableStateOf<Comm?>(null)
        private set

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
    val review = Review(scope, brains, local)
    val replies = Replies(context, onSent = { say(CypherLine.Active) }) { settings }
    val recorder = MemoRecorder(context, scope, onShut = { notice = VAULT_SHUT })
    val live = Live(context, scope, recorder)
    val catches = Catches(context)
    private val voices = Voices.of(context)
    private var reading: Job? = null

    /** What the keys type into: the text field, the prompt of the AI panel, or the answer to a message. */
    val target by derivedStateOf {
        when {
            panel == Panel.AiCore && ai.state == AiCore.State.Asking -> ai.typist
            panel == Panel.Messages && replies.to != null -> replies.typist
            else -> typist
        }
    }

    /** Learns from what the user corrects after voice typing. */
    private val coach = VoiceCoach(context, scope, { typist }, { !isDiscreet }, {
        notice = it
        canUndoNotice = true
    })

    val dictation = Dictation(context, phone::askForMicrophone, coach) { target }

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
    private val isDiscreet get() = isStealth || isLocked || isIncognito || typist?.field?.isPrivate == true

    /** Whatever app it is: nothing is remembered, learned or sent while this is on. */
    var isIncognito by mutableStateOf(incognito.isOn)
        private set

    /** The user looks through the keyboard at what lies behind it. It works as always. */
    var isXRay by mutableStateOf(false)
        private set

    /** True if it stays like that without a finger on the button. */
    var isXRayLocked by mutableStateOf(false)
        private set

    /** How far the fuse on the space bar has burned down. Null while it is out. */
    var fuse by mutableStateOf<Float?>(null)
        private set

    /** Something the user has to know, such as why a button did nothing. */
    private var message by mutableStateOf<String?>(null)
    var notice: String?
        get() = message
        set(value) {
            message = value
            canUndoNotice = false
        }

    /** True if the message is about something that UNDO takes back. */
    var canUndoNotice by mutableStateOf(false)
        private set

    /** What was just taken or picked, and the words that were read from it. */
    var caught by mutableStateOf(emptyList<Catch>())
        private set
    var caughtWords by mutableStateOf<String?>(null)
        private set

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

    /** True if the keyboard was closed while the user recorded something. */
    private var hasCutMemo = false

    init {
        scope.launch { savedSettings.changes.collect { settings = it } }
        scope.launch { Macros(context).all.collect { macros = it } }
        scope.launch { QuickAnswers(context).all.collect { quickAnswers = it } }
        scope.launch { savedClips.all.collect { clips = it } }
        scope.launch { clipboard.copies().collect { keepCopy(it) } }
        scope.launch { catches.all.collect { caught = it } }
        scope.launch { catches.words.collect { caughtWords = it } }
        scope.launch { incognito.changes.collect { isIncognito = it } }
        // The phone's own AI works only for the app that is in front. This is how slot 4 gets there.
        brains.askPhone = { local.ask(it) }
        scope.launch { snapshotFlow { typist?.run { word to isWordFinished } }.collectLatest { checkWord() } }
    }

    // --- The text field ---

    /** True if the user has to do something in a panel that should still be there after the phone was turned or unfolded. */
    private fun isUnfinished(next: Typist) = when (panel) {
        Panel.Review -> review.source.isNotBlank() && review.source == next.wholeText()
        Panel.Messages -> replies.to != null
        else -> false
    }

    /** @param isSameField true if the app only starts its field again, as some do after every letter */
    fun open(connection: InputConnection, info: EditorInfo, isSameField: Boolean = false) {
        // Our own screen in front of the field. It has nothing to type into.
        if (isAway && info.packageName == context.packageName && info.inputType == InputType.TYPE_NULL) return
        dictation.stop()
        if (!isSameField) coach.leave(isGone = true)
        val last = typist
        last?.leave()
        speller.forget()
        val next = Typist(connection, info, { settings }, speller, remembers = { !isIncognito })
        if (isSameField && last?.shift == Shift.Locked) next.lockShift()
        if (!isSameField || last == null || last.field.wantsNumbers != next.field.wantsNumbers) page = openingPage(next.field)
        if (!isSameField) {
            if (!isAway && !isBack && !isUnfinished(next) || last?.field?.isSameAs(next.field) != true) {
                panel = Panel.None
                isBack = false
                ai.reset()
                review.reset()
                replies.reset()
            }
        }
        typist = next
        isLocked = lock.isDeviceLocked
        isOpen = true
        notice = if (hasCutMemo) MEMO_ENDED else null
        hasCutMemo = false
        live.look()
        if (!isSameField && !isBack) sayOnline(NOT_AGAIN)
    }

    /** When he last said that he is here. */
    private var lastOnline: Long? = null

    /** Not in front of every single text field. @param pause in milliseconds since the last time */
    private fun sayOnline(pause: Long) {
        val now = SystemClock.elapsedRealtime()
        if (lastOnline?.let { now - it < pause } == true) return
        if (say(CypherLine.Online) > 0) lastOnline = now
    }

    private fun say(line: CypherLine) = if (isDiscreet) 0 else phone.say(line)

    /** The app says where its cursor is. */
    fun cursorMoved(start: Int, end: Int) {
        val typist = typist ?: return
        val wasHearing = typist.isHearing
        typist.cursorReported(start, end)
        coach.moved()
        // The user tapped another place in the text. The rest of the sentence does not belong there.
        if (wasHearing && !typist.isHearing) dictation.stop()
    }

    fun close() {
        dictation.stop()
        coach.leave()
        typist?.leave()
        speller.forget()
        scope.launch { catches.clean() }
        val isAnswered = isBack && ai.state !is AiCore.State.Thinking
        if (!isAway && !isAnswered) {
            ai.stop()
            review.stop()
        }
        // A keyboard that is gone hears nothing.
        starting?.cancel()
        if (recorder.isOn) hasCutMemo = true
        recorder.stop()
        if (!isXRayLocked) isXRay = false
        fuse = null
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
        notice = null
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
                coach.check() // The app may send the text and empty the field.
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

    // --- The detonator ---

    override val isArmed get() = settings.detonator

    override fun fuse(burned: Float?) {
        fuse = burned
        if (burned != null) phone.feel(Touch.Fuse, settings)
    }

    /** Blows up what was typed and everything that only lives in memory. What is saved in the vault stays. */
    override fun detonate() {
        dictation.stop()
        reading?.cancel()
        voices.stop()
        if (panel != Panel.None) show(Panel.None)
        typist?.detonate()
        ai.reset()
        review.reset()
        replies.reset()
        speller.forget()
        coach.forget()
        catches.dropAll()
        clipboard.clip()?.texts().orEmpty().forEach { copy -> scope.launch { savedClips.forget(copy) } }
        clipboard.forgetCopy()
        hasTypedSign = false
        phone.feel(Touch.Boom, settings)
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

    /** One of the buttons in the strip or in the drawer. */
    fun use(tool: Tool) {
        notice = null
        when (tool) {
            Tool.Undo -> undo()
            Tool.Redo -> redo()
            Tool.Clipboard -> show(Panel.Clips)
            Tool.Voice -> startDictation()
            // Several paragraphs are easier to work on one by one.
            Tool.Ai -> {
                if (panel != Panel.AiCore && panel != Panel.Review) sayOnline(pause = 10_000)
                show(if (panel == Panel.Review) Panel.Review else if (panel != Panel.AiCore && hasParagraphs()) Panel.Review else Panel.AiCore)
            }
            Tool.Review -> show(Panel.Review)
            Tool.Messages -> {
                comm = null
                show(Panel.Messages)
            }
            Tool.Diagnostics -> show(Panel.Diagnostics)
            Tool.XRay -> {
                lockXRay(!isXRayLocked)
                if (isXRayLocked) say(CypherLine.Active)
            }
            Tool.ReadAloud -> readAloud()
            Tool.Recorder -> record()
            Tool.Speaker -> switchSpeaker()
            Tool.Incognito -> incognito.isOn = !isIncognito.also { if (!it) forgetNow() }
            Tool.Vpn -> live.openVpn()
            Tool.Camera -> go(CaptureActivity.intent(context, CaptureActivity.Source.Camera))
            Tool.Photos -> go(CaptureActivity.intent(context, CaptureActivity.Source.Photos))
            Tool.Attach -> go(CaptureActivity.intent(context, CaptureActivity.Source.Files))
            Tool.Snip -> go(SnipActivity.intent(context, wantsText = false))
            Tool.GrabText -> go(SnipActivity.intent(context, wantsText = true))
            Tool.Batch -> go(OrganizerActivity.intent(context, picksNow = true))
            Tool.Pdf -> savePdf()
            Tool.Settings -> openSettings()
            Tool.Keyboards -> chooseKeyboard()
        }
    }

    /** Another screen, such as one of Android's own pages. */
    fun openScreen(screen: Intent) = go(screen)

    private val speakerPhone = SpeakerPhone(context)

    /** During a call: everybody in the room hears it, or only the user again. */
    fun switchSpeaker() {
        scope.launch {
            when (speakerPhone.toggle()) {
                SpeakerPhone.Answer.Done -> say(CypherLine.Speaker)
                SpeakerPhone.Answer.NoCall -> notice = NO_CALL
                SpeakerPhone.Answer.Opened -> notice = SPEAKER_THERE
                SpeakerPhone.Answer.Refused -> notice = NO_SPEAKER
            }
        }
    }

    /** Takes a call that is marked as spam, or turns it down. */
    fun settle(call: Call, isTaken: Boolean) {
        if (isLocked) {
            notice = LOCKED
            return
        }
        // Once the call is on, the line would be too late.
        val line = say(if (isTaken) CypherLine.Stranger else CypherLine.Spam)
        scope.launch {
            if (isTaken) delay(line)
            if (!(if (isTaken) call.answer() else call.decline())) notice = CALL_GONE
        }
    }

    /** One of the buttons for texts, calls and mail. The button of what is open leads back to the keys. */
    fun open(next: Comm) {
        notice = null
        val isThere = panel == Panel.Messages
        // An answer that is half typed would be gone. BACK is for that.
        if (isThere && replies.to != null) return
        if (!isThere || comm == next) show(Panel.Messages)
        replies.reset()
        comm = next
        if (panel == Panel.Messages) say(CypherLine.Active)
    }

    /** Takes their notifications away. Returns false if Android did not let it. */
    fun clear(messages: List<Waiting>): Boolean = Unread.clear(messages).also { if (!it) notice = NOT_CLEARED }

    /** For an hour. Then Android shows them again. */
    fun snooze(messages: List<Waiting>) {
        notice = if (Unread.snooze(messages, HOUR)) SNOOZED else NOT_CLEARED
    }

    /** Writes the first saved answer to the newest text that can be answered. Sending it is another tap, so that no pocket does it. */
    fun quickAnswer() {
        val message = live.waiting.firstOrNull { it.kind in Comm.Texts.kinds && it.canAnswer }
        when {
            isLocked -> notice = LOCKED
            message == null -> notice = NO_TEXT
            else -> {
                if (panel != Panel.Messages) show(Panel.Messages)
                comm = Comm.Texts
                replies.answer(message)
                replies.say(quickAnswers.first())
            }
        }
    }

    /** Five files with everything about the last minutes, for the AIs to look at. Their notification leads to them. */
    fun makeDebugDrop() {
        notice = MAKING_DROP
        scope.launch {
            RoninDebugChopperWorker.announce(context, DebugDrop(context).chop())
            notice = DROP_READY
        }
    }

    /** Everything in Downloads goes straight into a plan. Nothing is moved before the user has seen it. */
    fun sortDownloads() = go(OrganizerActivity.forDownloads(context))

    private fun go(screen: Intent) {
        if (isLocked) {
            notice = LOCKED
            return
        }
        if (panel == Panel.Drawer) show(Panel.None)
        try {
            phone.start(screen)
        } catch (_: ActivityNotFoundException) {
            notice = NO_APP
        }
    }

    fun openApp(id: String) {
        context.packageManager.getLaunchIntentForPackage(id)?.let(::go)
    }

    fun closeNotice() {
        notice = null
    }

    fun undoNotice() {
        closeNotice()
        undo()
    }

    // --- Looking through ---

    fun holdXRay(isHeld: Boolean) {
        isXRay = isHeld || isXRayLocked
    }

    fun lockXRay(isLocked: Boolean) {
        isXRayLocked = isLocked
        isXRay = isLocked
    }

    // --- Incognito ---

    /** What the keyboard still has in its head when the shield goes up. */
    private fun forgetNow() {
        typist?.forgetHistory()
        speller.forget()
        coach.forget()
        ai.reset()
        review.reset()
    }

    // --- Sound ---

    /** Reads the selection or the whole text. The same button stops it. */
    fun readAloud() {
        if (live.isReading) return stopReading()
        val words = typist?.wholeText().orEmpty()
        when {
            isLocked -> notice = LOCKED
            typist?.field?.isPrivate == true -> notice = PRIVATE
            words.isBlank() -> notice = Review.NOTHING
            else -> read(words)
        }
    }

    private fun stopReading() {
        if (!live.isReading) return
        reading?.cancel()
        voices.stop()
    }

    /** @param staysHere true for words that go to nobody, such as the messages of others */
    fun read(words: String, staysHere: Boolean = false) {
        reading?.cancel()
        dictation.stop()
        if (voices.isOnCall) {
            notice = ON_CALL
            return
        }
        live.isReading = true
        val now = scope.launch { if (!voices.say(words, Talker.Reader, staysHere)) notice = NO_VOICE }
        reading = now
        // Not when the keyboard itself has ended: then nobody looks any more.
        now.invokeOnCompletion { if (reading === now && scope.isActive) live.isReading = false }
    }

    /** Waits until the line is over that says so. The memo should not begin with it. */
    private var starting: Job? = null

    /** The red button. */
    fun record() {
        when {
            starting?.isActive == true -> starting?.cancel()
            recorder.isOn -> recorder.stop()
            isLocked -> notice = LOCKED
            !recorder.mayListen() -> phone.askForMicrophone()
            else -> {
                dictation.stop()
                voices.stop()
                val line = say(CypherLine.Recording)
                if (line == 0L) startRecorder() else starting = scope.launch {
                    notice = ABOUT_TO_RECORD
                    try {
                        delay(line)
                    } finally {
                        if (notice == ABOUT_TO_RECORD) notice = null
                    }
                    startRecorder()
                }
            }
        }
    }

    private fun startRecorder() {
        if (!recorder.start()) notice = BUSY_MICROPHONE
    }

    // --- Pictures, files and paper ---

    /** Puts what was caught into the text field. Where the field doesn't take it, Android's share window opens with the app on top. */
    fun sendCaught() {
        val left = caught.filterNot { typist?.attach(it.uri, it.name, it.type) == true }
        if (left.isNotEmpty() && !Catches.share(context, left, typist?.field?.app?.takeIf { it != context.packageName })) notice = NO_TAKER
        catches.release()
    }

    fun shareCaught() {
        Catches.share(context, caught)
        catches.release()
    }

    fun dropCaught() {
        caught.forEach(catches::drop)
        catches.dropWords()
    }

    /** Reads the words in the pictures, on this phone. */
    fun readCaught() {
        notice = READING
        scope.launch {
            val found = caught.mapNotNull { it.preview(READABLE) }.map { TextReader.of(context).read(it) }
            notice = if (found.all { it == null }) CANT_READ else if (found.all { it.isNullOrBlank() }) NO_WORDS else null
            if (found.any { !it.isNullOrBlank() }) {
                caught.forEach(catches::drop)
                catches.add(found.filterNot { it.isNullOrBlank() }.joinToString("\n\n"))
            }
        }
    }

    fun insertCaughtWords() {
        typist?.insert(caughtWords ?: return)
        catches.dropWords()
    }

    private fun savePdf() {
        val pictures = caught.filter { it.isPicture }
        val words = typist?.wholeText().orEmpty()
        when {
            pictures.isNotEmpty() -> go(Intent(context, PaperActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(pictures.map { it.uri })))
            typist?.field?.isPrivate == true -> notice = PRIVATE
            words.isBlank() -> notice = Review.NOTHING
            else -> go(PaperActivity.intent(context, words))
        }
    }

    fun undo() {
        target?.undo()
    }

    fun redo() {
        target?.redo()
    }

    /** Listens and types what the user says. The words go where the keys type, so a panel that hides the keys closes. */
    fun startDictation() {
        if (recorder.isOn) {
            notice = RECORDING
            return
        }
        // Or else the phone types what it is reading.
        stopReading()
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
        if (panel == Panel.Review) review.open(typist?.wholeText().orEmpty().takeIf { whyNotAsk() == null }.orEmpty(), whyNotAsk()) else review.stop()
        if (panel != Panel.Messages) replies.reset()
        target?.let { turnTo(openingPage(it.field)) }
    }

    private fun openAi() {
        val problem = whyNotAsk()
        ai.open(if (problem == null) typist?.textToWorkOn().orEmpty() else "", problem)
    }

    private fun hasParagraphs() = whyNotAsk() == null && Review.count(typist?.wholeText().orEmpty()) > 1

    private fun whyNotAsk(): String? = when {
        isLocked -> AiCore.LOCKED
        isStealth -> AiCore.HIDDEN
        isIncognito -> AiCore.INCOGNITO
        typist?.field?.isPrivate == true -> AiCore.PRIVATE
        else -> null
    }

    fun insertAnswer() {
        val answer = ai.state as? AiCore.State.Answer ?: return
        coach.check()
        typist?.add(answer.text)
        coach.answered(ai.source, answer.text, ai.isVoiceFix)
        leaveAi()
    }

    fun replaceWithAnswer() {
        val answer = ai.state as? AiCore.State.Answer ?: return
        coach.check()
        if (typist?.replace(ai.source, answer.text) != true) return ai.noteTextChanged()
        coach.answered(ai.source, answer.text, ai.isVoiceFix)
        leaveAi()
    }

    /** Puts the checked paragraphs in the place of the old ones. */
    fun replaceWithReview() {
        coach.check()
        if (typist?.replaceWhole(review.source, review.result) != true) return review.noteTextChanged()
        coach.answered(review.source, review.result, isVoiceFix = false)
        show(Panel.None)
        review.reset()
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
        val isSecret = isStealth || isIncognito || lock.isDeviceLocked || isOpen && isDiscreet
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

        /** In pixels: the shorter side of a picture whose words are to be read. */
        private const val READABLE = 1_100

        /** In milliseconds: how long he stays silent when the keyboard comes and goes. */
        const val NOT_AGAIN = 5 * 60_000L
        const val ABOUT_TO_RECORD = "Recording starts right after this. Tap again to call it off."
        const val RECORDING = "The red recorder has the microphone. Stop it first."
        const val ON_CALL = "You are on a call, and the others would hear it. I read it to you afterwards."
        const val VAULT_SHUT = "The vault did not open, so nothing was recorded. Try it once more."
        const val MEMO_ENDED = "The keyboard was closed, so the memo ended there. What was said until then is in your vault."
        const val LOCKED = "Unlock the phone first."
        private const val HOUR = 3_600_000L
        const val SNOOZED = "Snoozed. They come back in an hour."
        const val NOT_CLEARED = "Android did not let me do that. Open the app that sent it."
        const val NO_APP = "No app on this phone does that."
        const val NO_CALL = "You are not on a call right now."
        const val SPEAKER_THERE = "Your phone app keeps that button to itself. Here is your call: tap Speaker there."
        const val NO_SPEAKER = "Your phone app does not let me switch the speaker. Tap Speaker on the screen of the call."
        const val CALL_GONE = "That call is over."
        const val NO_TEXT = "No text is waiting that can be answered from here."
        private const val MAKING_DROP = "Packing the debug drop..."
        private const val DROP_READY = "The debug drop is ready. Its notification leads to it."
        const val PRIVATE = "This is a private field. It is not read aloud, printed or sent."
        private const val NO_VOICE = "This phone has no voice. Android's settings for text-to-speech can install one."
        private const val BUSY_MICROPHONE = "The microphone is busy. Is another app using it?"
        private const val NO_TAKER = "No app on this phone takes that."
        private const val READING = "Reading the words in it..."
        const val NO_WORDS = "I can't see any words in there."
        private const val CANT_READ = "Reading pictures does not work on this phone."
    }
}
