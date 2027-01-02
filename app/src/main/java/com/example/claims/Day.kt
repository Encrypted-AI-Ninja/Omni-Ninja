package com.example.claims

import java.util.Calendar

/**
 * A day in the calendar, without a time and a time zone, so that no change of the clock can move a due date.
 *
 * @property number days since January 1, 1970
 */
@JvmInline
value class Day(val number: Int) : Comparable<Day> {
    /** Year, month and day. The year begins in March here, so that the leap day is its last one. */
    private val parts: Triple<Int, Int, Int>
        get() {
            val days = number + DAYS_BEFORE_1970
            val era = Math.floorDiv(days, ERA)
            val ofEra = days - era * ERA
            val yearOfEra = (ofEra - ofEra / 1_460 + ofEra / 36_524 - ofEra / 146_096) / 365
            val ofYear = ofEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val fromMarch = (5 * ofYear + 2) / 153
            val month = if (fromMarch < 10) fromMarch + 3 else fromMarch - 9
            return Triple(yearOfEra + era * 400 + if (month <= 2) 1 else 0, month, ofYear - (153 * fromMarch + 2) / 5 + 1)
        }

    val year get() = parts.first
    val month get() = parts.second
    val dayOfMonth get() = parts.third

    /** 0 is Sunday. */
    val weekday get() = Math.floorMod(number + 4, 7)

    /** May 3, 2026 */
    val short get() = parts.let { (year, month, day) -> "${MONTHS[month - 1]} $day, $year" }

    /** Sunday, May 3, 2026 */
    val long get() = "${WEEKDAYS[weekday]}, $short"

    /** May 2026 */
    val monthName get() = parts.let { (year, month, _) -> "${MONTHS[month - 1]} $year" }

    val firstOfMonth get() = Day(number - dayOfMonth + 1)

    /** Where a month is too short, it is its last day. */
    fun plusMonths(count: Int): Day {
        val (year, month, day) = parts
        val months = year * 12 + month - 1 + count
        return of(Math.floorDiv(months, 12), Math.floorMod(months, 12) + 1, day, isLenient = true)!!
    }

    operator fun plus(days: Int) = Day(number + days)

    operator fun minus(days: Int) = Day(number - days)

    operator fun minus(other: Day) = number - other.number

    override fun compareTo(other: Day) = number.compareTo(other.number)

    /** When this hour of the day begins where the phone is, in milliseconds. */
    fun at(hour: Int): Long = Calendar.getInstance().apply {
        clear()
        parts.let { (year, month, day) -> set(year, month - 1, day, hour, 0) }
    }.timeInMillis

    /** 2026-05-03 */
    override fun toString() = parts.let { (year, month, day) -> "$year-${two(month)}-${two(day)}" }

    companion object {
        private const val DAYS_BEFORE_1970 = 719_468
        private const val ERA = 146_097

        val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val WEEKDAYS = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

        fun of(year: Int, month: Int, day: Int): Day? = of(year, month, day, isLenient = false)

        private fun of(year: Int, month: Int, day: Int, isLenient: Boolean): Day? {
            if (month !in 1..12 || day < 1) return null
            val last = lengthOf(year, month)
            if (day > last && !isLenient) return null
            val fromMarch = if (month <= 2) year - 1 else year
            val era = Math.floorDiv(fromMarch, 400)
            val yearOfEra = fromMarch - era * 400
            val ofYear = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + minOf(day, last) - 1
            return Day(era * ERA + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + ofYear - DAYS_BEFORE_1970)
        }

        private fun lengthOf(year: Int, month: Int) = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        /** The day on which this moment is, where the phone is. */
        fun of(time: Long): Day = Calendar.getInstance().run {
            timeInMillis = time
            of(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))!!
        }

        fun today() = of(System.currentTimeMillis())

        /** Null if it is not in the form of [toString]. */
        fun parse(text: String): Day? = Regex("(\\d{4})-(\\d{2})-(\\d{2})").matchEntire(text)?.destructured?.let { (year, month, day) -> of(year.toInt(), month.toInt(), day.toInt()) }

        private fun two(number: Int) = number.toString().padStart(2, '0')
    }
}

/** What stands first in a date made of numbers. */
enum class DateOrder(val label: String) { MonthFirst("MONTH FIRST"), DayFirst("DAY FIRST") }

