package com.example.claims

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Vault
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LedgerTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val ledger = Ledger(application)

  private fun day(text: String) = Day.parse(text)!!
  private fun found(day: String, what: String, cents: Long) = Found(day(day), what, cents)
  private fun months() = runBlocking { Ledger(application).months.first() }
  private fun entries() = months().flatMap { it.entries }

  @Test
  fun `payments stay after a restart, newest first`() = runBlocking {
    val added = ledger.add(listOf(found("2026-05-03", "Gym", -4_500), found("2026-06-01", "Benefit", 148_000), found("2026-05-20", "Pharmacy", -1_250)), "may.csv")

    assertEquals(Ledger.Added(new = 3, known = 0), added)
    assertEquals(listOf("Benefit", "Pharmacy", "Gym"), entries().map { it.what })
    assertEquals("may.csv", entries().first().from)
  }

  @Test
  fun `each month has its sums, in whole cents`() = runBlocking {
    ledger.add(listOf(found("2026-05-03", "a", -10), found("2026-05-03", "b", -20), found("2026-05-31", "c", 100), found("2026-06-01", "d", 7)), "x")

    val (june, may) = months()
    assertEquals("May 2026", may.name)
    assertEquals(listOf(100L, -30L, 70L), listOf(may.cameIn, may.wentOut, may.left))
    assertEquals(7L, june.left)
  }

  @Test
  fun `the same statement twice adds nothing, and an overlapping one only what is new`() = runBlocking {
    val first = listOf(found("2026-05-03", "CITY GYM", -4_500), found("2026-05-04", "Shop", -100))
    ledger.add(first, "a.csv")

    assertEquals(Ledger.Added(new = 0, known = 2), ledger.add(first, "a again.csv"))
    assertEquals(Ledger.Added(new = 1, known = 1), ledger.add(listOf(found("2026-05-03", "City  Gym ", -4_500), found("2026-06-04", "Shop", -100)), "b.csv"))
    assertEquals(3, entries().size)
  }

  /** Two coffees on one day are two coffees. */
  @Test
  fun `equal lines in one statement are all kept, and still known the next time`() = runBlocking {
    val coffees = List(2) { found("2026-05-03", "Coffee", -450) }

    assertEquals(Ledger.Added(2, 0), ledger.add(coffees, "a.csv"))
    assertEquals(Ledger.Added(0, 2), ledger.add(coffees, "a.csv"))
    assertEquals(Ledger.Added(1, 2), ledger.add(coffees + coffees.first(), "a.csv"))
  }

  @Test
  fun `a payment that the user has changed is still known when its statement comes again`() = runBlocking {
    val gym = found("2026-05-03", "GYM 0441", -4_500)
    ledger.add(listOf(gym), "a.csv")
    val entry = entries().single()

    ledger.save(entry.copy(what = "My gym", kind = Kind.Medical, day = day("2026-04-30")))

    assertEquals(Ledger.Added(0, 1), ledger.add(listOf(gym), "a.csv"))
    assertEquals("My gym", entries().single().what)
    assertEquals("April 2026", months().single().name)
  }

  @Test
  fun `what the user types in is always added`() = runBlocking {
    repeat(2) { ledger.addAnyway(found("2026-05-03", "Coffee", -450), Kind.Other, "You", isChecked = true) }

    assertEquals(2, entries().size)
    assertEquals(2, entries().map { it.id }.toSet().size)
  }

  /** The list on the screen needs a different id for each of them, or it breaks. */
  @Test
  fun `no two payments share an id, also after one was put into another month`() = runBlocking {
    val coffee = found("2026-05-03", "Coffee", -450)
    ledger.addAnyway(coffee, Kind.Other, "You", isChecked = true)
    ledger.save(entries().single().copy(day = day("2026-04-30")))

    ledger.addAnyway(coffee, Kind.Other, "You", isChecked = true)

    assertEquals(2, entries().size)
    assertEquals(2, entries().map { it.id }.toSet().size)
  }

  @Test
  fun `what nobody has checked is in no sum until it is`() = runBlocking {
    ledger.addAnyway(found("2026-05-03", "From Alex", 12_000), Kind.Income, "Pay app", isChecked = false)
    assertEquals(0L, months().single().cameIn)

    ledger.save(entries().single().copy(isChecked = true))

    assertEquals(12_000L, months().single().cameIn)
  }

  @Test
  fun `a payment that is also on a statement is noticed`() = runBlocking {
    ledger.addAnyway(found("2026-05-03", "From Alex", 12_000), Kind.Income, "Pay app", isChecked = false)
    ledger.add(listOf(found("2026-05-05", "ZELLE ALEX S", 12_000), found("2026-05-20", "OTHER", 12_000), found("2026-05-03", "MINUS", -12_000)), "may.csv")
    val all = entries()

    assertEquals("ZELLE ALEX S", Ledger.twinOf(all.single { !it.isChecked }, all)?.what)
    assertNull(Ledger.twinOf(all.single { it.what == "OTHER" }, all))
  }

  /** The normal order: first the notification, and the statement at the end of the month. */
  @Test
  fun `what the user has confirmed or written down is found again in the statement`() = runBlocking {
    ledger.addAnyway(found("2026-05-03", "From Alex", 12_000), Kind.Income, "Pay app", isChecked = true)
    ledger.addAnyway(found("2026-05-10", "To City Gym", -4_500), Kind.Other, "Bank", isChecked = false)
    val statement = listOf(found("2026-05-05", "ZELLE ALEX S", 12_000), found("2026-05-06", "ZELLE SAM", 12_000), found("2026-05-10", "CITY GYM", -4_500), found("2026-05-20", "ZELLE ALEX S", 12_000))

    assertEquals("each one counts once, and only what is checked", mapOf(0 to "From Alex"), ledger.twins(statement).mapValues { it.value.what })

    ledger.add(statement, "may.csv")
    assertEquals("the same statement again is known anyway", emptyMap<Int, Entry>(), ledger.twins(statement))
  }

  /** Android keeps what it could not write in memory, and would write it down with the next change. */
  @Test
  fun `a save that fails on a full phone costs nothing, also later`() = runBlocking {
    ledger.add(listOf(found("2026-05-03", "Gym", -4_500)), "a.csv")
    val folder = File(application.dataDir, "shared_prefs")
    val aside = File(application.dataDir, "aside")
    assertTrue(folder.renameTo(aside) && folder.createNewFile())
    assertNull(ledger.add(listOf(found("2026-05-04", "Shop", -100)), "a.csv"))
    assertTrue(folder.delete() && aside.renameTo(folder))

    assertEquals(listOf("Gym"), entries().map { it.what })
    assertTrue(Vault(application).update("something_else") { "1" })
    assertEquals(listOf("Gym"), entries().map { it.what })
    assertTrue(months().all { it.isWhole })
  }

  @Test
  fun `deleting one and clearing all`() = runBlocking {
    ledger.add(listOf(found("2026-05-03", "Gym", -4_500), found("2026-06-04", "Shop", -100)), "a.csv")

    assertTrue(ledger.delete(entries().first { it.what == "Gym" }))
    assertEquals(listOf("Shop"), entries().map { it.what })

    ledger.clear()
    assertEquals(emptyList<Month>(), months())
    assertEquals("files are left", 0, File(application.filesDir, "vault_files").listFiles()!!.size)
  }

  @Test
  fun `search finds words, kinds, months and amounts`() = runBlocking {
    ledger.add(listOf(found("2026-05-03", "City Gym", -4_500), found("2026-06-04", "AFLAC PAYMENT", 123_456)), "a.csv")
    val all = entries()

    fun search(words: String) = all.filter { Ledger.fits(it, words) }.map { it.what }
    assertEquals(listOf("City Gym"), search("gym"))
    assertEquals(listOf("City Gym"), search(" CITY  45.00"))
    assertEquals(listOf("City Gym"), search("45"))
    assertEquals(listOf("AFLAC PAYMENT"), search("june"))
    assertEquals(listOf("AFLAC PAYMENT"), search("1,234.56"))
    assertEquals(listOf("AFLAC PAYMENT"), search("payout"))
    assertEquals(2, search("").size)
    assertEquals(emptyList<String>(), search("nothing like it"))
  }

  @Test
  fun `the ledger has an end, and says so before anything is saved`() = runBlocking {
    val small = Ledger(application, most = 3)
    small.add(listOf(found("2026-05-03", "a", -1), found("2026-05-03", "b", -1)), "x")

    assertNull(small.add(listOf(found("2026-06-03", "c", -1), found("2026-06-03", "d", -1)), "x"))

    assertEquals(2, entries().size)
  }

  @Test
  fun `words of any kind survive`() = runBlocking {
    val words = "Caf\u00E9 \"Zur\" \\ {x} \uD83E\uDD77"
    ledger.add(listOf(found("2026-05-03", words, -1)), "a \"strange\" name.csv")

    assertEquals(words, entries().single().what)
  }

  @Test
  fun `five thousand payments are saved and read quickly, and one more touches one file`() = runBlocking {
    val many = List(5_000) { Found(day("2026-06-30") - it / 5, "Shop number $it", -(it.toLong() + 1)) }
    val begin = System.nanoTime()
    ledger.add(many, "many.csv")
    val all = months()
    val took = (System.nanoTime() - begin) / 1_000_000
    assertEquals(5_000, all.sumOf { it.entries.size })
    assertTrue("took $took ms", took < 8_000)
    val before = File(application.filesDir, "vault_files").list()!!.toSet()
    assertTrue("only ${before.size} files", before.size in 30..40)

    ledger.addAnyway(found("2026-06-15", "One more", -1), Kind.Other, "You", isChecked = true)

    val after = File(application.filesDir, "vault_files").list()!!.toSet()
    assertEquals(1, (after - before).size)
    assertEquals(1, (before - after).size)
    assertTrue("the vault itself stays small", application.getSharedPreferences(Vault.FILE, 0).getString("ledger", null)!!.length < 12_000)
  }

  @Test
  fun `a broken key store saves nothing and says so`() = runBlocking {
    phoneKeyStore.failOnce()

    assertNull(ledger.add(listOf(found("2026-05-03", "Gym", -1)), "x"))

    assertFalse(months().any())
  }

  @Test
  fun `the kind is guessed from the words`() {
    val kinds = mapOf(
      "ACME PAYROLL" to Kind.Income, "DIRECT DEP EXAMPLE INC" to Kind.Income, "AFLAC DES:CLAIM PMT" to Kind.Payout, "TRAVELERS CLAIM" to Kind.Payout,
      "SSA TREAS 310 XXSOC SEC" to Kind.Payout, "Zelle from Alex" to Kind.Other,
    )
    for ((words, kind) in kinds) assertEquals(words, kind, Kind.guess(words, 100))
    val out = mapOf(
      "PHARMACY #0441" to Kind.Medical, "Springfield Dental" to Kind.Medical, "EXAMPLE ELECTRIC AUTOPAY" to Kind.Bill, "RENT MAY" to Kind.Bill, "AFLAC PREMIUM" to Kind.Bill,
      "CORNER STORE" to Kind.Other, "Currently open" to Kind.Other, "PARENT TRANSFER" to Kind.Other,
    )
    for ((words, kind) in out) assertEquals(words, kind, Kind.guess(words, -100))
  }

  @Test
  fun `the file for a tax helper holds everything, and no cell can start a formula`() = runBlocking {
    ledger.add(listOf(found("2026-05-03", "Gym, \"City\"", -4_500), found("2025-12-31", "=SUM(A1:A9)", 123_456)), "may.csv")

    val text = LedgerFile.write(entries())

    assertEquals(
      listOf(
        "\uFEFFDate,Description,Kind,Amount,From,Checked",
        "2025-12-31,'=SUM(A1:A9),Other,1234.56,may.csv,yes",
        "2026-05-03,\"Gym, \"\"City\"\"\",Bill,-45.00,may.csv,yes",
        "",
      ),
      text.split("\r\n"),
    )
    assertEquals("2026 only", 2, LedgerFile.write(entries(), year = 2026).trim().lines().size)
    val table = Table.of(text, day("2026-06-01"))!!
    assertEquals("the app knows its own file", Ledger.Added(0, 2), ledger.add(table.read(table.guess()).found, "again"))
  }
}
