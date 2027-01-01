package com.example.dictionary

/** What can be learned from the way in which the user has changed a dictated text. */
sealed interface Finding {
    /**
     * A small phrase was replaced by one that sounds like it.
     *
     * @property around the words that stand near it. They are only used to find a harmless one among them
     * @property isStart true if it opens a sentence, where every word has a capital
     */
    class Correction(val heard: String, val meant: String, val around: List<String>, val isStart: Boolean) : Finding

    /** What the dictionary had put in was taken back. */
    class TakenBack(val id: String) : Finding

    /** A whole sentence was thrown out. */
    class Removed(val line: String) : Finding

    /** A replacement was right. */
    class Used(val id: String) : Finding

    /** The user had nothing against a phrase that is often heard wrong. */
    class Kept(val id: String) : Finding
}

/** Two findings with the same key are about the same words. */
val Finding.key: String
    get() = when (this) {
        is Finding.Correction -> "correction ${Entry.idOf(heard, meant)}"
        is Finding.TakenBack -> "taken back $id"
        is Finding.Removed -> "removed $line"
        is Finding.Used -> "used $id"
        is Finding.Kept -> "kept $id"
    }

/**
 * What was dictated into one text field, word by word, as it was before the user corrected it. Comparing it with the text of now
 * shows what was heard wrong. It lives only in memory.
 */
class Lesson {
    /** @property saying the number of the sentence that it was spoken in, or null if it was typed */
    private class Item(val plain: String, val saying: Int? = null, val fix: Fix? = null)

    private var items = emptyList<Item>()
    private var sayings = 0

    /** True while there is nothing to learn from. */
    val isEmpty get() = sayings == 0

    /**
     * New words were spoken.
     *
     * @param before the text as it was until then
     * @param at where they went in, and [removed] how many letters they took the place of
     * @param fixes what the dictionary has changed in [said]
     */
    fun hear(before: String, at: Int, removed: Int, said: String, fixes: List<Fix> = emptyList()) {
        if (at !in 0..before.length || at + removed > before.length) return
        val words = Words.of(before)
        val spoken = Words.of(said).map { word -> Item(word.plain, sayings, fixes.find { word.start < it.end && word.end > it.start }) }
        if (spoken.isEmpty()) return
        val old = items
        val changes = hunks(old.map { it.plain }, words.map { it.plain }) ?: return forget()

        // What was typed by hand in the meantime joins the list. What was corrected stays there as it was heard.
        val list = mutableListOf<Item>()
        /** Where in the list each word of the text stands, and the end. */
        val places = IntArray(words.size + 1)
        /** How many words the user has just deleted in front of each word. */
        val deleted = IntArray(words.size + 1)
        var i = 0
        var j = 0
        fun copy(until: Int) {
            while (i < until) {
                places[j++] = list.size
                list += old[i++]
            }
        }
        for (change in changes) {
            copy(change.old.first)
            if (change.old.isEmpty()) {
                for (k in change.new) {
                    places[k] = list.size
                    list += Item(words[k].plain)
                }
            } else {
                for (k in change.new) places[k] = list.size
                list += change.old.map(old::get)
                if (change.new.isEmpty()) deleted[change.new.first] = change.old.count()
            }
            i = change.old.last + 1
            j = change.new.last + 1
        }
        copy(old.size)
        places[words.size] = list.size

        val first = words.indexOfFirst { it.end > at }.takeIf { it >= 0 } ?: words.size
        val last = words.indexOfFirst { it.start >= at + removed }.takeIf { it >= 0 } ?: words.size
        val gone = places[first] - (if (removed == 0) deleted[first] else 0) until maxOf(places[first], places[last])
        // The user deleted or marked a few words and said them once more. That is a correction like any other.
        val isSaidAgain = gone.count() in 1..MOST_WORDS && spoken.size <= MOST_WORDS && gone.any { list[it].saying != null }
        if (!isSaidAgain) {
            if (removed > 0) for (k in gone.reversed()) list.removeAt(k)
            list.addAll(if (removed > 0) gone.first else places[first], spoken)
        }
        sayings++
        items = list
        if (items.size > MOST_ITEMS) forget()
    }

    fun forget() {
        items = emptyList()
        sayings = 0
    }

    /** What the text of now teaches. The same text always gives the same answer. */
    fun findings(now: String): List<Finding> {
        val words = Words.of(now)
        val changes = (hunks(items.map { it.plain }, words.map { it.plain }) ?: return emptyList()).filter { !it.old.isEmpty() }
        val spoken = items.count { it.saying != null }
        val replaced = changes.filter { !it.new.isEmpty() }.sumOf { change -> change.old.count { items[it].saying != null } }
        // A new text in the place of the old one.
        if (spoken > FEW && replaced * 2 > spoken) return emptyList()
        return changes.flatMap { change ->
            val old = change.old.map(items::get)
            if (change.new.isEmpty() || old.none { it.saying != null }) emptyList() else corrections(old, change.new, now, words)
        } + removed(changes, words.isEmpty())
    }

