package com.example.claims

import android.content.Context
import com.example.data.Cabinet
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject

/** What a payment was for. */
enum class Kind(val label: String) {
    Income("Income"),
    Bill("Bill"),
    Medical("Medical"),
    Payout("Claim payout"),
    Other("Other"),
    ;

    companion object {
        private val OFFICES = words("aflac|travelers|ssa|soc sec|social security|disability|claim|insurance benefit|workers comp|va benefit")
        private val WAGES = words("payroll|salary|wages|direct dep|paycheck")
        private val MEDICAL = words(
            "pharmacy|hospital|clinic|medical|dental|dentist|doctor|dr|copay|physicians?|therapy|therapist|radiology|laboratory|labs?|urgent care|health center|optical|orthopedics?|surgery|prescriptions?",
        )
        private val BILLS = words(
            "rent|mortgage|electric|electricity|energy|power|water|gas bill|utility|utilities|internet|wireless|mobile|phone|telephone|cable|insurance|premium|autopay|auto pay|bill|bill pay|subscription|loan|lease|hoa|streaming|membership|gym",
        )

        private fun words(all: String) = Regex("\\b(?:$all)\\b", RegexOption.IGNORE_CASE)

        /** From the words on a statement. The user can change it. */
        fun guess(words: String, cents: Long): Kind = when {
            cents >= 0 -> if (WAGES.containsMatchIn(words)) Income else if (OFFICES.containsMatchIn(words)) Payout else Other
            MEDICAL.containsMatchIn(words) -> Medical
            BILLS.containsMatchIn(words) -> Bill
            else -> Other
        }
    }
}

/**
 * Money that came in or went out.
 *
 * @property id the same whenever the same line of the same statement comes again
 * @property cents below zero for money that went out
 * @property from the name of the statement, the app that told about it, or the user
 * @property isChecked false as long as the user has not confirmed it. Then it counts in no sum.
 */
data class Entry(val id: String, val day: Day, val what: String, val cents: Long, val kind: Kind, val from: String, val isChecked: Boolean = true) {
    fun toJson(): String =
        JSONObject().put("id", id).put("day", day.toString()).put("what", what).put("cents", cents).put("kind", kind.name).put("from", from).put("checked", isChecked).toString()

    companion object {
        fun of(json: String): Entry? = try {
            JSONObject(json).run {
                Day.parse(getString("day"))?.let { day ->
                    Entry(getString("id"), day, getString("what"), getLong("cents"), Kind.entries.find { it.name == optString("kind") } ?: Kind.Other, optString("from"), optBoolean("checked", true))
                }
            }
        } catch (_: JSONException) {
            null
        }
    }
}

/**
 * A month with its payments, newest first.
 *
 * @property isWhole false if a part of it can't be read any more
 */
class Month(val first: Day, val entries: List<Entry>, val isWhole: Boolean = true) {
    val name get() = first.monthName
    val cameIn = entries.filter { it.isChecked && it.cents > 0 }.sumOf { it.cents }
    val wentOut = entries.filter { it.isChecked && it.cents < 0 }.sumOf { it.cents }
    val left get() = cameIn + wentOut
}

/** The user's money, month by month. Encrypted, and only on this phone. */
class Ledger(context: Context, private val most: Int = MOST) {
    private val pages = Cabinet(context, NAME)
    private var known = emptyMap<Cabinet.Page, Month>()

    /** Newest month first. Starts with those of now. */
    val months: Flow<List<Month>> = pages.all.map { all ->
        // Only the pages that changed are looked at again.
        known = all.entries.filter { it.key != MOVED }.associate { (name, page) -> page to (known[page] ?: month(name, page)) }
        known.values.sortedByDescending { it.first }
    }.flowOn(Dispatchers.Default)

    private fun month(name: String, page: Cabinet.Page): Month {
        val entries = page.lines.mapNotNull(Entry::of)
        return Month(Day.parse("$name-01") ?: Day(0), entries.sortedByDescending { it.day }, page.isWhole && entries.size == page.lines.size)
    }

    /** @property known those that were in the ledger already */
    data class Added(val new: Int, val known: Int)

    /** Adds the lines of a statement and leaves out those that are there already. Returns null if the phone could not save them, or there are too many. */
    suspend fun add(found: List<Found>, from: String, kindOf: (Found) -> Kind = { Kind.guess(it.what, it.cents) }): Added? {
        var new = 0
        val isSaved = pages.change { desk ->
            new = 0
            // Equal lines in one statement are several payments. They are told apart by their number.
            val count = mutableMapOf<String, Int>()
            val entries = found.map { one ->
                val sign = signOf(one)
                val number = count.merge(sign, 1, Int::plus)!!
                Entry("$sign-$number", one.day, one.what.take(LONGEST), one.cents, kindOf(one), from.take(LONGEST))
            }
            val moved = desk[MOVED].toSet()
            for ((page, ofMonth) in entries.groupBy { pageOf(it.day) }) {
                val lines = desk[page]
                val ids = lines.mapNotNull { Entry.of(it)?.id }.toSet()
                val more = ofMonth.filter { it.id !in ids && it.id !in moved }
                new += more.size
                desk[page] = lines + more.map(Entry::toJson)
            }
            desk.checkSize()
        }
        return if (isSaved) Added(new, found.size - new) else null
    }

