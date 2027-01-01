package com.example.dictionary

import android.content.Context
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import com.example.data.Vault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The words that the phone keeps hearing wrong, and what they should be. It learns from every correction. Everything is encrypted in
 * the vault, as one secret. All changes go through the vault's own lock, so that the keyboard and the app can't get in each other's way.
 */
class LivingDictionary(private val context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val vault = Vault(context)
    private val everyday = EverydayWords(context)

    /** Starts with what it knows now. */
    val book: Flow<Book> = vault.values(SECRET).map(::read)

    suspend fun load(): Book = read(vault.read(SECRET))

    // --- Learning ---

    /**
     * Writes down what came of a dictation.
     *
     * @param mistaken what was learned a moment ago and turned out to be only half of a correction
     * @return false if the phone could not save it
     */
    suspend fun learn(findings: List<Finding>, by: By = By.Hand, mistaken: List<Finding> = emptyList()): Boolean {
        if (findings.isEmpty() && mistaken.isEmpty()) return true
        return change { book -> findings.fold(mistaken.fold(book) { now, one -> unlearn(now, one, by) }) { now, one -> learn(now, one, by) } }
    }

    private fun learn(book: Book, one: Finding, by: By): Book = when (one) {
        is Finding.Correction -> correct(book, one, by)
        is Finding.TakenBack -> book.change(one.id) { it.copy(undone = it.undone + 1, changed = now()) }
        is Finding.Used -> book.change(one.id) { it.copy(used = now()) }
        is Finding.Kept -> book.change(one.id) { it.copy(kept = it.kept + 1, isAnywhere = it.isTyped && it.isAnywhere || isRightAnywhere(it.copy(kept = it.kept + 1)), changed = now()) }
        is Finding.Removed -> suspect(book, one.line)
    }

    private fun unlearn(book: Book, one: Finding, by: By): Book = when (one) {
        is Finding.Correction -> {
            val entry = book.find(Entry.idOf(one.heard, one.meant))
            val less = entry?.let { if (by == By.Hand) it.copy(byHand = (it.byHand - 1).coerceAtLeast(0)) else it.copy(byAi = (it.byAi - 1).coerceAtLeast(0)) }
            when {
                less == null -> book
                less.confirmed == 0 && !less.isTyped && less.undone == 0 -> book.copy(entries = book.entries - entry)
                else -> book.with(less.copy(isAnywhere = less.isTyped && less.isAnywhere || isRightAnywhere(less), changed = now()))
            }
        }
        is Finding.TakenBack -> book.change(one.id) { it.copy(undone = (it.undone - 1).coerceAtLeast(0), changed = now()) }
        is Finding.Removed -> book.copy(suspects = book.suspects.mapNotNull { if (it.id == NoiseLine.idOf(one.line)) it.copy(times = it.times - 1).takeIf { less -> less.times > 0 } else it })
        is Finding.Used, is Finding.Kept -> book
    }

    private fun correct(book: Book, one: Finding.Correction, by: By): Book {
        val heard = Words.plain(one.heard)
        var meant = BookFormat.tidy(one.meant)
        if (BookFormat.whyNot(heard, meant) != null || Scrubber.isSensitive(heard) || Scrubber.isSensitive(meant)) return book
        // At the start of a sentence, only a name keeps its capital.
        if (one.isStart && meant.drop(1).none(Char::isUpperCase) && everyday.knows(Words.plain(meant).substringBefore(' '))) meant = meant.replaceFirstChar(Char::lowercase)
        val old = book.find(Entry.idOf(heard, meant)) ?: Entry(heard, meant)
        val new = old.copy(
            meant = if (one.isStart && old.confirmed > 0 || old.isTyped) old.meant else meant,
            context = tag(one.around, old.context),
            byHand = old.byHand + if (by == By.Hand) 1 else 0,
            byAi = old.byAi + if (by == By.Ai) 1 else 0,
        )
        return book.with(new.copy(isAnywhere = old.isTyped && old.isAnywhere || isRightAnywhere(new), changed = stamp(book, new.id)))
    }

    /** Ordinary words are only right everywhere if the user corrects them again and again and hardly ever means them. */
    private fun isRightAnywhere(entry: Entry) = !everyday.isOrdinary(entry.heard) || entry.undone == 0 && entry.confirmed >= 4 + 3 * entry.kept

    /** Up to five words that say where it belongs. Only everyday words are taken, so that no name, number or address gets in. */
    private fun tag(around: List<String>, old: String): String {
        val new = around.filter { it.length >= 3 && it !in Words.LITTLE && it.all(Char::isLetter) && everyday.knows(it) }.distinct().take(3)
        val before = old.split(" ").filter { it.isNotEmpty() }
        // Words that came up again are the best ones.
        val all = (before.filter { one -> new.any { Words.isSameStem(it, one) } } + new.filterNot { one -> before.any { Words.isSameStem(it, one) } } + before).distinct()
        return all.take(5).fold("") { tag, word -> if (tag.length + word.length < Book.LONGEST_CONTEXT) "$tag $word".trim() else tag }
    }

    private fun suspect(book: Book, line: String): Book {
        val plain = Words.plain(line)
        val id = NoiseLine.idOf(plain)
        if (book.noise.any { it.id == id } || Scrubber.isSensitive(plain) || plain.length > Book.LONGEST_LINE) return book
        val times = (book.suspects.find { it.id == id }?.times ?: 0) + 1
        val others = book.suspects.filterNot { it.id == id }
        if (times < TIMES_TO_BE_NOISE || book.gone.any { it.id == id }) return book.copy(suspects = others + Suspect(id, times, now()))
        return book.copy(suspects = others).with(NoiseLine(plain, changed = now()))
    }

    // --- The user's own hand ---

    /**
     * Adds an entry, or puts it in the place of an [old] one.
     *
     * @return why it can't be saved, or null
     */
    suspend fun save(heard: String, meant: String, context: String, isAnywhere: Boolean, staysHere: Boolean, old: Entry? = null): String? {
        val plain = Words.plain(heard)
        val tidy = BookFormat.tidy(meant)
        val near = Words.plain(context)
        BookFormat.whyNot(plain, tidy)?.let { return it }
        if (near.length > Book.LONGEST_CONTEXT) return "A few words are enough to say where it belongs."
        if (!isAnywhere && near.isEmpty()) return "Write a word that is near it, or switch on \"Everywhere\"."
        val isSaved = change { book ->
            val rest = if (old != null && old.id != Entry.idOf(plain, tidy)) book.without(old.id, now()) else book
            val last = book.find(Entry.idOf(plain, tidy)) ?: Entry(plain, tidy)
            val new = last.copy(heard = plain, meant = tidy, context = near, isAnywhere = isAnywhere, isTyped = true, undone = 0, staysHere = staysHere)
            rest.with(new.copy(changed = stamp(book, new.id)))
        }
        return if (isSaved) null else NOT_SAVED
    }

    suspend fun delete(entry: Entry): Boolean = change { it.without(entry.id, stamp(it, entry.id)) }

    /** Forgets all words, here and, after the next sync, everywhere else. The noise lines stay. */
    suspend fun clear(): Boolean = change { it.cleared(now()) }

    // --- Noise ---

    /** @return why it can't be saved, or null */
    suspend fun addNoise(line: String): String? {
        val plain = Words.plain(line)
        return when {
            plain.isEmpty() -> "Write the line as the phone hears it."
            ' ' !in plain -> "One word alone is too little. It could be yours."
            plain.length > Book.LONGEST_LINE -> "That line is too long."
            !change { it.with(NoiseLine(plain, changed = stamp(it, NoiseLine.idOf(plain)))) } -> NOT_SAVED
            else -> null
        }
    }

    suspend fun switchNoise(line: String, isOn: Boolean): Boolean = change { it.with(NoiseLine(Words.plain(line), isOn, now())) }

    suspend fun deleteNoise(line: NoiseLine): Boolean = change { it.without(line.id, stamp(it, line.id)) }

    // --- Other devices ---

    /** Takes in what another device has written. Returns what the dictionary knows after that, or null if it could not be saved. */
    suspend fun merge(others: List<Book>): Book? {
        var merged: Book? = null
        val isSaved = vault.update(SECRET) { saved ->
            val book = read(saved)
            val new = others.fold(book, Book::mergedWith)
            merged = new
            if (new == book) saved else BookFormat.write(new)
        }
        return merged.takeIf { isSaved }
    }

    // --- How it is done ---

    private suspend fun change(change: (Book) -> Book): Boolean {
        var isNews = false
        val isSaved = vault.update(SECRET) { saved ->
            val old = read(saved)
            val new = change(old)
            isNews = !new.shareable.saysTheSameAs(old.shareable)
            if (new == old) saved else BookFormat.write(new)
        }
        if (isSaved && isNews) DictionarySyncJob.plan(context)
        return isSaved
    }

    private fun read(saved: String?): Book {
        val reading = saved?.let { BookFormat.read(it, maxOf(now(), System.currentTimeMillis())) }
        return (reading as? BookFormat.Reading.Good)?.book ?: Book.FIRST
    }

    /** The time of a change. It is later than everything that is known about the same words, even if the clock was set back. */
    private fun stamp(book: Book, id: String) =
        maxOf(now(), (book.gone.find { it.id == id }?.changed ?: -1) + 1, book.cleared + 1, (book.find(id)?.changed ?: -1) + 1)

    companion object {
        private const val SECRET = "voice_dictionary"

        /** So often the same sentence has to be thrown out before it counts as noise. */
        const val TIMES_TO_BE_NOISE = 3
        const val NOT_SAVED = "This phone could not save it. Try again in a moment."

        /** Whether the keyboard learns from corrections. */
        fun learns(context: Context) = SavedSwitch(context, "dictionary_learns", isOnAtFirst = true)

        /** Whether it puts the right words in by itself. */
        fun applies(context: Context) = SavedSwitch(context, "dictionary_applies", isOnAtFirst = true)

        /** Whether sentences that are only noise are left out. */
        fun dropsNoise(context: Context) = SavedSwitch(context, "dictionary_drops_noise", isOnAtFirst = true)
    }
}