    private fun corrections(old: List<Item>, new: IntRange, now: String, words: List<Word>): List<Finding> {
        val fixes = old.mapNotNull { it.fix }.distinct()
        // As it was heard, without the dictionary.
        val heard = mutableListOf<String>()
        for ((i, item) in old.withIndex()) {
            if (item.fix == null) heard += item.plain else if (i == 0 || old[i - 1].fix !== item.fix) heard += Words.of(item.fix.heard).map { it.plain }
        }
        val takenBack = fixes.map { Finding.TakenBack(it.entry.id) }
        if (heard == new.map { words[it].plain }) return takenBack
        return takenBack + pairs(heard, new, now, words).map { (from, to) ->
            val start = words[to.first].start
            val opening = now.take(start).trimEnd()
            Finding.Correction(from, now.substring(start, words[to.last].end), Fixer.around(words, to.first, to.last + 1), opening.isEmpty() || opening.last() in ".!?:\n" || now.substring(opening.length, start).contains('\n'))
        }
    }

    /** The small phrases in a replaced piece that sound alike. */
    private fun pairs(old: List<String>, new: IntRange, now: String, words: List<Word>): List<Pair<String, IntRange>> {
        if (old.size > LONGEST_HUNK || new.count() > LONGEST_HUNK) return emptyList()
        fun plain(range: IntRange) = range.joinToString(" ") { words[it].plain }
        if (old.size == new.count()) {
            val single = old.zip(new.map { it..it })
            if (single.all { (from, to) -> from == plain(to) || isLesson(from, plain(to)) }) return single.filter { (from, to) -> from != plain(to) }
        }
        // Something may have been typed right next to it. So the best match counts, not the whole piece.
        val all = mutableListOf<Triple<String, IntRange, Float>>()
        for (from in phrases(old.indices)) for (to in phrases(new)) {
            val heard = from.joinToString(" ") { old[it] }
            val meant = plain(to)
            val isOnePiece = (to.first until to.last).all { Fixer.isClose(now, words[it], words[it + 1]) }
            // "spiral in" and "squirrel on" is about the squirrel.
            val hasLooseEnd = listOf(old[from.first] to words[to.first].plain, old[from.last] to words[to.last].plain).any { (a, b) -> a in Words.LITTLE && b in Words.LITTLE }
            if (isOnePiece && !hasLooseEnd && isLesson(heard, meant)) all += Triple(heard, to, Sound.likeness(heard, meant) + LONGER * (from.count() + to.count()))
        }
        return listOfNotNull(all.maxByOrNull { it.third }?.let { it.first to it.second })
    }

    private fun phrases(words: IntRange) = words.flatMap { from -> (from..minOf(words.last, from + MOST_WORDS - 1)).map { from..it } }

    private fun isLesson(heard: String, meant: String): Boolean {
        val one = heard.split(" ")
        val two = meant.split(" ")
        return heard != meant &&
            heard.length >= 3 &&
            // Numbers are often private, and never the same for long.
            heard.none(Char::isDigit) && meant.none(Char::isDigit) &&
            !one.all { it in Words.LITTLE } &&
            // "want" and "wanted" is grammar.
            !(one.size == two.size && one.zip(two).all { (a, b) -> Words.isSameStem(a, b) }) &&
            Sound.isAlike(heard, meant)
    }

    /** The sentences of which nothing is left, as long as something else is. An app that has just sent the text empties the field, too. */
    private fun removed(changes: List<Hunk>, isEmpty: Boolean): List<Finding> {
        if (isEmpty) return emptyList()
        val left = items.toMutableList<Item?>()
        for (change in changes) if (change.new.isEmpty()) for (i in change.old) left[i] = null
        val sayingsLeft = left.mapNotNull { it?.saying }.toSet()
        return items.filter { it.saying != null && it.saying !in sayingsLeft }.groupBy { it.saying }.values
            .filter { it.size in NOISE_WORDS }.map { line -> Finding.Removed(line.joinToString(" ") { it.plain }) }
    }

    /** Looks back when the user is done with the field: what did the dictionary get right, and what did the user leave as it was heard? */
    fun summary(now: String, book: Book): List<Finding> {
        val changes = hunks(items.map { it.plain }, Words.of(now).map { it.plain }) ?: return emptyList()
        val changed = changes.flatMap { it.old }.toSet()
        val untouched = items.withIndex().filter { (i, item) -> item.saying != null && i !in changed }.map { it.value }
        val used = untouched.mapNotNull { it.fix?.entry?.id }.distinct() - items.filterIndexed { i, _ -> i in changed }.mapNotNull { it.fix?.entry?.id }.toSet()
        val raw = untouched.joinToString(" ", " ", " ") { if (it.fix == null) it.plain else "|" }
        return used.map(Finding::Used) + book.entries.filter { " ${it.heard} " in raw }.map { Finding.Kept(it.id) }
    }

    private companion object {
        /** In a phrase. */
        const val MOST_WORDS = 4

        /** In one replaced piece. More is a new sentence and not a correction. */
        const val LONGEST_HUNK = 7

        /** In so few words, it is normal that most of them change. */
        const val FEW = 6
        val NOISE_WORDS = 3..9
        const val MOST_ITEMS = 3_000

        /** Of two phrases that sound equally right, the longer one is. */
        const val LONGER = 0.01f
    }
}
