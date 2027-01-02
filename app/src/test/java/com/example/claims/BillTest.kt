package com.example.claims

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BillTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private fun day(text: String) = Day.parse(text)!!
  private fun bill(first: String, rhythm: Rhythm, paid: String? = null) = Bill("1", "Gym", 4_500, rhythm, day(first), paid = paid?.let(::day))

  /** The 31st may not become the 28th for ever after February. */
  @Test
  fun `a bill on the last day of a month stays on the last day`() {
    val bill = bill("2026-01-31", Rhythm.Month)

    assertEquals("2026-02-28", bill.next(day("2026-02-01")).toString())
    assertEquals("2026-03-31", bill.next(day("2026-03-01")).toString())
    assertEquals("2026-04-30", bill.next(day("2026-04-01")).toString())
    assertEquals("2028-02-29", bill.next(day("2028-02-01")).toString())
  }

  @Test
  fun `weeks, two weeks, quarters and years`() {
    assertEquals("2026-05-10", bill("2026-05-03", Rhythm.Week).next(day("2026-05-04")).toString())
    assertEquals("2026-05-17", bill("2026-05-03", Rhythm.TwoWeeks).next(day("2026-05-04")).toString())
    assertEquals("2026-02-28", bill("2025-11-30", Rhythm.Quarter).next(day("2026-01-01")).toString())
    assertEquals("a leap day", "2027-02-28", bill("2024-02-29", Rhythm.Year).next(day("2026-03-01")).toString())
    assertEquals("2028-02-29", bill("2024-02-29", Rhythm.Year).next(day("2027-03-01")).toString())
  }

  @Test
  fun `due today is due today`() {
    for (rhythm in Rhythm.entries) assertEquals(rhythm.name, day("2026-05-03"), bill("2026-05-03", rhythm).next(day("2026-05-03")))
  }

  @Test
  fun `a bill that comes only once is over afterwards`() {
    val bill = bill("2026-05-03", Rhythm.Once)

    assertEquals(day("2026-05-03"), bill.next(day("2026-01-01")))
    assertNull(bill.next(day("2026-05-04")))
    assertEquals(day("2026-05-03"), bill.missed(day("2026-05-04")))
    assertNull(bill.copy(paid = day("2026-05-03")).missed(day("2026-05-04")))
  }

  @Test
  fun `a bill that nobody has paid is asked about until it is`() {
    val bill = bill("2026-01-31", Rhythm.Month)

    assertEquals("2026-02-28", bill.missed(day("2026-03-05")).toString())
    assertNull("not due yet", bill.missed(day("2026-01-31")))

    val paid = bill.copy(paid = day("2026-02-28"))
    assertNull(paid.missed(day("2026-03-05")))
    assertEquals("2026-03-31", paid.next(day("2026-03-05")).toString())
  }

  @Test
  fun `paying ahead moves on to the one after it`() {
    assertEquals("2026-06-03", bill("2026-05-03", Rhythm.Month, paid = "2026-05-03").next(day("2026-05-01")).toString())
  }

  @Test
  fun `bills stay after a restart, encrypted`() = runBlocking {
    val bill = Bill(Bill.newId(), "City \"Gym\"", -4_500, Rhythm.Month, day("2026-05-31"), daysBefore = 7, paid = day("2026-04-30"))
    assertTrue(Bills(application).save(bill))

    assertEquals(listOf(bill), Bills(application).all.first())

    Bills(application).save(bill.copy(name = "Other"))
    assertEquals(listOf("Other"), Bills(application).all.first().map { it.name })
    Bills(application).delete(bill.id)
    assertEquals(emptyList<Bill>(), Bills(application).all.first())
  }

  private fun entry(day: String, what: String, cents: Long) = Entry("$day$what", day(day), what, cents, Kind.Other, "x")

  @Test
  fun `what comes every month is offered as a bill`() {
    val entries = listOf(
      entry("2026-01-31", "CITY GYM #0441 01/31", -4_500), entry("2026-02-28", "CITY GYM #0441 02/28", -4_500), entry("2026-03-31", "CITY GYM #0441 03/31", -4_500),
      entry("2026-01-09", "EXAMPLE POWER", -12_033), entry("2026-02-10", "EXAMPLE POWER", -9_870), entry("2026-03-09", "EXAMPLE POWER", -11_000),
      entry("2026-01-02", "CORNER STORE", -2_310), entry("2026-01-05", "CORNER STORE", -310), entry("2026-02-20", "CORNER STORE", -9_310),
      entry("2026-01-20", "BENEFIT", 148_000), entry("2026-02-20", "BENEFIT", 148_000), entry("2026-03-20", "BENEFIT", 148_000),
    )

    val offers = BillFinder.find(entries, bills = emptyList(), ignored = emptySet(), today = day("2026-04-02"))

    assertEquals(listOf("City Gym", "Example Power"), offers.map { it.name })
    assertEquals(listOf(4_500L, 11_000L), offers.map { it.cents })
    assertEquals(listOf(Rhythm.Month, Rhythm.Month), offers.map { it.rhythm })
    assertEquals("the last day of April", "2026-04-30", offers.first().next(day("2026-04-02")).toString())
  }

  @Test
  fun `after February, a bill of the 31st is offered for the 31st`() {
    val entries = listOf("2025-12-31", "2026-01-31", "2026-02-28").map { entry(it, "CITY GYM", -4_500) }

    assertEquals("2026-03-31", BillFinder.find(entries, emptyList(), emptySet(), day("2026-03-02")).single().next(day("2026-03-02")).toString())
  }

  @Test
  fun `other rhythms are found, too`() {
    fun rhythm(vararg days: String) = BillFinder.find(days.map { entry(it, "SOMETHING", -999) }, emptyList(), emptySet(), today = day(days.max()) + 1).singleOrNull()?.rhythm

    assertEquals(Rhythm.Week, rhythm("2026-05-01", "2026-05-08", "2026-05-15", "2026-05-22"))
    assertEquals(Rhythm.TwoWeeks, rhythm("2026-05-01", "2026-05-15", "2026-05-29"))
    assertEquals(Rhythm.Quarter, rhythm("2025-10-15", "2026-01-15", "2026-04-15"))
    assertEquals(Rhythm.Year, rhythm("2025-04-15", "2026-04-15"))
    assertNull(rhythm("2026-04-15", "2026-05-15"))
    assertNull(rhythm("2026-04-15", "2026-04-15", "2026-04-15"))
  }

  @Test
  fun `what is a bill already, was refused, or has stopped is not offered`() {
    val entries = listOf("2026-01-05", "2026-02-05", "2026-03-05").map { entry(it, "CITY GYM", -4_500) }

    assertEquals(0, BillFinder.find(entries, listOf(bill("2026-01-05", Rhythm.Month).copy(name = "City gym")), emptySet(), day("2026-03-20")).size)
    assertEquals(0, BillFinder.find(entries, emptyList(), setOf("city gym"), day("2026-03-20")).size)
    assertEquals(0, BillFinder.find(entries, emptyList(), emptySet(), day("2026-06-20")).size)
    assertEquals(1, BillFinder.find(entries, emptyList(), emptySet(), day("2026-03-20")).size)
  }
}
