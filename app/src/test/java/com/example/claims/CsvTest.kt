package com.example.claims

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvTest {
  private val today = Day.of(2026, 6, 15)!!

  private fun table(text: String) = Table.of(text, today)!!

  /** What the app understands by itself: day, words and amount. */
  private fun read(text: String) = table(text).let { it.read(it.guess()) }.found.map { "${it.day} ${it.what} ${it.cents}" }

  @Test
  fun `an ordinary list with one amount column`() {
    val text = "Date,Description,Amount\r\n05/03/2026,CITY GYM,-45.00\r\n05/04/2026,\"PAYROLL, ACME\",\"1,200.00\"\r\n"

    assertEquals(listOf("2026-05-03 CITY GYM -4500", "2026-05-04 PAYROLL, ACME 120000"), read(text))
  }

  @Test
  fun `separators are found by themselves`() {
    for (mark in listOf(",", ";", "\t", "|")) {
      val rows = listOf(listOf("Date", "Description", "Amount"), listOf("2026-05-03", "Gym; fees", "-45.00"), listOf("2026-05-04", "Rent", "-900.00"))
      val text = rows.joinToString("\n") { row -> row.joinToString(mark) { if (mark in it) "\"$it\"" else it } }
      assertEquals("with '$mark'", listOf("2026-05-03 Gym; fees -4500", "2026-05-04 Rent -90000"), read(text))
    }
  }

  @Test
  fun `a list from Europe with semicolons, decimal commas and points in the dates`() {
    val text = "Datum;Beschreibung;Betrag\n31.05.2026;Strom;-85,20\n03.05.2026;Gehalt;1.200,00\n"

    assertEquals(listOf("2026-05-31 Strom -8520", "2026-05-03 Gehalt 120000"), read(text))
  }

  @Test
  fun `separate columns for money out and money in`() {
    val text = "Posted Date,Payee,Withdrawals,Deposits,Balance\n5/3/26,Gym,45.00,,955.00\n5/4/26,Benefit,0.00,\"1,500.00\",\"2,455.00\"\n5/5/26,Phone,-30.00,,2425.00\n"

    assertEquals(listOf("2026-05-03 Gym -4500", "2026-05-04 Benefit 150000", "2026-05-05 Phone -3000"), read(text))
  }

  @Test
  fun `brackets mean money out`() {
    assertEquals(listOf("2026-05-03 Gym -4500"), read("Date,Memo,Amount\n2026-05-03,Gym,($45.00)\n"))
  }

  @Test
  fun `a column says whether it was a debit or a credit`() {
    val text = "Date,Description,Amount,Transaction Type\n5/3/2026,Gym,45.00,debit\n5/4/2026,Refund,45.00,credit\n"

    assertEquals(listOf("2026-05-03 Gym -4500", "2026-05-04 Refund 4500"), read(text))
  }

  @Test
  fun `amounts that carry their own sign do not follow the type column`() {
    val text = "Date,Description,Type,Amount\n5/3/2026,Gym,DEBIT,-45.00\n5/4/2026,Refund,CREDIT,45.00\n"

    assertEquals(listOf("2026-05-03 Gym -4500", "2026-05-04 Refund 4500"), read(text))
  }

  @Test
  fun `quotes, doubled quotes, separators and line breaks inside a field`() {
    val text = "Date,Description,Amount\n2026-05-03,\"Joe's \"\"Best\"\" Gym,\nMain Street\",-45.00\n2026-05-04,5\" pipe,-3.00\n"

    assertEquals(listOf("2026-05-03 Joe's \"Best\" Gym, Main Street -4500", "2026-05-04 5\" pipe -300"), read(text))
  }

  /** One missing quote may not swallow the rest of the year. */
  @Test
  fun `a quote that never ends costs one field and not the file`() {
    val rows = (1..28).joinToString("\n") { "2026-05-${it.toString().padStart(2, '0')},Gym $it,-1.00" }

    val found = read("Date,Description,Amount\n2026-04-30,\"Broken,-9.00\n$rows\n")

    assertEquals(29, found.size)
    assertEquals("2026-04-30 \"Broken -900", found.first())
  }

  @Test
  fun `a byte order mark and a line that names the separator are no data`() {
    assertEquals(listOf("2026-05-03 Gym -4500"), read("\uFEFFDate,Description,Amount\n2026-05-03,Gym,-45.00"))
    assertEquals(listOf("2026-05-03 Gym -4500"), read("sep=;\nDate;Description;Amount\n2026-05-03;Gym;-45.00"))
  }

  @Test
  fun `bytes become letters whatever the bank's computer uses`() {
    val text = "Date,Description,Amount\n2026-05-03,Caf\u00E9,-4.50\n"
    val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    for (bytes in listOf(
      text.toByteArray(), bom + text.toByteArray(), text.toByteArray(Charsets.ISO_8859_1),
      byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE), byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE),
    )) assertEquals(listOf("2026-05-03 Caf\u00E9 -450"), read(Letters.of(bytes)!!))
    assertNull("a picture is no text", Letters.of(ByteArray(200) { (it % 7).toByte() }))
  }

  @Test
  fun `lines above the header and sums below are left out and counted`() {
    val text = "Account: Checking\nPeriod,05/01/2026 to 05/31/2026\n\nDate,Description,Amount,Balance\n05/03/2026,Gym,-45.00,955.00\n,Ending balance,,955.00\nTotal,,-45.00,\n"
    val table = table(text)
    val reading = table.read(table.guess())

    assertEquals(listOf("2026-05-03 Gym -4500"), reading.found.map { "${it.day} ${it.what} ${it.cents}" })
    assertEquals(2, reading.skipped.size)
  }

  @Test
  fun `a list without a header is understood from what is in it`() {
    assertEquals(
      listOf("2026-05-03 CITY GYM -4500", "2026-05-14 PAYROLL 120000"),
      read("\"05/03/2026\",\"-45.00\",\"*\",\"\",\"CITY GYM\"\n\"05/14/2026\",\"1200.00\",\"*\",\"\",\"PAYROLL\"\n"),
    )
  }

  @Test
  fun `the balance is never taken for the amount`() {
    val columns = table("Date,Description,Running Bal.,Amount\n5/3/2026,Gym,955.00,-45.00").guess()

    assertEquals(3, columns.amount)
  }

  @Test
  fun `days above twelve show whether the day stands first`() {
    assertEquals(DateOrder.DayFirst, table("Date,Description,Amount\n03/05/2026,Gym,-1\n25/05/2026,Gym,-1").guess().order)
    assertEquals(DateOrder.MonthFirst, table("Date,Description,Amount\n03/05/2026,Gym,-1\n05/25/2026,Gym,-1").guess().order)
    val unclear = table("Date,Description,Amount\n03/05/2026,Gym,-1").guess()
    assertEquals(DateOrder.MonthFirst, unclear.order)
    assertTrue(table("Date,Description,Amount\n03/05/2026,Gym,-1").isOrderUnclear(unclear))
    assertFalse(table("Date,Description,Amount\n03/25/2026,Gym,-1").isOrderUnclear(table("Date,Description,Amount\n03/25/2026,Gym,-1").guess()))
  }

  @Test
  fun `the user corrects what was understood`() {
    val table = table("A,B,C,D\n03/05/2026,Gym,Springfield,45.00\n")
    val columns = table.guess().copy(date = 0, what = 2, amount = 3, out = null, into = null, order = DateOrder.DayFirst, isFlipped = true)

    assertEquals(listOf(Found(Day.of(2026, 5, 3)!!, "Springfield", -4_500)), table.read(columns).found)
  }

  @Test
  fun `short lines, long lines and empty lines do no harm`() {
    val text = "Date,Description,Amount\n\n2026-05-03\n2026-05-04,Gym,-1.00,extra,more\n,,\n2026-05-05,,-2.00\n\n"

    assertEquals(listOf("2026-05-04 Gym -100", "2026-05-05 No description -200"), read(text))
  }

  @Test
  fun `what is no list is turned away`() {
    assertNull(Table.of("", today))
    assertNull(Table.of("   \n\n ", today))
    assertNull("one column", Table.of("Hello\nmy friend", today))
  }

  @Test
  fun `amounts far too large and dates far away are skipped and not saved as nonsense`() {
    val table = table("Date,Description,Amount\n2026-05-03,Card,4111111111111111\n9999-99-99,Gym,-1.00\n0001-01-01,Gym,-1.00\n2026-05-04,Gym,-1.00\n")

    val reading = table.read(table.guess())

    assertEquals(1, reading.found.size)
    assertEquals(3, reading.skipped.size)
  }

  @Test
  fun `five thousand lines are read in a moment`() {
    val text = "Date,Description,Amount\n" + (0 until 5_000).joinToString("\n") { "${today - it % 900},\"Shop, number $it\",-${it % 90}.${(it % 90 + 10)}" }
    val begin = System.nanoTime()

    assertEquals(5_000, read(text).size)

    assertTrue("took too long", System.nanoTime() - begin < 3_000_000_000)
  }

  /** Files from elsewhere are full of surprises. None of them may crash the app. */
  @Test
  fun `no text at all makes the reader fall over`() {
    val pieces = listOf("\"", ",", ";", "\n", "\r", "\t", "Date", "Amount", "05/03/2026", "-45.00", "(", ")", "\u0000", "\uFEFF", "sep=", "|", " ", "'", "\uD83D\uDE00")
    val random = java.util.Random(7)
    repeat(3_000) {
      val text = (0..random.nextInt(40)).joinToString("") { pieces[random.nextInt(pieces.size)] }
      Table.of(text, today)?.let { table -> table.read(table.guess()) }
    }
  }
}
