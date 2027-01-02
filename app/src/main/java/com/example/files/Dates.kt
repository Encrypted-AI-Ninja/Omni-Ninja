package com.example.files

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Days, written as 2027-01-31 so that folders stand in order. */
object Dates {
    private fun form(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }

    fun of(time: Long): String = form("yyyy-MM-dd").format(Date(time))

    /** The day as it is read aloud: January 31, 2027. */
    fun say(day: String): String = try {
        form("MMMM d, yyyy").format(form("yyyy-MM-dd").parse(day)!!)
    } catch (_: ParseException) {
        day
    }

    /** The day, if this is one. Takes what people type, such as 2027-1-5. */
    fun read(text: String): String? = Regex("(\\d{4})\\D(\\d{1,2})\\D(\\d{1,2})").matchEntire(text.trim())?.destructured?.let { (year, month, day) -> day(year, month, day) }

    private fun day(year: String, month: String, day: String): String? = try {
        form("yyyy-MM-dd").run { format(parse("$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}")!!) }
    } catch (_: ParseException) {
        null
    }

    /** The day that a camera or an app has written into the name. What lies ahead is an appointment, and not the day of the file. */
    fun inName(name: String, now: Long): String? {
        val latest = of(now + DAY)
        val year = Regex("(?<!\\d)((?:19|20)\\d\\d)([-_. ]?)(0[1-9]|1[0-2])\\2(0[1-9]|[12]\\d|3[01])(?!\\d)").findAll(name).mapNotNull { day(it.groupValues[1], it.groupValues[3], it.groupValues[4]) }
        // The American way: 01-31-2027.
        val month = Regex("(?<!\\d)(\\d{1,2})([-_.])(\\d{1,2})\\2(20\\d\\d)(?!\\d)").findAll(name).mapNotNull { day(it.groupValues[4], it.groupValues[1], it.groupValues[3]) }
        // Some apps count milliseconds.
        val count = Regex("(?<!\\d)(1[2-9]\\d{11})(?!\\d)").findAll(name).map { of(it.value.toLong()) }
        return (year + month + count).firstOrNull { it in "1990-01-01"..latest }
    }

    /** What stands in the notes of a picture: 2027:01:31 14:05:00. */
    fun inNotes(text: String?): String? =
        text?.take(10)?.let { Regex("(\\d{4})[:-](\\d\\d)[:-](\\d\\d)").matchEntire(it) }?.destructured?.let { (year, month, day) -> day(year, month, day) }?.takeIf { it >= "1990-01-01" }

    private const val DAY = 86_400_000L

    /** A clock that was never set says 1970 or 1980. */
    fun isReal(time: Long?) = time != null && time > Calendar.getInstance().apply { clear(); set(1990, 0, 1) }.timeInMillis
}
