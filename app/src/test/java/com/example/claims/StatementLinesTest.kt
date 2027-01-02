package com.example.claims

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two long texts are what the app's own reader really made of two printed statements, with every slip it made. */
class StatementLinesTest {
  private val today = Day.of(2026, 2, 20)!!

  private fun read(vararg pages: String) = StatementLines.read(pages.toList(), today)

  private fun Table.Reading.lines() = found.map { "${it.day} ${it.what} ${it.cents}" }

  @Test
  fun `a statement with one part for deposits and one for withdrawals`() {
    val reading = read(
      """
      Statement period 12/15/2025 through 01/14/2026

      Beginning balance on December 15, 2025 $1,000.00
      Deposits and other additions

      Date Description Amount
      12/20/25 SSA TREAS 310 XXSOC SEC DES:BENEFIT 1,480.00
      01/03/26 AFLAC DES:CLAIM PMT 1D:12345 350.25
      01/05/26 Zelle payment from ALEX SAMPLE 40.00
      Total deposits and other additions $1,870.25
      Withdrawals and other subtractions

      12/22/25 CITY GYM PURCHASE 12/21 SPRINGFIELD -45.00
      12/28/25 Example Power AUTOPAY -120.33
      01/02/26 RENT CHECK 1021 -900.00
      01/09/26 PHARMACY #0441 COPAY -12.50
      Total withdrawals and other subtractions -$1,077.83
      """.trimIndent(),
    )

    assertEquals(
      listOf(
        "2025-12-20 SSA TREAS 310 XXSOC SEC DES:BENEFIT 148000", "2026-01-03 AFLAC DES:CLAIM PMT 1D:12345 35025", "2026-01-05 Zelle payment from ALEX SAMPLE 4000",
        "2025-12-22 CITY GYM PURCHASE 12/21 SPRINGFIELD -4500", "2025-12-28 Example Power AUTOPAY -12033", "2026-01-02 RENT CHECK 1021 -90000", "2026-01-09 PHARMACY #0441 COPAY -1250",
      ),
      reading.lines(),
    )
    assertTrue(reading.found.all { it.isSure })
    assertEquals(emptyList<String>(), reading.skipped)
  }

  /** No minus anywhere. The balance says which way the money went. */
  @Test
  fun `a statement with a running balance and dates without a year`() {
    val reading = read(
      """
      Example Credit Union

      Statement Date: Jan 31, 2026

      DATE TRANSACTION DETAIL WITHDRAWALS DEPOSITS BALANCE
      Previous Balance 500.00

      01/03 ACH Deposit ACME PAYROLL 1,200.00 1,700.00

      01/05 POS Purchase CORNER STORE 23.10 1,676.90
      Springfield OR Card 1234

      01/09 ACH Withdrawal EXAMPLE WATER 61.00 1,615.90

      01/31 Dividend Earned 0.12 1,616.02
      Ending Balance 1,616.02
      """.trimIndent(),
    )

    assertEquals(
      listOf("2026-01-03 ACH Deposit ACME PAYROLL 120000", "2026-01-05 POS Purchase CORNER STORE -2310", "2026-01-09 ACH Withdrawal EXAMPLE WATER -6100", "2026-01-31 Dividend Earned 12"),
      reading.lines(),
    )
    assertTrue(reading.found.all { it.isSure })
  }

  @Test
  fun `December on a statement of January was last year`() {
    assertEquals(
      listOf("2025-12-30 GYM -4500", "2026-01-02 GYM -4500"),
      read("Statement period December 15, 2025 to January 14, 2026\n12/30 GYM -45.00\n01/02 GYM -45.00").lines(),
    )
  }

  @Test
  fun `where nothing says which way the money went, it is a guess and says so`() {
    val reading = read("01/05/2026 CORNER STORE 23.10\n01/06/2026 PAYROLL DEPOSIT 900.00")

    assertEquals(listOf("2026-01-05 CORNER STORE -2310", "2026-01-06 PAYROLL DEPOSIT 90000"), reading.lines())
    assertFalse(reading.found.any { it.isSure })
  }

  @Test
  fun `lines that ran together are taken apart again`() {
    assertEquals(
      listOf("2026-01-05 CORNER STORE PURCHASE 01/04 -2310", "2026-01-06 CITY GYM MONTHLY -4500", "2026-01-07 RENT -90000"),
      read("01/05/2026 CORNER STORE PURCHASE 01/04 -23.10 01/06/2026 CITY GYM MONTHLY -45.00 01/07/2026 RENT -900.00").lines(),
    )
  }

  @Test
  fun `a payment on two lines is put together`() {
    assertEquals(
      listOf("2026-01-05 ONLINE TRANSFER TO SAVINGS REF 77 -5000", "2026-01-06 GYM -4500"),
      read("01/05/2026 ONLINE TRANSFER TO\nSAVINGS REF 77 -50.00\n01/06/2026 GYM -45.00").lines(),
    )
  }

  @Test
  fun `the amount may stand before the words, and checks have only a number`() {
    assertEquals(listOf("2026-01-05 CORNER STORE -2310"), read("01/05/2026 -23.10 CORNER STORE").lines())
    assertEquals(listOf("2026-01-05 Check 1021 -90000", "2026-01-07 Check 1022 -5000"), read("Checks paid\n1021 01/05/2026 900.00 1022* 01/07/2026 50.00").lines())
  }

