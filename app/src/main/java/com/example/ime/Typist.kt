package com.example.ime

import android.content.ClipDescription
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat

enum class Shift { Off, Once, Locked }

/** Spoken words in the text: where they begin, or -1 if the app doesn't say, and what they took the place of. */
class Said(val at: Int, val removed: String, val text: String)

/**
 * Types into one text field. Every change the keyboard makes to a text goes through here. The next
 * field gets a typist of its own, so that nothing is carried over from one app to another.
 *
 * @param spelling knows the right spelling of a typo. Null where nothing may be corrected.
 */
class Typist(
    private val connection: InputConnection,
    info: EditorInfo,
    private val settings: () -> KeyboardSettings,
    private val spelling: Spelling? = null,
    private val now: () -> Long = SystemClock::uptimeMillis,
    /** False while nothing may be remembered, not even for the undo button. */
    private val remembers: () -> Boolean = { true },
) {
    private val info = info
    val field = Field(info)

    var shift by mutableStateOf(Shift.Off)
        private set

    /** The word at the cursor, with or without a space after it. Empty in the middle of a word and in passwords. */
    var word by mutableStateOf("")
        private set

    /** True if a space follows the word at the cursor. */
    var isWordFinished by mutableStateOf(false)
        private set

    private val history = EditHistory()
    val canUndo get() = history.canUndo
    val canRedo get() = history.canRedo

    /** Where the cursor is as far as the keyboard knows. The app's own reports come later. */
    private var start = minOf(info.initialSelStart, info.initialSelEnd)
    private var end = if (start < 0) start else maxOf(info.initialSelStart, info.initialSelEnd)
    private val hasSelection get() = start != end

    /** Where the cursor or the selection begins, or -1 if the app doesn't say. */
    val cursor get() = start

    /** Where the keyboard's own changes put the cursor, as long as the app has not reported it. */
    private val expected = ArrayDeque<Int>()

    private var shiftTappedAt = NEVER
    private var isShiftByHand = false
    private var spacedAt = NEVER
    private var correction: Correction? = null
    private var hasSpareSpace = false
    private var heard: Heard? = null

    private val handler = Handler(Looper.getMainLooper())
    private val look = Runnable { lookAround() }

    init {
        connection.finishComposingText()
        lookAround()
    }

    // --- Keys ---

    fun cased(text: String) = if (shift == Shift.Off) text else text.uppercase()

    /** A letter, a digit, a sign or an emoji. */
    fun type(key: String) {
        val text = cased(key)
        if (!TextRules.continuesWord(text.first())) correctLastWord()
        if (hasSpareSpace && text in CLOSING_SIGNS) change(" ", text) else change("", text, isSmall = true)
        if (shift == Shift.Once) shift = Shift.Off
        isShiftByHand = false
        forget()
    }

    fun space() {
        val isDoubleTap = now() - spacedAt < DOUBLE_TAP
        if (isDoubleTap && settings().doubleSpacePeriod && TextRules.isFinishedWord(textBefore())) {
            change(" ", ". ")
            forget()
        } else {
            correctLastWord()
            change("", " ", isSmall = true)
            hasSpareSpace = false
            spacedAt = now()
        }
    }

    fun enter() {
        correctLastWord()
        val action = field.enterAction
        when {
            action != null -> connection.performEditorAction(action)
            field.isMultiLine -> change("", "\n", isSmall = true)
            else -> press(KeyEvent.KEYCODE_ENTER)
        }
        forget()
    }

    fun tapShift() {
        val isDoubleTap = now() - shiftTappedAt < DOUBLE_TAP
        shiftTappedAt = now()
        isShiftByHand = true
        shift = when {
            shift == Shift.Locked -> Shift.Off
            isDoubleTap -> Shift.Locked
            shift == Shift.Once -> Shift.Off
            else -> Shift.Once
        }
    }

    fun lockShift() {
        shift = Shift.Locked
    }

    fun backspace() {
        val before = textBefore()
        val corrected = correction
        when {
            hasSelection -> change(selectedText(), "")
            before.isEmpty() || field.isBareKeys -> press(KeyEvent.KEYCODE_DEL)
            corrected != null && before.endsWith(corrected.after) -> {
                spelling?.keep(corrected.word)
                change(corrected.after, corrected.before)
            }
            else -> delete(before, TextRules.lengthOfLastSign(before), isSmall = true)
        }
        forget()
    }

    fun deleteWord() = deleteWords(1, isSmall = true)

    /** For the moment when somebody looks over the user's shoulder. */
    fun purge() = deleteWords(5, isSmall = false)

    // --- Ready-made text ---

    /** Puts a text in exactly as it is: a macro, a clip or an answer from an AI. */
    fun insert(text: String) {
        change("", text)
        forget()
    }

    /** Adds a text behind the selection or the cursor, apart from what stands there already. */
    fun add(text: String) {
        if (hasSelection) {
            connection.setSelection(end, end)
            cursorMovedTo(end)
        }
        val before = textBefore()
        val gap = if (before.isEmpty() || before.last().isWhitespace()) "" else if (field.isMultiLine) "\n" else " "
        insert(gap + text)
    }

    /** Puts a better spelling in the place of the word at the cursor. */
    fun useSuggestion(suggestion: String) {
        val before = textBefore()
        val space = if (before.endsWith(" ")) " " else ""
        change(TextRules.lastWord(before.removeSuffix(space)) + space, "$suggestion ")
        forget()
        hasSpareSpace = true
    }

    // --- Spoken words ---

    /** True in the middle of a spoken sentence. */
    val isHearing get() = heard != null

    /**
     * Shows [words] while they are still being spoken. The next call puts its own in their place.
     *
     * @param asHeard what the speech service wrote, if the dictionary knew better. The undo button brings it back first
     */
    fun hear(words: String, isFinal: Boolean = false, asHeard: String = words): Said {
        val now = heard ?: startHearing().also { heard = it }
        now.text = now.cased(words)
        now.asHeard = now.cased(asHeard)
        if (isFinal) {
            connection.commitText(now.text, 1)
            noteHeard(now)
        } else {
            connection.setComposingText(now.text, 1)
            cursorMovedTo(now.end)
        }
        return Said(now.at, now.removed, now.text)
    }

    /** Takes back what is being spoken, because it was only noise. The undo button brings it. */
    fun dropHeard(words: String) {
        val now = heard ?: startHearing()
        heard = null
        connection.commitText(now.removed, 1)
        cursorMovedTo(if (now.at < 0) -1 else now.at + now.removed.length)
        remember(Edit(now.at, now.cased(words), now.removed), isSmall = false)
        forget()
        lookSoon()
    }

    /** Keeps what was heard so far. */
    fun stopHearing() {
        val last = heard ?: return
        connection.finishComposingText()
        noteHeard(last)
    }

    private fun startHearing(): Heard {
        val before = textBefore()
        val isJoined = before.isEmpty() || before.last().isWhitespace() || before.last() in "([\"'“‘"
        val lead = if (isJoined) "" else " "
        return Heard(start, if (hasSelection) selectedText() else "", lead, isCapitalDue(before + lead))
    }

    private fun noteHeard(words: Heard) {
        heard = null
        cursorMovedTo(words.end)
        remember(Edit(words.at, words.removed, words.asHeard), isSmall = false)
        if (words.text != words.asHeard) remember(Edit(words.at, words.asHeard, words.text), isSmall = false)
        forget()
        lookSoon()
    }

    // --- Text for the AI ---

    /** The selection, or else the text before the cursor as far as a page goes. */
    fun textToWorkOn(): String {
        if (hasSelection) return selectedText()
        val before = connection.getTextBeforeCursor(PAGE, 0)?.toString().orEmpty()
        if (before.length < PAGE) return before
        return before.dropWhile { !it.isWhitespace() }.trimStart()
    }

    /** Puts [new] in the place of [old]. Does nothing if [old] is not at the cursor any more. */
    fun replace(old: String, new: String): Boolean {
        val isThere = if (hasSelection) selectedText() == old else connection.getTextBeforeCursor(old.length, 0)?.toString() == old
        if (isThere) change(old, new)
        forget()
        return isThere
    }

    /** The selection, or else the whole text of the field as far as the app hands it out. */
    fun wholeText(): String {
        if (hasSelection) return selectedText()
        return all() ?: textToWorkOn()
    }

    /** Puts [new] in the place of what [wholeText] said. Does nothing if something else stands there now. */
    fun replaceWhole(old: String, new: String): Boolean {
        if (hasSelection || all() != old) return replace(old, new)
        connection.beginBatchEdit()
        connection.setSelection(0, old.length)
        start = 0
        end = old.length
        change("", new)
        connection.endBatchEdit()
        forget()
        return true
    }

    /** The whole text of the field. Null if it is very long or the app keeps it to itself. */
    fun all(): String? {
        val seen = connection.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = BOOK }, 0) ?: return null
        return seen.text?.toString()?.takeIf { seen.startOffset == 0 && it.length < BOOK }
    }

    // --- Other things than text ---

    fun takes(type: String) = EditorInfoCompat.getContentMimeTypes(info).any { ClipDescription.compareMimeTypes(type, it) }

    /** Hands a picture or a file over to the app. Returns false if this field does not take it. */
    fun attach(uri: Uri, name: String, type: String): Boolean {
        if (!takes(type)) return false
        val content = InputContentInfoCompat(uri, ClipDescription(name, arrayOf(type)), null)
        return InputConnectionCompat.commitContent(connection, info, content, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
    }

    /** Blows up everything in the field. Nothing brings it back. */
    fun detonate() {
        stopHearing()
        connection.beginBatchEdit()
        connection.finishComposingText()
        if (hasSelection) connection.commitText("", 1)
        connection.deleteSurroundingText(EVERYTHING, EVERYTHING)
        connection.endBatchEdit()
        history.clear()
        cursorMovedTo(0)
        forget()
        lookSoon()
    }

    // --- Undo ---

    private fun remember(edit: Edit, isSmall: Boolean) {
        if (!field.isPassword && remembers()) history.add(edit, isSmall)
    }

    fun forgetHistory() = history.clear()

    fun undo() {
        stopHearing()
        val edit = history.next ?: return
        if (swap(edit, edit.added, edit.removed)) history.undid() else history.clear()
        forget()
    }

    fun redo() {
        val edit = history.nextRedo ?: return
        if (swap(edit, edit.removed, edit.added)) history.redid() else history.clear()
        forget()
    }

    // --- The cursor ---

    /** The app says where the cursor is. That is old news for everything typed by this keyboard. */
    fun cursorReported(newStart: Int, newEnd: Int) {
        val first = minOf(newStart, newEnd)
        val last = maxOf(newStart, newEnd)
        if (first == start && last == end) {
            expected.clear()
        } else if (first == last && first in expected) {
            while (expected.removeFirst() != first) Unit
        } else {
            expected.clear()
            start = first
            end = last
            isShiftByHand = false
            stopHearing()
            forget()
            lookSoon()
        }
    }

    /** Call this when the keyboard leaves the field. */
    fun leave() = handler.removeCallbacks(look)

    // --- How it is done ---

    private fun textBefore() = connection.getTextBeforeCursor(LOOK_BACK, 0)?.toString().orEmpty()

    private fun selectedText() = connection.getSelectedText(0)?.toString().orEmpty()

    /** Replaces [old], which stands right before the cursor, or else the selection. */
    private fun change(old: String, new: String, isSmall: Boolean = false, context: String = "") {
        if (old.isEmpty() && new.isEmpty() && !hasSelection) return
        stopHearing()
        val removed = if (hasSelection) selectedText() else old
        val at = if (start < 0) -1 else if (hasSelection) start else (start - old.length).coerceAtLeast(0)

        connection.beginBatchEdit()
        if (!hasSelection && old.isNotEmpty()) connection.deleteSurroundingText(old.length, 0)
        if (hasSelection || new.isNotEmpty()) connection.commitText(new, 1)
        connection.endBatchEdit()

        cursorMovedTo(if (at < 0) -1 else at + new.length)
        remember(Edit(at, removed, new, context), isSmall)
        lookSoon()
    }

    private fun delete(before: String, length: Int, isSmall: Boolean) {
        val context = before.dropLast(length).takeLast(CONTEXT)
        change(before.takeLast(length), "", isSmall, context)
    }

    private fun deleteWords(count: Int, isSmall: Boolean) {
        val before = textBefore()
        when {
            hasSelection -> change(selectedText(), "")
            before.isEmpty() || field.isBareKeys -> press(KeyEvent.KEYCODE_DEL)
            else -> delete(before, TextRules.lengthOfLastWords(before, count), isSmall)
        }
        forget()
    }

    /** Puts [new] in the place of [old]. Changes nothing and returns false if [old] is not there. */
    private fun swap(edit: Edit, old: String, new: String): Boolean {
        val known = edit.context + old
        if (edit.at < 0) {
            if (hasSelection || !textBefore().endsWith(known)) return false
            connection.beginBatchEdit()
            connection.deleteSurroundingText(old.length, 0)
            connection.commitText(new, 1)
            connection.endBatchEdit()
            return true
        }
        val all = connection.getExtractedText(ExtractedTextRequest(), 0) ?: return false
        val text = all.text ?: return false
        val from = edit.at - edit.context.length - all.startOffset
        if (from < 0 || !text.regionMatches(from, known, 0, known.length)) return false

        connection.beginBatchEdit()
        connection.setSelection(edit.at, edit.at + old.length)
        connection.commitText(new, 1)
        connection.endBatchEdit()
        cursorMovedTo(edit.at + new.length)
        lookSoon()
        return true
    }

    private fun correctLastWord() {
        if (!settings().autoCorrect || !field.hasWords || hasSelection) return
        val word = TextRules.lastWord(textBefore())
        if (word.isEmpty()) return
        val better = spelling?.correctionFor(word) ?: return
        change(word, better)
        correction = Correction(word, better)
    }

    private fun cursorMovedTo(position: Int) {
        start = position
        end = position
        expected += position
        if (expected.size > 100) expected.removeFirst()
    }

    private fun lookSoon() {
        handler.removeCallbacks(look)
        handler.post(look)
    }

    /** Is a capital due, and which word is being typed? */
    private fun lookAround() {
        val before = connection.getTextBeforeCursor(LOOK_BACK, 0) ?: return
        val isInsideWord = connection.getTextAfterCursor(1, 0)?.firstOrNull()?.let(TextRules::continuesWord) ?: false
        isWordFinished = before.endsWith(" ")
        word = if (field.hasWords && !isInsideWord && !hasSelection) TextRules.lastWord(before.removeSuffix(" ")) else ""
        if (shift != Shift.Locked && !isShiftByHand) {
            shift = if (isCapitalDue(before)) Shift.Once else Shift.Off
        }
    }

    private fun isCapitalDue(before: CharSequence) =
        settings().autoCapitals && TextUtils.getCapsMode(before, before.length, field.capitals) != 0

    private fun press(key: Int) {
        val time = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
            connection.sendKeyEvent(KeyEvent(time, time, action, key, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
        }
        lookSoon()
    }

    /** These last only until the next key. */
    private fun forget() {
        shiftTappedAt = NEVER
        spacedAt = NEVER
        hasSpareSpace = false
        correction = null
    }

    /** A word and the spelling that took its place, with the sign that was typed after it. */
    private class Correction(val word: String, better: String) {
        val before = "$word "
        val after = "$better "
    }

    /** Words that are being spoken, and what they took the place of. */
    private class Heard(val at: Int, val removed: String, val lead: String, val isCapital: Boolean) {
        var text = ""
        var asHeard = ""

        fun cased(words: String) = lead + if (isCapital) words.replaceFirstChar(Char::uppercase) else words

        val end get() = if (at < 0) -1 else at + text.length
    }

    private companion object {
        const val LOOK_BACK = 150
        const val PAGE = 3_000
        const val CONTEXT = 16
        const val BOOK = 30_000
        const val EVERYTHING = 200_000
        const val DOUBLE_TAP = 500
        const val NEVER = Long.MIN_VALUE / 2
        const val CLOSING_SIGNS = ".,!?;:)"
    }
}
