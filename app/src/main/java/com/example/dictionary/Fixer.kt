package com.example.dictionary

/**
 * A replacement in a text.
 *
 * @property heard what stood there before
 * @property start where the new words begin in the new text, and [end] where they end
 */
class Fix(val entry: Entry, val heard: String, val start: Int, val end: Int)

/** A text after the dictionary went over it. */
class Fixed(val text: String, val fixes: List<Fix> = emptyList())

/** Puts the right words in the place of those that the phone always hears wrong, and knows what is only noise. */
class Fixer(book: Book) {
    private class Ready(val entry: Entry) {
        val words = entry.heard.split(" ")
        val meant = Words.of(entry.meant).map { it.plain }
        val context = entry.context.split(" ").filter { it.isNotEmpty() }
    }

    // The longest phrase first, and then the one that is worth the most.
    private val ready = book.entries.filter { it.isInUse }
        .sortedWith(compareByDescending<Entry> { it.heard.count(' '::equals) }.thenByDescending { it.confirmed - it.undone }.thenByDescending { it.changed })
        .map(::Ready)
        .groupBy { it.words.first() }
    private val noise = book.noise.filter { it.isOn }.map { it.line.split(" ") }

    /**
     * @param before what stands in front of the text
     * @param kind what the text field is for. Helps with a phrase that has no other words around it
     */
    fun fix(text: String, before: String = "", kind: String = ""): Fixed {
        if (ready.isEmpty()) return Fixed(text)
        val words = Words.of(text)
        val earlier = Words.of(before.takeLast(FAR)).takeLast(NEAR).map { it.plain }
        val out = StringBuilder()
        val fixes = mutableListOf<Fix>()
        var copied = 0
        var i = 0
        while (i < words.size) {
            val hit = ready[words[i].plain]?.let { candidates -> best(candidates, text, words, i, earlier, kind) }
            if (hit == null) {
                i++
                continue
            }
            val last = words[i + hit.words.size - 1]
            val heard = text.substring(words[i].start, last.end)
            out.append(text, copied, words[i].start)
            val start = out.length
            out.append(withCapitalsOf(heard, hit.entry.meant))
            fixes += Fix(hit.entry, heard, start, out.length)
            copied = last.end
            i += hit.words.size
        }
        return if (fixes.isEmpty()) Fixed(text) else Fixed(out.append(text, copied, text.length).toString(), fixes)
    }

    /** The entry that knows this place wins over one that is right anywhere. */
    private fun best(candidates: List<Ready>, text: String, words: List<Word>, at: Int, earlier: List<String>, kind: String): Ready? {
        val here = candidates.filter { isThere(it, text, words, at) }
        val longest = here.maxOfOrNull { it.words.size } ?: return null
        for (length in longest downTo 1) {
            val same = here.filter { it.words.size == length }
            if (same.isEmpty()) continue
            val around = around(words, at, at + length, earlier).ifEmpty { listOf(kind) }
            val fits = same.filter { one -> one.context.any { word -> around.any { Words.isSameStem(it, word) } } }
            (fits.firstOrNull() ?: same.firstOrNull { it.entry.isAnywhere })?.let { return it }
        }
        return null
    }

    private fun isThere(one: Ready, text: String, words: List<Word>, at: Int): Boolean {
        if (at + one.words.size > words.size) return false
        for ((i, word) in one.words.withIndex()) {
            if (words[at + i].plain != word) return false
            // A phrase does not reach into the next sentence.
            if (i > 0 && !isClose(text, words[at + i - 1], words[at + i])) return false
        }
        // The right words may stand there already: "sugar" in "sugar taint".
        val offsets = one.meant.windowed(one.words.size).withIndex().filter { it.value == one.words }.map { it.index }
        return offsets.none { offset ->
            val from = at - offset
            from >= 0 && from + one.meant.size <= words.size && one.meant.indices.all { words[from + it].plain == one.meant[it] } &&
                text.substring(words[from].start, words[from + one.meant.size - 1].end).equals(one.entry.meant, ignoreCase = one.meant.size > one.words.size)
        }
    }

    private fun withCapitalsOf(heard: String, meant: String) = when {
        heard.count(Char::isLetter) > 1 && heard.none(Char::isLowerCase) && heard.any(Char::isUpperCase) -> meant.uppercase()
        heard.first().isUpperCase() -> meant.replaceFirstChar(Char::uppercase)
        else -> meant
    }

    /** The noise in a sentence that is nothing but noise. Null if there is a single other word in it. */
    fun noiseIn(text: String): List<String>? {
        val words = Words.of(text).map { it.plain }
        if (words.isEmpty() || noise.isEmpty()) return null
        // Televisions repeat themselves, and the phone makes one sentence of it. So several lines in a row count, too.
        val from = arrayOfNulls<List<String>>(words.size + 1)
        from[words.size] = emptyList()
        for (i in words.indices.reversed()) {
            from[i] = noise.firstNotNullOfOrNull { line ->
                val rest = if (i + line.size <= words.size && words.subList(i, i + line.size) == line) from[i + line.size] else null
                rest?.let { listOf(line.joinToString(" ")) + it }
            }
        }
        return from[0]?.distinct()
    }

    companion object {
        /** How many words to each side count as the neighbours. */
        const val NEAR = 5

        /** In letters. */
        private const val FAR = 120

        /** The words on both sides, the nearest first. */
        internal fun around(words: List<Word>, from: Int, until: Int, earlier: List<String> = emptyList()): List<String> {
            val before = (earlier + words.take(from).map { it.plain }).takeLast(NEAR).reversed()
            val after = words.drop(until).take(NEAR).map { it.plain }
            return (0 until NEAR).flatMap { listOfNotNull(before.getOrNull(it), after.getOrNull(it)) }
        }

        /** True if only a space or a hyphen stands between two words. */
        internal fun isClose(text: String, one: Word, next: Word) = text.substring(one.end, next.start).all { it == ' ' || it == '-' || it == '\u00A0' }
    }
}
