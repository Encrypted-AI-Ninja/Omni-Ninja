package com.example.files

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatesTest {

  private val now = Calendar.getInstance().apply { clear(); set(2027, Calendar.JANUARY, 31, 12, 0) }.timeInMillis

  private fun inName(name: String) = Dates.inName(name, now)

  @Test
  fun `the day in a name is found in all ways that cameras and people write it`() {
    for (name in listOf("IMG_20270102_140512.jpg", "PXL_20270102_140512345.mp4", "Screenshot_20270102-140512.png", "IMG-20270102-WA0007.jpg", "2027-01-02 letter.pdf", "scan 2027.01.02.pdf", "letter 01-02-2027.pdf", "1_2_2027.txt")) {
      assertEquals(name, "2027-01-02", inName(name))
    }
    assertEquals("counted in milliseconds", Dates.of(1_700_000_000_000), inName("FB_IMG_1700000000000.jpg"))
  }

  @Test
  fun `numbers that are no day are not taken for one`() {
    for (name in listOf("claim 20271399.pdf", "4020270102777.pdf", "2027-02-30.pdf", "call 555-010-2027.txt", "letter.pdf", "1_2027.png", "2027-01_02.pdf")) assertNull(name, inName(name))
  }

  @Test
  fun `a day that lies ahead is an appointment and not the day of the file`() {
    assertNull(inName("hearing 2027-12-05.pdf"))
    assertEquals("but clocks differ by a day", "2027-02-01", inName("letter 2027-02-01.pdf"))
  }

  @Test
  fun `a clock that was never set does not count`() {
    assertFalse(Dates.isReal(0))
    assertFalse(Dates.isReal(null))
    assertFalse("1980, where many clocks begin", Dates.isReal(315_532_800_000))
    assertTrue(Dates.isReal(now))
  }

  @Test
  fun `what people type is read, and nonsense is not`() {
    assertEquals("2027-01-05", Dates.read(" 2027-1-5 "))
    assertNull(Dates.read("2027-13-05"))
    assertNull(Dates.read("yesterday"))
  }

  @Test
  fun `days are the same in every language of the phone`() {
    val old = Locale.getDefault()
    try {
      Locale.setDefault(Locale.forLanguageTag("ar-EG"))
      assertEquals("2027-01-31", Dates.of(now))
      assertEquals("January 31, 2027", Dates.say("2027-01-31"))
    } finally {
      Locale.setDefault(old)
    }
  }

  @Test
  fun `the day is the one of the phone's own time zone`() {
    val old = TimeZone.getDefault()
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"))
      assertEquals("2026-12-31", Dates.of(1_798_772_400_000)) // 3 a.m. in Greenwich on January 1
    } finally {
      TimeZone.setDefault(old)
    }
  }
}