  @Test
  fun `slips of the reader are forgiven where they are clear`() {
    assertEquals(
      listOf("2026-01-05 GYM -4500", "2026-01-06 RENT -123456", "2026-01-07 WATER -6100", "2026-01-08 SHOP -500"),
      read("01/05/2026 GYM -S45.00\n01/06/2026 RENT -1, 234.56 |\n| 01/07/2026 WATER (61.00)\n01/08/2026 SHOP \u20145.00 ~").lines(),
    )
  }

  @Test
  fun `credits and debits that are marked with letters`() {
    assertEquals(listOf("2026-01-05 GYM -4500", "2026-01-06 REFUND 1000"), read("01/05/2026 GYM 45.00 DR\n01/06/2026 REFUND 10.00 CR").lines())
  }

  @Test
  fun `balances, sums and tables of daily balances are no payments`() {
    assertEquals(
      emptyList<String>(),
      read("01/05/2026 Ending balance 900.00\n01/05/2026 Total fees 10.00\nDaily balances\n01/05 2,480.00 01/06 2,435.00 01/07 1,535.00\n02/10/2026 Minimum payment due 35.00\nPage 1 of 3\n").lines(),
    )
  }

  @Test
  fun `a line with a date and an amount that makes no sense is shown to the user`() {
    val reading = read("01/05/2026 GYM -45.00\n99/99/2026 BROKEN LINE -12.00")

    assertEquals(1, reading.found.size)
    assertEquals(listOf("99/99/2026 BROKEN LINE -12.00"), reading.skipped)
  }

  @Test
  fun `a part that goes on over the page stays the same part`() {
    assertEquals(listOf("2026-01-05 ONE -100", "2026-01-06 TWO -200"), read("Withdrawals\n01/05/2026 ONE 1.00", "01/06/2026 TWO 2.00").lines())
  }

  /** The names of the parts differ from bank to bank, and a wrong "in" would look like income. */
  @Test
  fun `a part that the reader knows less well is never taken for money that came in`() {
    for (heading in listOf("Electronic Payments", "Online and Electronic Banking Deductions", "Other Withdrawals", "Service Charges and Fees", "Something Nobody Knows")) {
      val reading = read("Electronic Deposits\n01/03 ACME PAYROLL 1,480.00\nSubtotal: 1,480.00\n$heading\n01/05 CARD PURCHASE, CORNER STORE 23.10\n01/06 EXAMPLE POWER 120.33")
      assertEquals(heading, listOf(148_000L, -2_310L, -12_033L), reading.found.map { it.cents })
    }
    assertEquals(listOf(5_000L), read("Payments and Other Credits\n01/05 THANK YOU 50.00").found.map { it.cents })
  }

  @Test
  fun `the second line of a payment does not start a new part`() {
    val reading = read("Withdrawals\n01/05 ONLINE PMT 45.00\nEXAMPLE CREDIT CARD AUTOPAY\n01/06 EXAMPLE HOMES RENT 900.00\nEXAMPLE DEPOSIT INFO\n01/07 WATER 61.00")
    assertEquals(listOf(-4_500L, -90_000L, -6_100L), reading.found.map { it.cents })
    assertFalse("sure, though nothing says so", reading.found.last().isSure)
  }

  @Test
  fun `a payment that can't be read is shown to the user, and not just missing`() {
    for (line in listOf("O1/06 EXAMPLE HOMES RENT 900.00", "01/O7 CITY GYM 45.00", "0108 WATER 61.00", "PHARMACY COPAY 12.50", "01/06 RENT 900.O0", "01/07 CITY GYM 45 00")) {
      val reading = read("01/03 ACME PAYROLL 1,480.00\n$line")
      assertEquals(line, listOf(line), reading.skipped)
      assertEquals(1, reading.found.size)
    }
  }

  @Test
  fun `what is printed around the payments is not shown as left out`() {
    val reading = read("January 1, 2026 through January 31, 2026\nDeposits and Other Credits 3 1,480.00\nEnding Balance 900.00\nTotal fees 10.00\n01/03 ACME PAYROLL 1,480.00\nPage 2 of 5")
    assertEquals(emptyList<String>(), reading.skipped)
  }

  @Test
  fun `24-7 in the small print is no date`() {
    val page = "We are here 24/7 at 1-800-555-0100. Call 24/7.\nStatement for January 2026\n01/03 RENT -900.00\n01/05 WATER -61.00"
    assertEquals(listOf("2026-01-03 RENT -90000", "2026-01-05 WATER -6100"), read(page).lines())
    assertTrue("nothing says what stands first", StatementLines.isOrderUnclear(listOf(page), today))
    assertFalse(StatementLines.isOrderUnclear(listOf("$page\n01/31 GYM -45.00"), today))
  }

  @Test
  fun `no text at all makes the reader fall over, and a long one takes no time`() {
    val pieces = listOf("01/05", "01/05/2026", " ", " ", "\n", "45.00", "-", "(", ")", "$", "1,2", "Jan 5", "GYM", "Total", "CR", "1021", "*", "|", ",", ".")
    val random = java.util.Random(7)
    repeat(2_000) { read((0..random.nextInt(60)).joinToString("") { pieces[random.nextInt(pieces.size)] }) }

    val begin = System.nanoTime()
    read("01/05 words and ".repeat(4_000), (1..3_000).joinToString("\n") { "01/05/2026 SHOP NUMBER $it -1.00" })
    assertTrue("took too long", System.nanoTime() - begin < 6_000_000_000)
  }
}
