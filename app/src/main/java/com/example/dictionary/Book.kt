package com.example.dictionary

import com.example.data.Scrubber
import java.security.MessageDigest

/** Who has put the right words in the place of the wrong ones. */
enum class By { Hand, Ai }

/**
 * Words that the phone keeps hearing wrong.
 *
 * @property heard what the speech service writes, in small letters and without signs
 * @property meant what the user said
 * @property context a few words that stand around it, such as "mascot tree". Never anything private
 * @property isAnywhere true if it is right wherever it is heard. Otherwise one of the words of [context] has to be near
 * @property isTyped the user has written it into the dictionary
 * @property byHand how often the user has corrected it
 * @property byAi how often FIX VOICE has corrected it, and the user took the answer
 * @property undone how often the user took it back
 * @property kept how often the user let the words stand as they were heard
 * @property staysHere true keeps it out of the file for other devices
 * @property used when it was last needed, and [changed] when it became what it is now, both in milliseconds since 1970
 */
data class Entry(
    val heard: String,
    val meant: String,
    val context: String = "",
    val isAnywhere: Boolean = false,
    val isTyped: Boolean = false,
    val byHand: Int = 0,
    val byAi: Int = 0,
    val undone: Int = 0,
    val kept: Int = 0,
    val staysHere: Boolean = false,
    val used: Long = 0,
    val changed: Long = 0,
) {
    val id = idOf(heard, meant)
    val confirmed get() = byHand + byAi

    /** What speaks for it. Whatever the user has typed in counts from the start, and one change of mind costs two corrections. */
    private val weight get() = confirmed + (if (isTyped) 4 else 0) - 2 * undone

    /** One correction can be a change of mind, and an AI alone can be wrong twice. */
    val isTrusted get() = weight >= 2 && (isTyped || byHand >= 1 && confirmed >= 2 || byAi >= 3)

    /** True if it is put in by itself, at least in some places. */
    val isInUse get() = isTrusted && (isAnywhere || context.isNotEmpty())

    /** True if the user took it back too often. */
    val isResting get() = undone > 0 && !isTrusted

    /** True if nobody else may see it. */
    val isPrivate get() = staysHere || listOf(heard, meant, context).any(Scrubber::isSensitive)

    companion object {
        /** Stands for the words without telling them. The same rule stands in tools/voice_dictionary_mcp/server.py. */
        fun idOf(heard: String, meant: String) = hash("${Words.plain(heard)}\n${Words.plain(meant)}")
    }
}

/**
 * What the television says. A sentence that is nothing but this is not written down.
 *
 * @property isOn false if the user wants to have the line after all
 */
data class NoiseLine(val line: String, val isOn: Boolean = true, val changed: Long = 0) {
    val id = idOf(line)

    companion object {
        fun idOf(line: String) = hash("noise\n${Words.plain(line)}")
    }
}

/** Something that the user has deleted. Only its [id] is kept, so that it does not come back from another device. */
data class Gone(val id: String, val changed: Long)

/** A sentence that the user took out of a dictated text. Only its [id] is kept until it has happened often enough to be noise. */
data class Suspect(val id: String, val times: Int, val changed: Long)