/** Reads dates in the many ways in which banks and people write them. */
object DateReader {
    private const val TIME = "(?:[ T,]+\\d{1,2}:\\d{2}.*)?"
    private const val WEEKDAY = "(?:(?:sun|mon|tue|tues|wed|thu|thur|thurs|fri|sat)(?:day|sday|nesday|rsday|urday)?[., ]+)?"
    private val YEAR_FIRST = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$TIME")
    private val IN_A_ROW = Regex("((?:19|20)\\d{2})(\\d{2})(\\d{2})")
    private val NUMBERS = Regex("(\\d{1,2})([-/.])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?$TIME")
    private val MONTH_NAME = Regex("$WEEKDAY([a-z]{3,9})\\.? +(\\d{1,2})(?:st|nd|rd|th)?(?:,? +'?(\\d{4}|\\d{2}))?$TIME", RegexOption.IGNORE_CASE)
    private val DAY_NAME = Regex("$WEEKDAY(\\d{1,2})(?:st|nd|rd|th|\\.)?[- ]*(?:of )?([a-z]{3,9})\\.?(?:[-, ]+'?(\\d{4}|\\d{2}))?$TIME", RegexOption.IGNORE_CASE)
    private val IN_SOME_TIME = Regex("in (an?|one|two|three|four|six|\\d{1,4}) (day|week|month|year)s?")
    private val COUNTS = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "six" to 6)

    /** @param latest for dates without a year: the last day that it can be. Without it, they are not read. */
    fun read(text: String, order: DateOrder = DateOrder.MonthFirst, latest: Day? = null): Day? {
        val words = text.trim()
        if (words.length !in 3..40) return null
        fun day(year: String, month: Int, day: String): Day? = when {
            year.isNotEmpty() -> Day.of(fullYear(year), month, day.toInt())
            latest != null -> (latest.year downTo latest.year - 8).firstNotNullOfOrNull { Day.of(it, month, day.toInt())?.takeIf { found -> found <= latest } }
            else -> null
        }
        YEAR_FIRST.matchEntire(words)?.destructured?.let { (year, month, day) -> return day(year, month.toInt(), day) }
        IN_A_ROW.matchEntire(words)?.destructured?.let { (year, month, day) -> return day(year, month.toInt(), day) }
        NUMBERS.matchEntire(words)?.destructured?.let { (first, mark, second, year) ->
            if (year.isEmpty() && mark != "/") return null // An amount or a time looks like that, too.
            return if (order == DateOrder.MonthFirst) day(year, first.toInt(), second) else day(year, second.toInt(), first)
        }
        MONTH_NAME.matchEntire(words)?.destructured?.let { (month, day, year) -> return monthOf(month)?.let { day(year, it, day) } }
        DAY_NAME.matchEntire(words)?.destructured?.let { (day, month, year) -> return monthOf(month)?.let { day(year, it, day) } }
        return null
    }

    /**
     * What somebody types or says: also "tomorrow", "Friday" or "in 60 days".
     *
     * @param isPast true for something that has happened: then "Friday" is the last one and not the next
     */
    fun said(text: String, today: Day = Day.today(), isPast: Boolean = false): Day? {
        val words = text.trim().trimEnd('.', '!').lowercase().removePrefix("on ").removePrefix(if (isPast) "last " else "next ").trim()
        when (words) {
            "today" -> return today
            "tomorrow" -> return today + 1
            "yesterday" -> return today - 1
        }
        Day.WEEKDAYS.indexOfFirst { it.equals(words, ignoreCase = true) }.takeIf { it >= 0 }?.let { return if (isPast) today - ((today.weekday - it + 6) % 7 + 1) else today + ((it - today.weekday + 6) % 7 + 1) }
        IN_SOME_TIME.matchEntire(words)?.destructured?.let { (count, unit) ->
            val many = COUNTS[count] ?: count.toInt()
            return when (unit) {
                "day" -> today + many
                "week" -> today + many * 7
                "month" -> today.plusMonths(many)
                else -> today.plusMonths(many * 12)
            }
        }
        // Without a year it is the next one, unless it has only just gone by.
        val latest = if (isPast) today else today.plusMonths(12) - 31
        return read(words, DateOrder.MonthFirst, latest) ?: read(words, DateOrder.DayFirst, latest)
    }

    private fun fullYear(year: String) = year.toInt().let { if (year.length == 4) it else if (it < 80) 2_000 + it else 1_900 + it }

    private fun monthOf(name: String): Int? = name.lowercase().let { said -> Day.MONTHS.indexOfFirst { it.lowercase().let { month -> month == said || month.take(3) == said || said == "sept" && month == "september" } } }.takeIf { it >= 0 }?.plus(1)
}
