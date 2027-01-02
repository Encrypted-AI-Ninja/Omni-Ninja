package com.example.claims

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.QuietMainThread
import com.example.claims.StatementImport.State
import com.example.grab.TextReader
import com.example.onPhone
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatementImportTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val quietMainThread = QuietMainThread()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val ledger = Ledger(application)
  private val work = StatementImport(application, CoroutineScope(Dispatchers.Main.immediate), ledger)
  private val seen = mutableListOf<String>()

  @After fun tearDown() {
    PageCamera.use(null)
    TextReader.use(null)
  }

  private fun file(content: ByteArray): Uri = Uri.parse("content://bank/statement").also { shadowOf(application.contentResolver).registerInputStreamSupplier(it) { content.inputStream() } }

  private fun file(content: String) = file(content.toByteArray())

  private fun settle() = onPhone {
    while (work.state is State.Busy) {
      (work.state as State.Busy).text.let { if (it !in seen) seen += it }
      delay(1)
    }
  }

  private fun open(uri: Uri): State {
    onPhone { work.open(uri) }
    settle()
    return work.state
  }

  private fun entries() = runBlocking { ledger.months.first() }.flatMap { it.entries }

  private val csv = "Date,Description,Amount\n03/25/2026,CITY GYM,-45.00\n03/26/2026,PAYROLL,900.00\n,Total,855.00\n"

  @Test
  fun `a statement is shown first and saved only after a tap`() {
    assertEquals(State.Check, open(file(csv)))
    assertEquals(listOf("CITY GYM", "PAYROLL"), work.found.map { it.what })
    assertEquals(1, work.skipped.size)
    assertEquals("saves by itself", 0, entries().size)

    onPhone { work.save() }
    settle()

    assertEquals(State.Done(Ledger.Added(2, 0)), work.state)
    assertEquals(listOf(-4_500L, 90_000L), entries().map { it.cents }.sorted())
  }

  @Test
  fun `what is left out stays out, and what was turned around goes the other way`() {
    open(file(csv))
    onPhone {
      work.leaveOut(0)
      work.turn(1)
      work.save()
    }
    settle()

    assertEquals(listOf("PAYROLL -90000"), entries().map { "${it.what} ${it.cents}" })
  }

  @Test
  fun `a second time everything is known`() {
    repeat(2) {
      open(file(csv))
      onPhone { work.save() }
      settle()
    }

    assertEquals(State.Done(Ledger.Added(0, 2)), work.state)
    assertEquals(2, entries().size)
  }

  @Test
  fun `a correction reads the file again and forgets the ticks`() {
    open(file("Date,Description,Amount\n03/05/2026,GYM,45.00\n"))
    assertTrue(work.isOrderUnclear)
    onPhone {
      work.leaveOut(0)
      work.correct(work.columns.copy(order = DateOrder.DayFirst, isFlipped = true))
    }
    settle()
    onPhone { while (work.found.single().cents > 0) delay(1) }

    assertEquals(Found(Day.parse("2026-05-03")!!, "GYM", -4_500), work.line(0))
    assertEquals(1, work.chosen)
  }

  @Test
  fun `what is no statement is turned away in plain words`() {
    fun problem(uri: Uri) = (open(uri) as State.Problem).message
    assertTrue("can't find a list" in problem(file("Hello there")))
    assertTrue("spreadsheet" in problem(file("PK\u0003\u0004stuff")))
    assertTrue("too big" in problem(file(ByteArray(9 * 1024 * 1024) { 'a'.code.toByte() })))
    assertTrue("could not open" in problem(Uri.parse("content://nobody/there")))
    assertTrue("could not open" in problem(Uri.parse("file:///data/data/x")))
  }

  @Test
  fun `while nothing can be saved, it says so and keeps what was there`() {
    open(file(csv))
    phoneKeyStore.failOnce()
    onPhone { work.save() }
    settle()

    assertTrue("could not save" in (work.state as State.Problem).message)
    assertEquals(0, entries().size)
  }

  /** The pages are drawn by Android, which the test does not have. Everything after that is the app's own. */
  private fun pdf(vararg pages: String?): Uri {
    val pictures = pages.map { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888) }
    PageCamera.use { _, _, each -> pictures.forEachIndexed { i, picture -> each(picture, i + 1, pictures.size) } }
    TextReader.use { picture -> delay(5); pages[pictures.indexOf(picture)] }
    return file("%PDF-1.7 and so on")
  }

  @Test
  fun `a PDF is read page by page, and shown before anything is saved`() {
    val state = open(pdf("Statement period 03/01/2026 to 03/31/2026\nWithdrawals\n03/25 CITY GYM 45.00", "03/26 EXAMPLE POWER 120.33\nDeposits\n03/27 PAYROLL 900.00"))

    assertEquals(State.Check, state)
    assertNull("a PDF has no columns", work.table)
    assertEquals(listOf("2026-03-25 CITY GYM -4500", "2026-03-26 EXAMPLE POWER -12033", "2026-03-27 PAYROLL 90000"), work.found.map { "${it.day} ${it.what} ${it.cents}" })
    assertTrue("$seen", "Reading page 2 of 2..." in seen)
    assertEquals(0, entries().size)
  }

  @Test
  fun `PDFs that can't be read say what to do`() {
    fun problem(uri: Uri) = (open(uri) as State.Problem).message
    assertTrue("no payments" in problem(pdf("Just a letter")))
    assertTrue("can't read the words" in problem(pdf(null)))
    assertTrue("more than 40 pages" in problem(pdf(*Array(41) { "x" })))
    for ((trouble, words) in listOf(SecurityException() to "password", IOException() to "Downloads", IllegalArgumentException("not seekable") to "Downloads", OutOfMemoryError() to "no room")) {
      val uri = pdf("x")
      PageCamera.use { _, _, _ -> throw trouble }
      assertTrue(words, words in problem(uri))
    }
  }

  @Test
  fun `stopping throws everything away`() {
    onPhone { work.open(pdf("03/25/2026 GYM -1.00")) }
    onPhone { work.cancel() }
    onPhone { delay(100) }

    assertEquals(State.Idle, work.state)
    assertEquals(emptyList<Found>(), work.found)
  }
}
