package com.example.claims

import android.content.Context
import com.example.data.SecretList
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject

/** How often a bill comes. Either in days or in months, or only once. */
enum class Rhythm(val label: String, internal val days: Int = 0, internal val months: Int = 0) {
    Once("ONLY ONCE"),
    Week("EVERY WEEK", days = 7),
    TwoWeeks("EVERY 2 WEEKS", days = 14),
    Month("EVERY MONTH", months = 1),
    Quarter("EVERY 3 MONTHS", months = 3),
    Year("EVERY YEAR", months = 12),
}

/**
 * A bill that comes again and again.
 *
 * @property cents what it costs, above zero
 * @property first a day on which it is due. The others are counted from it, so that the 31st comes back after a short month.
 * @property daysBefore when to remind, besides on the day itself
 * @property paid the last due day that is done
 */
data class Bill(val id: String, val name: String, val cents: Long, val rhythm: Rhythm, val first: Day, val daysBefore: Int = 3, val paid: Day? = null) {
    private fun due(number: Int): Day = if (rhythm.months > 0) first.plusMonths(number * rhythm.months) else first + number * rhythm.days

    /** The number of the first due day on or after this one. */
    private fun numberFrom(day: Day): Int {
        if (day <= first || rhythm == Rhythm.Once) return 0
        var number = if (rhythm.months > 0) ((day.year - first.year) * 12 + day.month - first.month) / rhythm.months else (day - first) / rhythm.days
        while (due(number) < day) number++
        return number
    }

    /** The next day on which it is due and not paid yet. Null if it never comes again. */
    fun next(today: Day): Day? {
        val day = due(numberFrom(maxOf(today, paid?.plus(1) ?: today)))
        return day.takeIf { it >= today && (paid == null || it > paid) }
    }

    /** The last day on which it was due, if nobody has said that it is paid. */
    fun missed(today: Day): Day? {
        if (first >= today) return null
        val day = if (rhythm == Rhythm.Once) first else due(numberFrom(today) - 1)
        return day.takeIf { paid == null || it > paid }
    }

    fun toJson(): String = JSONObject().put("id", id).put("name", name).put("cents", cents).put("rhythm", rhythm.name).put("first", first.toString()).put("before", daysBefore).put("paid", paid?.toString()).toString()

    companion object {
        /** In letters. */
        const val LONGEST = 80

        /** When to remind, in days before. */
        val REMINDERS = listOf(0, 1, 3, 7, 14)

        fun newId(): String = UUID.randomUUID().toString()

        fun of(json: String): Bill? = try {
            JSONObject(json).run {
                val first = Day.parse(getString("first"))
                val rhythm = Rhythm.entries.find { it.name == getString("rhythm") }
                if (first == null || rhythm == null) null else Bill(getString("id"), getString("name"), getLong("cents"), rhythm, first, optInt("before", 3), Day.parse(optString("paid")))
            }
        } catch (_: JSONException) {
            null
        }
    }
}

/** The user's bills, encrypted in the vault. Every change sets the reminders again. */
class Bills(private val context: Context) {
    private val saved = SecretList(context, "bills")
    private val refused = SecretList(context, "bills_refused")

    val all: Flow<List<Bill>> = saved.all.map { it.mapNotNull(Bill::of) }

    /** What the user does not want to be offered as a bill. */
    val ignored: Flow<Set<String>> = refused.all.map { it.toSet() }

    /** Adds the bill, or replaces the one with the same id. Returns false if the phone could not save it. */
    suspend fun save(bill: Bill): Boolean = change { list -> list.filterNot { it.id == bill.id } + bill.copy(name = bill.name.trim().take(Bill.LONGEST)) }

    suspend fun delete(id: String): Boolean = change { list -> list.filterNot { it.id == id } }

    suspend fun ignore(name: String) = refused.change { (it + BillFinder.tidy(name)).distinct().takeLast(MOST) }

    private suspend fun change(change: (List<Bill>) -> List<Bill>): Boolean =
        saved.change { list -> change(list.mapNotNull(Bill::of)).take(MOST).map(Bill::toJson) }.also { Reminders.plan(context) }

    private companion object {
        const val MOST = 200
    }
}

/** Finds payments in the ledger that come again and again. */
object BillFinder {
    /** How many days may lie between two of them. */
    private val GAPS = mapOf(Rhythm.Week to 6..8, Rhythm.TwoWeeks to 13..15, Rhythm.Month to 26..35, Rhythm.Quarter to 85..97, Rhythm.Year to 355..375)

    /** Without what changes from payment to payment, such as numbers and dates. */
    internal fun tidy(what: String) = what.lowercase().replace(Regex("\\S*\\d\\S*"), " ").replace(Regex("[^\\p{L}&']+"), " ").trim()

    fun find(entries: List<Entry>, bills: List<Bill>, ignored: Set<String>, today: Day = Day.today()): List<Bill> {
        val known = bills.map { tidy(it.name) }.toSet() + ignored
        return entries.filter { it.isChecked && it.cents < 0 }.groupBy { tidy(it.what) }
            .filterKeys { it.isNotEmpty() && it !in known }
            .mapNotNull { (name, payments) -> bill(name, payments.sortedBy { it.day }, today) }
            .sortedBy { it.name }
    }

    private fun bill(name: String, payments: List<Entry>, today: Day): Bill? {
        val days = payments.map { it.day }.distinct()
        val gaps = days.zipWithNext { one, next -> next - one }
        val rhythm = GAPS.entries.firstOrNull { (rhythm, gap) -> gaps.size >= (if (rhythm == Rhythm.Year) 1 else 2) && gaps.all { it in gap } }?.key ?: return null
        val costs = payments.map { -it.cents }.sorted()
        val usual = costs[costs.size / 2]
        // A shop that is visited every week is no bill. Power and water change a bit from month to month.
        if (costs.any { Math.abs(it - usual) * 2 > usual }) return null
        // The 28th of February may stand for the 31st.
        val first = if (rhythm.months > 0 && (days.last() + 1).dayOfMonth == 1) days.takeLast(3).maxBy { it.dayOfMonth } else days.last()
        val bill = Bill("", name.split(" ").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }.take(Bill.LONGEST), usual, rhythm, first, paid = days.last())
        // It has stopped if the next one is long overdue.
        return bill.takeIf { bill.next(days.last() + 1)!! + 14 >= today }
    }
}
