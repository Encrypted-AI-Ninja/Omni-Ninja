package com.example.dictionary

import android.content.Context
import android.view.inputmethod.EditorInfo
import com.example.ime.Said
import com.example.ime.Typist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Stands between the speech service and the text field. It puts in what the dictionary knows better, leaves out noise, and learns from
 * what the user changes afterwards. What was said is only remembered until the user leaves the field, and only in memory.
 *
 * @param typist who types into the text field of the app
 * @param mayLearn false in private places
 * @param tell shows the user a short message
 */
class VoiceCoach(
    context: Context,
    private val scope: CoroutineScope,
    private val typist: () -> Typist?,
    private val mayLearn: () -> Boolean,
    private val tell: (String) -> Unit,
) {
    private val dictionary = LivingDictionary(context)
    private val learns = LivingDictionary.learns(context)
    private val applies = LivingDictionary.applies(context)
    private val dropsNoise = LivingDictionary.dropsNoise(context)

    private var book = Book.FIRST
    private var fixer = Fixer(book)

    private val lesson = Lesson()

    /** What came of this lesson so far. */
    private var told = emptyList<Finding>()

    /** The text before the sentence that is being spoken, and what was heard of it so far. */
    private var before: String? = null
    private var unfinished: Said? = null

    /** The text as it was last seen. An app that sends it empties its field. */
    private var seen: String? = null

    /** Noise that was left out, and how often it stood in the text at that time. */
    private val dropped = mutableMapOf<String, Int>()
    private var waiting: Job? = null

    private class Notes(val findings: List<Finding>, val by: By, val mistaken: List<Finding>, val backAgain: List<String>)

    /** One after the other, so that a correction can't overtake the one before it. */
    private val notes = Channel<Notes>(Channel.UNLIMITED)

    init {
        scope.launch {
            dictionary.book.collect {
                book = it
                fixer = Fixer(it)
            }
        }
        scope.launch {
            for (note in notes) withContext(NonCancellable) {
                dictionary.learn(note.findings, note.by, note.mistaken)
                // The user wants this line after all. Losing real words is worse than keeping noise.
                for (line in note.backAgain) dictionary.switchNoise(line, isOn = false)
            }
        }
    }

    /** The speech service has understood something. */
    fun hear(typist: Typist, words: String, isFinal: Boolean) {
        val isField = typist === this.typist()
        if (!typist.isHearing && isField) begin(typist)
        val noise = if (isFinal && dropsNoise.isOn) fixer.noiseIn(words) else null
        when {
            !isFinal -> typist.hear(words).let { if (isField) unfinished = it }
            noise != null -> {
                typist.dropHeard(words)
                if (isField) drop(noise)
                tell("Left out: \"${noise.joinToString(", ")}\". UNDO brings it back.")
            }
            else -> {
                val earlier = if (isField) before?.take((unfinished?.at ?: typist.cursor).coerceAtLeast(0)).orEmpty() else ""
                val fixed = if (applies.isOn) fixer.fix(words, earlier, kindOf(typist)) else Fixed(words)
                val said = typist.hear(fixed.text, isFinal = true, asHeard = words)
                if (isField) land(said, fixed)
            }
        }
    }

    private fun kindOf(typist: Typist) = when (typist.field.enterAction) {
        EditorInfo.IME_ACTION_SEARCH -> "search"
        EditorInfo.IME_ACTION_SEND -> "chat"
        else -> ""
    }

    /** The user speaks again. Whatever was corrected until now is done. */
    private fun begin(typist: Typist) {
        check()
        before = if (isOn()) typist.all() else null
    }

    private fun drop(noise: List<String>) {
        unfinished = null
        val text = plain(before ?: return)
        for (line in noise) dropped[line] = count(line, text)
    }

    /** The words are in the text now. */
    private fun land(said: Said, fixed: Fixed = Fixed(said.text)) {
        unfinished = null
        val text = before ?: return
        before = null
        // Some apps say nothing about their cursor, or something that can't be.
        if (said.at !in 0..text.length) return
        // The typist may have put a space in front of it.
        val lead = said.text.length - fixed.text.length
        lesson.hear(text, said.at, said.removed.length, said.text, fixed.fixes.map { Fix(it.entry, it.heard, it.start + lead, it.end + lead) })
        seen = text.replaceRange(said.at, (said.at + said.removed.length).coerceAtMost(text.length), said.text)
        moved()
    }

    /** Something in the text has changed, or the cursor has moved. */
    fun moved() {
        unfinished?.let { if (typist()?.isHearing != true) land(it) }
        if (lesson.isEmpty && dropped.isEmpty()) return
        waiting?.cancel()
        waiting = scope.launch {
            delay(MOMENT)
            look()
            delay(PAUSE)
            check()
        }
    }

    private fun look() {
        if (!isOn()) return forget()
        val text = typist()?.takeUnless { it.isHearing }?.all() ?: return
        // The app has sent it.
        if (text.isBlank() && !seen.isNullOrBlank()) finish() else seen = text
    }

    /** Learns from what the user has corrected so far. Call it before the text goes away. */
    fun check() {
        if (lesson.isEmpty && dropped.isEmpty()) return
        look()
        learn(lesson.findings(seen ?: return))
    }

    private fun learn(now: List<Finding>) {
        val before = told.groupBy { it.key }
        val after = now.groupBy { it.key }
        val findings = after.flatMap { (key, same) -> same.drop(before[key].orEmpty().size) }
        // The user has gone on correcting. What looked like the end of it was not.
        val mistaken = before.flatMap { (key, same) -> same.drop(after[key].orEmpty().size) }
        told = now
        val text = plain(seen.orEmpty())
        val backAgain = dropped.filter { (line, times) -> count(line, text) > times }.keys.toList()
        backAgain.forEach(dropped::remove)
        if (findings.isNotEmpty() || mistaken.isNotEmpty() || backAgain.isNotEmpty()) notes.trySend(Notes(findings, By.Hand, mistaken, backAgain))
    }

    /** The user leaves the field. @param isGone true if the field does not answer any more */
    fun leave(isGone: Boolean = false) {
        unfinished?.let { land(it) }
        if (!isGone) check() else if (isOn()) seen?.let { learn(lesson.findings(it)) }
        finish()
    }

    private fun finish() {
        if (isOn()) seen?.let { text ->
            learn(lesson.findings(text))
            val summary = lesson.summary(text, book)
            if (summary.isNotEmpty()) notes.trySend(Notes(summary, By.Hand, emptyList(), emptyList()))
        }
        forget()
    }

    /**
     * The answer of an AI was put into the text.
     *
     * @param source the text that it was asked about
     * @param isVoiceFix true if it was asked to correct what was heard wrong
     */
    fun answered(source: String, answer: String, isVoiceFix: Boolean) {
        if (isVoiceFix && isOn()) {
            val fixed = Lesson().apply { hear("", 0, 0, source) }.findings(answer)
            // A sentence that is gone from the field now was noise to the AI, too.
            val removed = typist()?.all()?.let { now -> lesson.findings(now).filterIsInstance<Finding.Removed>() }.orEmpty()
            if (fixed.isNotEmpty() || removed.isNotEmpty()) notes.trySend(Notes(fixed + removed, By.Ai, emptyList(), emptyList()))
        }
        // From here on the words are not the user's own.
        forget()
    }

    /** Forgets what was said. What the dictionary has learned stays. */
    fun forget() {
        waiting?.cancel()
        lesson.forget()
        told = emptyList()
        dropped.clear()
        seen = null
        before = null
        unfinished = null
    }

    private fun isOn() = learns.isOn && mayLearn()

    private fun plain(text: String) = " ${Words.plain(text)} "

    private fun count(line: String, text: String) = Regex("(?= ${Regex.escape(line)} )").findAll(text).count()

    private companion object {
        /** In milliseconds after the last change. */
        const val MOMENT = 300L

        /** So long nobody thinks about the next letter. */
        const val PAUSE = 6_000L
    }
}