    /**
     * The lines of a statement that the user has in the list already, from a notification or written by hand, each with what stands
     * there. Lines that came with an earlier statement are not among them: those are known anyway.
     */
    suspend fun twins(found: List<Found>): Map<Int, Entry> {
        val all = months.first().flatMap { it.entries }
        val ids = all.mapTo(HashSet()) { it.id }
        val own = all.filter { it.isChecked && it.id.startsWith(OWN) }.toMutableList()
        val count = mutableMapOf<String, Int>()
        val twins = mutableMapOf<Int, Entry>()
        for ((i, one) in found.withIndex()) {
            val sign = signOf(one)
            if ("$sign-${count.merge(sign, 1, Int::plus)}" in ids) continue
            val twin = own.filter { (it.cents == one.cents || !one.isSure && it.cents == -one.cents) && Math.abs(it.day - one.day) <= BANK_TIME }.minByOrNull { Math.abs(it.day - one.day) } ?: continue
            own -= twin
            twins[i] = twin
        }
        return twins
    }

    /** Adds something even if there is an equal one. */
    suspend fun addAnyway(one: Found, kind: Kind, from: String, isChecked: Boolean): Boolean = pages.change { desk ->
        val page = pageOf(one.day)
        val lines = desk[page]
        val ids = lines.mapNotNull { Entry.of(it)?.id }.toSet() + desk[MOVED]
        // Another mark than in a statement, so that the same payment on a statement is not taken for this one.
        val sign = OWN + signOf(one)
        val id = generateSequence(1) { it + 1 }.map { "$sign-$it" }.first { it !in ids }
        desk[page] = lines + Entry(id, one.day, one.what.take(LONGEST), one.cents, kind, from.take(LONGEST), isChecked).toJson()
        desk.checkSize()
    }

    private fun Cabinet.Desk.checkSize() = check(sizes.filterKeys { it != MOVED }.values.sum() <= most) { "The ledger is full" }

    /** Replaces the entry with the same id, also when its day has changed. */
    suspend fun save(entry: Entry): Boolean = pages.change { desk ->
        val page = pageOf(entry.day)
        for (old in desk.sizes.keys.filter { it != MOVED && it != page }) {
            val lines = desk[old]
            val rest = lines.filterNot { Entry.of(it)?.id == entry.id }
            if (rest.size != lines.size) {
                desk[old] = rest
                // Its statement would look for it in the old month.
                if (entry.id !in desk[MOVED]) desk[MOVED] = desk[MOVED] + entry.id
            }
        }
        desk[page] = desk[page].filterNot { Entry.of(it)?.id == entry.id } + entry.copy(what = entry.what.take(LONGEST)).toJson()
    }

    suspend fun delete(entry: Entry): Boolean = pages.change { desk ->
        val page = pageOf(entry.day)
        desk[page] = desk[page].filterNot { Entry.of(it)?.id == entry.id }
        desk[MOVED] = desk[MOVED] - entry.id
    }

    suspend fun clear() = pages.clear()

    companion object {
        /** In letters, for the words of one entry. */
        const val LONGEST = 160

        /** How many payments there can be: with fifty a week, that is eight years. */
        const val MOST = 20_000

        private const val NAME = "ledger"

        /** The page with the ids of those that the user has put into another month. */
        private const val MOVED = "moved"

        /** In days. A bank needs some time to put a payment on a statement. */
        private const val BANK_TIME = 5

        private const val OWN = "own-"

        private fun pageOf(day: Day) = day.toString().take(7)

        /** The same for the same payment, whatever the spaces and capitals in its words. */
        private fun signOf(one: Found): String {
            val text = "${one.day}|${one.cents}|${one.what.lowercase().replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").trim()}"
            return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
        }

        /** The line of a statement that is probably the same payment as this one. */
        fun twinOf(entry: Entry, all: List<Entry>): Entry? =
            if (entry.isChecked) null else all.filter { it.isChecked && it.cents == entry.cents && it.from != entry.from && Math.abs(it.day - entry.day) <= BANK_TIME }.minByOrNull { Math.abs(it.day - entry.day) }

        /** Every word has to stand in it: in the text, the kind, the month or the amount. */
        fun fits(entry: Entry, words: String): Boolean {
            val wanted = words.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (wanted.isEmpty()) return true
            val text = "${entry.what} ${entry.kind.label} ${entry.day.short} ${entry.from}".lowercase()
            return wanted.all { word -> word in text || Money.read(word)?.let { Math.abs(it) == Math.abs(entry.cents) } == true || word.removePrefix("$") in Money.show(Math.abs(entry.cents)) && word.any(Char::isDigit) }
        }
    }
}

/** The ledger as a CSV file that a tax helper or a lawyer can open. */
object LedgerFile {
    /** @param year null for everything */
    fun write(entries: List<Entry>, year: Int? = null): String = buildString {
        append("\uFEFFDate,Description,Kind,Amount,From,Checked\r\n")
        for (entry in entries.filter { year == null || it.day.year == year }.sortedWith(compareBy({ it.day }, { it.what }))) {
            append(listOf(entry.day.toString(), safe(entry.what), entry.kind.label, Money.plain(entry.cents), safe(entry.from), if (entry.isChecked) "yes" else "no").joinToString(",", transform = ::quoted)).append("\r\n")
        }
    }

    private fun quoted(cell: String) = if (cell.any { it in ",\"\r\n" }) "\"${cell.replace("\"", "\"\"")}\"" else cell

    /** A table program would calculate what begins with one of these. A statement is written by others, so nobody knows what it would do. */
    private fun safe(cell: String) = if (cell.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$cell" else cell
}
