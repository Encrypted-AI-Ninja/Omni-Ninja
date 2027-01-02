package com.example.claims

import java.util.Calendar
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DayTest {
  private val home = TimeZone.getDefault()

  @After fun tearDown() = TimeZone.setDefault(home)

  @Test
  fun `a day knows its date, its weekday and its name`() {
    val day = Day.of(2026, 5, 3)!!

    assertEquals(listOf(2026, 5, 3), listOf(day.year, day.month, day.dayOfMonth))
    assertEquals("2026-05-03", day.toString())
    assertEquals("May 3, 2026", day.short)
    assertEquals("Sunday, May 3, 2026", day.long)
    assertEquals(0, Day.of(1970, 1, 1)!!.number)
  }

  @Test
  fun `every day of four hundred years comes back as itself`() {
    val first = Day.of(1900, 1, 1)!!.number
    for (number in first..first + 146_100) {
      val day = Day(number)
      assertEquals(day, Day.of(day.year, day.month, day.dayOfMonth))
    }
  }

  @Test
  fun `days that do not exist are no days`() {
    assertNull(Day.of(2026, 2, 29))
    assertNull(Day.of(2026, 4, 31))
    assertNull(Day.of(2026, 13, 1))
    assertNull(Day.of(2026, 0, 1))
    assertNull(Day.of(2026, 1, 0))
    assertEquals("2028-02-29", Day.of(2028, 2, 29).toString())
  }

  @Test
  fun `a month after the last of January is the last of February`() {
    val last = Day.of(2026, 1, 31)!!

    assertEquals("2026-02-28", last.plusMonths(1).toString())
    assertEquals("2026-03-31", last.plusMonths(2).toString())
    assertEquals("2027-01-31", last.plusMonths(12).toString())
    assertEquals("2025-12-31", last.plusMonths(-1).toString())
  }

  /** In New York, the night of March 8, 2026 has only 23 hours. */
  @Test
  fun `nine in the morning is nine in the morning on both sides of a change of the clock`() {
    TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
    for (day in listOf(Day.of(2026, 3, 7)!!, Day.of(2026, 3, 8)!!, Day.of(2026, 3, 9)!!, Day.of(2026, 11, 1)!!)) {
      val clock = Calendar.getInstance().apply { timeInMillis = day.at(9) }
      assertEquals(9, clock.get(Calendar.HOUR_OF_DAY))
      assertEquals(day, Day.of(day.at(9)))
      assertEquals(day, Day.of(day.at(0)))
      assertEquals(day, Day.of(day.at(23)))
    }
    assertEquals(23 * 3_600_000L, Day.of(2026, 3, 9)!!.at(0) - Day.of(2026, 3, 8)!!.at(0))
  }

  @Test
  fun `dates are read in the ways banks write them`() {
    val third = "2026-05-03"
    for (text in listOf(
      "2026-05-03", "2026/5/3", "20260503", "2026-05-03T14:07:00Z", "2026-05-03 14:07", "05/03/2026", "5/3/26", "05-03-2026", "5/3/2026 2:07 PM",
      "May 3, 2026", "MAY 03 2026", "Sun, May 3, 2026", "Sunday May 3rd, 2026", "3 May 2026", "03-May-26", "3. May 2026", " 05/03/2026 ",
    )) assertEquals(text, third, DateReader.read(text).toString())
    assertEquals(third, DateReader.read("03/05/2026", DateOrder.DayFirst).toString())
    assertEquals(third, DateReader.read("03.05.2026", DateOrder.DayFirst).toString())
    assertEquals("1999-12-31", DateReader.read("12/31/99").toString())
  }

  @Test
  fun `what is no date is not read as one`() {
    for (text in listOf("", "  ", "-", "13/13/2026", "31/05/2026", "02/30/2026", "1.5.", "45.00", "1,234.56", "Total", "May", "20261340", "4111111111111111", "12:30", "Mayor 3, 2026", "5/3/202"))
      assertNull(text, DateReader.read(text))
  }

  @Test
  fun `a date without a year is the last one before the end of the statement`() {
    val end = Day.of(2026, 1, 14)!!

    assertEquals("2025-12-20", DateReader.read("12/20", latest = end).toString())
    assertEquals("2026-01-03", DateReader.read("Jan 3", latest = end).toString())
    assertEquals("2026-01-14", DateReader.read("01/14", latest = end).toString())
    assertNull("guesses a year", DateReader.read("12/20"))
    assertEquals("2024-02-29", DateReader.read("02/29", latest = end).toString())
  }

  @Test
  fun `a day can be said in words`() {
    val today = Day.of(2026, 5, 3)!! // A Sunday.

    fun said(words: String) = DateReader.said(words, today).toString()
    assertEquals("2026-05-03", said("today"))
    assertEquals("2026-05-04", said("Tomorrow."))
    assertEquals("2026-05-02", said("yesterday"))
    assertEquals("2026-05-08", said("Friday"))
    assertEquals("2026-05-08", said("next friday"))
    assertEquals("2026-05-10", said("sunday"))
    assertEquals("2026-05-17", said("in 2 weeks"))
    assertEquals("2026-07-02", said("in 60 days"))
    assertEquals("2026-06-03", said("in one month"))
    assertEquals("the next June 4", "2026-06-04", said("June 4"))
    assertEquals("just gone by", "2026-04-20", said("April 20"))
    assertEquals("next year", "2027-01-20", said("January 20th"))
    assertEquals("only possible one way", "2026-05-31", said("31/05/2026"))
    fun happened(words: String) = DateReader.said(words, today, isPast = true).toString()
    assertEquals("2026-05-01", happened("Friday"))
    assertEquals("2026-04-26", happened("last Sunday"))
    assertEquals("2026-01-20", happened("January 20"))
    assertEquals("2025-06-04", happened("June 4"))
    assertNull(DateReader.said("whenever", today))
    assertNull(DateReader.said("in 999999999 days", today))
  }
}