/** Everything that the dictionary knows. Each change makes a new one. */
data class Book(
    val entries: List<Entry> = emptyList(),
    val noise: List<NoiseLine> = emptyList(),
    val gone: List<Gone> = emptyList(),
    val suspects: List<Suspect> = emptyList(),
    /** When the user has emptied the dictionary. Older entries from other devices stay away. */
    val cleared: Long = 0,
) {
    fun find(id: String) = entries.find { it.id == id }

    /** Puts an entry in the place of the one with the same words. */
    fun with(entry: Entry) = copy(entries = entries.filterNot { it.id == entry.id } + entry, gone = gone.filterNot { it.id == entry.id }).limited()

    fun with(line: NoiseLine) = copy(noise = noise.filterNot { it.id == line.id } + line, gone = gone.filterNot { it.id == line.id }).limited()

    /** @param id of an entry or of a noise line */
    fun without(id: String, now: Long) =
        copy(entries = entries.filterNot { it.id == id }, noise = noise.filterNot { it.id == id }, gone = gone.filterNot { it.id == id } + Gone(id, now)).limited()

    /** Forgets all words. The noise lines stay. */
    fun cleared(now: Long) = Book(noise = noise, gone = gone.filter { gone -> noise.none { it.id == gone.id } }, cleared = now)

    /** Changes one entry. Nothing happens if it is gone in the meantime. */
    fun change(id: String, change: (Entry) -> Entry) = copy(entries = entries.map { if (it.id == id) change(it) else it })

    /** Both books in one. Of two versions the newer one counts, and what was deleted after its last change stays deleted. */
    fun mergedWith(other: Book): Book {
        fun <T> newest(all: List<T>, id: (T) -> String, changed: (T) -> Long) = all.groupBy(id).map { (_, same) -> same.maxBy(changed) }
        val cleared = maxOf(cleared, other.cleared)
        val gone = newest(gone + other.gone, Gone::id, Gone::changed)
        val goneAt = gone.associate { it.id to it.changed }
        val entries = newest(entries + other.entries, Entry::id, Entry::changed)
            .filter { it.changed > maxOf(goneAt[it.id] ?: -1, cleared.takeIf { at -> at > 0 } ?: -1) }
            // The other side can't know which entries stay here, and whoever used it last is right about that.
            .map { one -> one.copy(staysHere = find(one.id)?.staysHere ?: false, used = maxOf(find(one.id)?.used ?: 0, other.find(one.id)?.used ?: 0)) }
        val noise = newest(noise + other.noise, NoiseLine::id, NoiseLine::changed).filter { it.changed > (goneAt[it.id] ?: -1) }
        val alive = (entries.map { it.id } + noise.map { it.id }).toSet()
        return Book(entries, noise, gone.filterNot { it.id in alive }, suspects, cleared).limited()
    }

    /** What other devices may see. */
    val shareable get() = copy(entries = entries.filterNot { it.isPrivate }, noise = noise.filterNot { Scrubber.isSensitive(it.line) }, suspects = emptyList())

    /** True if both say the same to another device. When a word was last needed is not worth a new file. */
    fun saysTheSameAs(other: Book): Boolean {
        fun Book.words() = entries.map { it.copy(used = 0) }.toSet()
        return words() == other.words() && noise.toSet() == other.noise.toSet() && gone.toSet() == other.gone.toSet() && cleared == other.cleared
    }

    /** Lets go of the words that are worth the least. */
    private fun limited(): Book {
        if (entries.size <= MOST_ENTRIES && noise.size <= MOST_NOISE && gone.size <= MOST_GONE && suspects.size <= MOST_SUSPECTS) return this
        val best = compareByDescending<Entry> { it.isTyped }.thenByDescending { it.isTrusted }.thenByDescending { maxOf(it.used, it.changed) }
        val kept = entries.sortedWith(best).take(MOST_ENTRIES).toSet()
        return copy(
            entries = entries.filter { it in kept },
            noise = noise.sortedByDescending { it.changed }.take(MOST_NOISE),
            gone = gone.sortedByDescending { it.changed }.take(MOST_GONE),
            suspects = suspects.sortedByDescending { it.changed }.take(MOST_SUSPECTS),
        )
    }

    companion object {
        const val MOST_ENTRIES = 800
        const val MOST_NOISE = 100
        const val MOST_GONE = 1_000
        const val MOST_SUSPECTS = 200

        /** In letters. */
        const val LONGEST_HEARD = 80
        const val LONGEST_MEANT = 200
        const val LONGEST_CONTEXT = 40
        const val LONGEST_LINE = 120

        /** The book of somebody who has never used it. Nobody dictates these lines as a whole sentence, but televisions do. */
        val FIRST = Book(
            noise = listOf(
                "get on the ground",
                "stop resisting",
                "put your hands behind your back",
                "we'll be right back after the break",
                "don't forget to like and subscribe",
                "stay tuned for more",
            ).map { NoiseLine(it) },
        )
    }
}

private fun hash(text: String) =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
