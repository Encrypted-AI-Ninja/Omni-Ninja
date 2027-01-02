package com.example.claims

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
  @Test
  fun `amounts are read in every way banks write them`() {
    val amounts = mapOf(
      "45.00" to 4_500L, "$45" to 4_500L, "$1,234.56" to 123_456L, "1234.5" to 123_450L, ".50" to 50L, "0.00" to 0L, "+12.30" to 1_230L,
      "-45.00" to -4_500L, "$-45.00" to -4_500L, "-$45.00" to -4_500L, "(45.00)" to -4_500L, "($1,234.56)" to -123_456L, "45.00-" to -4_500L,
      "\u221245.00" to -4_500L, "\u201345.00" to -4_500L, "- 45.00" to -4_500L, "45.00 DR" to -4_500L, "45.00 CR" to 4_500L, "45.00CR" to 4_500L,
      "USD 45.00" to 4_500L, "45.00 USD" to 4_500L, "US$45.00" to 4_500L,
      "1.234,56" to 123_456L, "-45,00" to -4_500L, "1 234,56" to 123_456L, "1\u00A0234,56" to 123_456L, "1'234.50" to 123_450L,
      "1,234" to 123_400L, "1.234" to 123_400L, "1,234,567.89" to 123_456_789L, "1.234.567" to 123_456_700L, "45." to 4_500L,
      " 45.00 " to 4_500L, "\u20AC45,10" to 4_510L,
    )
    for ((text, cents) in amounts) assertEquals(text, cents, Money.read(text))
  }

  @Test
  fun `what is no amount is not read as one`() {
    for (text in listOf("", " ", "-", "$", "()", "abc", "12%", "1.2E+05", "1.2.3", "1,23,456.00", "12 34", "0.125", "1234,567", "1,234.5678", "05/03/2026", "4111111111111111", "--5", "(5", "5)", "NaN", "1,,234", "12-34", "45.00 45.00"))
      assertNull(text, Money.read(text))
  }

  /** With floating point, ten times ten cents are not one dollar. */
  @Test
  fun `cents stay exact however many are added`() {
    assertEquals(100L, List(10) { Money.read("0.10")!! }.sum())
    assertEquals(1_000_003L, Money.read("10,000.03"))
    assertEquals(2_999L, Money.read("29.99"))
    assertEquals(435L, Money.read("4.35"))
  }

  @Test
  fun `amounts are shown the way people write them`() {
    assertEquals("$0.05", Money.show(5))
    assertEquals("$1,234.56", Money.show(123_456))
    assertEquals("-$45.00", Money.show(-4_500))
    assertEquals("$1,000,000.00", Money.show(100_000_000))
    assertEquals("-0.05", Money.plain(-5))
    assertEquals("1234.56", Money.plain(123_456))
  }

  @Test
  fun `amounts can be said in words`() {
    val amounts = mapOf("45 dollars" to 4_500L, "45 dollars and 20 cents" to 4_520L, "$45.20." to 4_520L, "1,200 dollars" to 120_000L, "45.20 dollars" to 4_520L, "1 dollar 5 cents" to 105L, "45" to 4_500L)
    for ((text, cents) in amounts) assertEquals(text, cents, Money.said(text))
    assertNull(Money.said("some dollars"))
    assertNull(Money.said(""))
  }

  @Test
  fun `what is written can be read again`() {
    for (cents in listOf(0L, 1, -1, 99, 100, -12_345, 99_999_999, Money.MOST)) {
      assertEquals(cents, Money.read(Money.show(cents)))
      assertEquals(cents, Money.read(Money.plain(cents)))
    }
    assertNull("more than a person has", Money.read(Money.plain(Money.MOST + 1)))
  }
}
