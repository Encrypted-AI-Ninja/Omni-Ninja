package com.example.claims

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClaimTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val today = Day.parse("2026-05-03")!!

  private fun claims() = runBlocking { Claims(application).all.first() }

  @Test
  fun `a claim stays after a restart, with everything in it, and nothing of it can be read on the disk`() = runBlocking {
    val claim = ClaimTemplate.ShortTerm.claim("My back \"2026\"", today).copy(office = "Aflac", number = "SECRET-77", phone = "555 0100", notes = "two\nlines", status = Status.Waiting)
      .with(Step(Step.newId(), "Send it", day = today + 9, daysBefore = 3))
    assertTrue(Claims(application).save(claim))

    assertEquals(listOf(claim), claims())
    val disk = File(application.filesDir, "vault_files").listFiles()!!.joinToString { String(it.readBytes(), Charsets.ISO_8859_1) } + application.getSharedPreferences("vault", 0).all
    assertFalse("SECRET" in disk)
  }

  @Test
  fun `a tick is written into the history, and can be taken back`() {
    var claim = ClaimTemplate.ShortTerm.claim("x", today)
    val step = claim.steps.first()

    claim = claim.tick(step, today + 1)
    assertEquals(today + 1, claim.steps.first().done)
    assertEquals(Event(today + 1, "Done: ${step.name}"), claim.history.last())
    assertEquals(1 to claim.steps.size, claim.share)

    claim = claim.tick(claim.steps.first(), today + 2)
    assertEquals(null, claim.steps.first().done)
  }

  @Test
  fun `a new status is written into the history once`() {
    val claim = ClaimTemplate.Empty.claim("x", today).moveTo(Status.Denied, today).moveTo(Status.Denied, today + 1)

    assertEquals(listOf("Claim begun", "Now: Denied"), claim.history.map { it.text })
  }

  @Test
  fun `what is nearest comes first, and what has no day comes last`() {
    val claim = Claim("1", "x", steps = listOf(Step("a", "no day"), Step("b", "late", today + 9), Step("c", "soon", today + 1), Step("d", "done", today, done = today)))

    assertEquals(listOf("soon", "late", "no day"), claim.open.map { it.name })
  }

  /** ssa.gov: 60 days from the day on which the letter was received, which they take to be 5 days after its date at most. */
  @Test
  fun `after a letter from Social Security, its date is asked for, and no day is set by itself`() {
    var claim = ClaimTemplate.SocialSecurity.claim("SSDI", today)
    assertEquals("asks before there is a letter", 0, claim.waiting.size)

    claim = claim.tick(claim.steps.single { it.key == "letter" }, today)
    val step = claim.waiting.single()

    assertEquals("Denied: send the appeal", step.name)
    assertTrue("is set by itself", claim.steps.all { it.day == null })
    claim = claim.with(step.copy(day = today + 60))
    assertEquals("still asks when it is set", 0, claim.waiting.size)
  }

  /** If a letter takes three weeks, they still count from five days after its date, unless the user can show when it came. */
  /** The big button for a no is easier to find than the step further down. */
  @Test
  fun `a claim that is set to denied asks for the date on the letter, too`() {
    val claim = ClaimTemplate.SocialSecurity.claim("Mine", Day.of(2026, 5, 1)!!)
    assertEquals(0, claim.waiting.size)
    assertEquals(listOf("letter"), claim.moveTo(Status.Denied, Day.of(2026, 5, 2)!!).waiting.map { it.after })
  }

  @Test
  fun `a long account of a call is kept whole`() {
    val said = "They said that I have to send the form. ".repeat(60)
    assertEquals(said.trim(), Claim("a", "A").happened(Day.of(2026, 5, 1)!!, said).history.single().text)
  }

  @Test
  fun `the last day is never later than the one that Social Security goes by`() {
    for (daysInMail in 0..40) {
      val letter = today - daysInMail
      val theirs = minOf(letter + 5, today) + ClaimTemplate.SSA_APPEAL_DAYS
      assertTrue("$daysInMail days in the mail", ClaimTemplate.lastDay(letter, ClaimTemplate.SSA_APPEAL_DAYS) <= theirs)
    }
    assertEquals("2026-07-02", ClaimTemplate.lastDay(today, ClaimTemplate.SSA_APPEAL_DAYS).toString())
    val because = ClaimTemplate.because(60)
    for (words in listOf("normally", "60 days", "5 days", "date on the letter", "If your letter names a day, that one counts")) assertTrue(words, words in because)
  }

  @Test
  fun `each level of an appeal has its own sixty days`() {
    var claim = ClaimTemplate.Appeal.claim("Appeal", today)
    val levels = claim.steps.filter { it.after != null }
    assertEquals(listOf("Level 1", "Level 2", "Level 3", "Level 4"), levels.map { it.name.take(7) })
    assertTrue(levels.all { it.within == 60 })

    claim = claim.tick(claim.steps.single { it.key == "second" }, today + 100)

    assertEquals(listOf("Level 2"), claim.waiting.map { it.name.take(7) })
  }

  /** The app is no lawyer. A wrong day is worse than none. */
  @Test
  fun `only Social Security has a number of days, and every text about it sends the user to the letter`() {
    for (template in ClaimTemplate.entries) {
      val steps = template.claim("x", today).steps
      assertTrue(template.name, steps.all { it.day == null })
      if (template == ClaimTemplate.ShortTerm || template == ClaimTemplate.LongTerm) {
        assertTrue(steps.all { it.after == null })
        assertFalse("names a number of days", steps.any { Regex("\\d+ days").containsMatchIn(it.about.orEmpty()) })
        assertTrue("does not send to the letter", steps.any { "letter has to say" in it.about.orEmpty() })
      }
      for (step in steps.filter { it.after != null }) assertTrue(step.name, "The letter itself counts" in step.about.orEmpty())
      assertEquals("two steps with the same id", steps.size, steps.map { it.id }.toSet().size)
      assertTrue("a step counts from nothing", steps.all { step -> step.after == null || steps.any { it.key == step.after } })
      assertTrue("too long for a small screen", steps.all { it.name.length <= 44 && it.about.orEmpty().length <= 180 })
    }
  }

  @Test
  fun `a change works on the claim as it is saved, not on an old copy`() = runBlocking {
    val claim = ClaimTemplate.Empty.claim("x", today)
    Claims(application).save(claim)

    Claims(application).change(claim.id) { it.copy(number = "1") }
    Claims(application).change(claim.id) { it.with(Step("s", "Call them")) }

    assertEquals("1", claims().single().number)
    assertEquals(listOf("Call them"), claims().single().steps.map { it.name })
    Claims(application).delete(claim.id)
    assertEquals(emptyList<Claim>(), claims())
    assertTrue("a deleted claim came back", Claims(application).change(claim.id) { it.copy(number = "2") } && claims().isEmpty())
  }

  @Test
  fun `a damaged claim does not hide the others`() = runBlocking {
    Claims(application).save(ClaimTemplate.Empty.claim("one", today))
    val file = File(application.filesDir, "vault_files").listFiles()!!.single()
    Claims(application).save(ClaimTemplate.Empty.claim("two", today))
    file.writeBytes(byteArrayOf(1, 2, 3))

    assertEquals(listOf("two"), claims().map { it.name })
    assertEquals(1, Claims(application).damaged.first())
  }
}
