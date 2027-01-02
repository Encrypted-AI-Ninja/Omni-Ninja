package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.BrainReply.Answer
import com.example.data.BrainReply.Problem
import com.example.data.Brains
import com.example.data.Pathways
import com.example.data.Question
import com.example.data.SavedSlotFour
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import com.example.data.SlotFourBrain
import com.example.data.Soul
import com.example.data.Team
import com.example.data.Turn
import com.example.data.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
class BrainsTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val gemini = FakeBrain("Gemini")
  private val claude = FakeBrain("Claude")
  private val openAi = FakeBrain("Vector")
  private val home = FakeChatServer(chatAnswer("Slot 4 reply"))
  private val brains = Brains(application, gemini, claude, openAi, SlotFourBrain(application, home.chat))
  private val pathways = Pathways(application)
  private val soul = Soul(application)

  // --- Who answers ---

  @Test
  fun `in the tag-team Gemini does the quick work and Claude the deep work`() {
    saveKeys(Brain.Gemini, Brain.Claude)

    assertEquals(Team.TagTeam, pathways.team)
    assertEquals(Answer("Gemini reply"), ask(Work.Cleanup))
    assertEquals(Answer("Gemini reply"), ask(Work.Writing))
    assertEquals(Answer("Claude reply"), ask(Work.Deep))
  }

  /** A Claude key costs money. Without one, everything stays on Gemini's free plan. */
  @Test
  fun `whoever has the only key does all the work of the tag-team`() {
    saveKeys(Brain.Gemini)
    for (work in Work.entries) assertEquals(work.name, Brain.Gemini, pick(work))

    runBlocking { BrainKey(application, Brain.Gemini).remove() }
    saveKeys(Brain.Claude)
    for (work in Work.entries) assertEquals(work.name, Brain.Claude, pick(work))

    runBlocking { BrainKey(application, Brain.Claude).remove() }
    for (work in Work.entries) assertEquals(work.name, Brain.Gemini, pick(work))
  }

  /** Somebody who picks one brain does not want their words at the other one, not even for want of a key. */
  @Test
  fun `a brain that plays alone gets everything, with or without a key`() {
    for (round in 1..2) {
      for (team in Team.entries - Team.TagTeam) {
        pathways.team = team
        for (work in Work.entries) assertEquals("$team, $work", team.only, pick(work))
        assertEquals(listOf(team.only), runBlocking { brains.choices() })
      }
      saveKeys(Brain.Gemini, Brain.Claude, Brain.OpenAi)
    }
  }

  @Test
  fun `a second opinion comes from the other brain, if it may play`() {
    saveKeys(Brain.Gemini)
    assertNull(secondOpinionOn(Brain.Gemini))

    saveKeys(Brain.Claude)
    assertEquals(Brain.Claude, secondOpinionOn(Brain.Gemini))
    assertEquals(Brain.Gemini, secondOpinionOn(Brain.Claude))

    pathways.team = Team.GeminiOnly
    assertNull(secondOpinionOn(Brain.Gemini))
  }

  @Test
  fun `all four play in the tag-team, and each can check the others`() {
    saveKeys(Brain.OpenAi)
    for (work in Work.entries) assertEquals(work.name, Brain.OpenAi, pick(work))
    saveKeys(Brain.Gemini, Brain.Claude)
    assertNull(runBlocking { SavedSlotFour(application).save("https://lumo-api.proton.me/v1/", "lumo-lite", "a-token") })

    assertEquals(Brain.entries, runBlocking { brains.choices() })
    assertEquals(Brain.Gemini, pick(Work.Cleanup))
    assertEquals(Brain.Claude, pick(Work.Deep))
    val opinions = mutableListOf(Brain.Gemini)
    while (true) opinions += runBlocking { brains.nextChecker(opinions) } ?: break
    assertEquals(listOf(Brain.Gemini, Brain.Claude, Brain.OpenAi, Brain.Custom), opinions)
    assertEquals(Answer("Slot 4 reply"), runBlocking { brains.ask(Work.Deep, Question("Hello?", "Be kind."), Brain.Custom) })
  }

  /** What the phone does by itself needs no switch for the cloud. */
  @Test
  fun `the phone's own AI in slot 4 answers in offline mode too`() {
    SavedSwitch.offlineMode(application).isOn = true
    SavedSwitch.privacy(application).isOn = true
    runBlocking { SavedSlotFour(application).savePhone() }
    brains.askPhone = { Answer("heard: ${it.text}") }

    assertEquals(Answer("heard: My SSN is 123-45-6789."), runBlocking { brains.ask(Work.Deep, Question("My SSN is 123-45-6789.", "Be kind."), Brain.Custom) })
    assertEquals(0, home.requests.size)
  }

  /** A question costs money with one brain and not with the other. Only the user may decide to ask again. */
  @Test
  fun `a brain that fails is not replaced in secret`() {
    saveKeys(Brain.Gemini, Brain.Claude)
    gemini.respond = { Problem("Gemini is overloaded right now.") }

    assertEquals(Problem("Gemini is overloaded right now."), ask(Work.Cleanup))

    assertEquals(0, claude.asked.size)
  }

  @Test
  fun `only work on a text in the keyboard is quick`() {
    ask(Work.Cleanup)
    ask(Work.Writing)
    ask(Work.Deep)
    ask(Work.SecondOpinion)

    assertEquals(listOf(true, true, false, false), gemini.asked.map { it.isQuick })
  }

  @Test
  fun `the team is remembered`() {
    pathways.team = Team.ClaudeOnly

    assertEquals(Team.ClaudeOnly, Pathways(application).team)
  }

  // --- When nothing may go out ---

  @Test
  fun `with the cloud switched off nothing is sent, not even a key to check`() {
    pathways.cloud.isOn = false

    for (reply in listOf(ask(Work.Deep), check(Brain.Gemini), check(Brain.Claude))) {
      assertTrue("$reply", reply is Problem && "cloud" in reply.message && "nothing was sent" in reply.message)
    }
    assertEquals(0, gemini.asked.size + gemini.checks + claude.checks)
  }

  @Test
  fun `offline mode stops both brains`() {
    SavedSwitch.offlineMode(application).isOn = true

    for (team in Team.entries) {
      pathways.team = team
      val reply = ask(Work.Deep)
      assertTrue("$reply", reply is Problem && "Offline mode is on" in reply.message && "nothing was sent" in reply.message)
    }
    assertEquals(0, gemini.asked.size + claude.asked.size)
  }

  @Test
  fun `a switch that flips while a brain is thinking stops it, and the reply does not claim that nothing was sent`() {
    for (close in listOf({ pathways.cloud.isOn = false }, { SavedSwitch.offlineMode(application).isOn = true })) {
      pathways.cloud.isOn = true
      gemini.asked.clear()
      var isStopped = false
      gemini.respond = { try { awaitCancellation() } finally { isStopped = true } }

      val reply = runBlocking {
        val answer = async(Dispatchers.Default) { brains.ask(Work.Deep, Question("Hello?", "Be kind.")) }
        withTimeout(5_000) { while (gemini.asked.isEmpty()) delay(5) }
        close()
        withTimeout(5_000) { answer.await() }
      }

      assertTrue(isStopped)
      assertTrue("$reply", reply is Problem && "may already have reached" in reply.message)
    }
  }

  // --- Private details ---

  @Test
  fun `the privacy switch hides details on the way out and brings them back in the answer`() {
    SavedSwitch.privacy(application).isOn = true
    saveSoul("My claim number is WA-2024-00981.")
    gemini.respond = { Answer("Claim [CLAIM-1] belongs to [SSN-1].") }

    val reply =
      runBlocking {
        val question = Question("My SSN is 123-45-6789.", "Be kind.", "Lives at 12 Elm St.", listOf(Turn(true, "I am 123-45-6789")))
        brains.ask(Work.Deep, question)
      }

    assertEquals(Answer("Claim WA-2024-00981 belongs to 123-45-6789."), reply)
    val sent = gemini.asked.single()
    for (secret in listOf("WA-2024", "123-45", "Elm")) assertFalse("$secret went out in $sent", secret in sent.toString())
    assertEquals("My SSN is [SSN-1].", sent.text)
    assertEquals("I am [SSN-1]", sent.history.single().text)
    assertTrue(Scrubber.RULE in sent.context)
  }

  @Test
  fun `without the privacy switch the question goes out as it is`() {
    ask(Work.Deep, "My SSN is 123-45-6789.")

    val sent = gemini.asked.single()
    assertEquals("My SSN is 123-45-6789.", sent.text)
    assertFalse(Scrubber.RULE in sent.context)
  }

  // --- The imported memory ---

  @Test
  fun `the memory goes along with everything but the small repairs and their check`() {
    saveSoul("Call me Doysh. I have two girls.")

    for (work in Work.entries) {
      ask(work)
      assertEquals(work.name, work != Work.Cleanup && work != Work.CleanupCheck, "two girls" in gemini.asked.last().instruction)
    }
    assertTrue(gemini.asked.last().instruction.startsWith("Be kind."))
  }

  @Test
  fun `a memory is encrypted, comes back after a restart and can be removed`() {
    saveSoul("  Call me Doysh. I have two girls.\n")

    assertEquals("Call me Doysh. I have two girls.", runBlocking { Soul(application).get() })
    val files = application.dataDir.walk().filter { it.isFile }
    assertFalse(files.any { "two girls" in it.readText() })

    runBlocking { soul.remove() }
    assertNull(runBlocking { soul.get() })
  }

  @Test
  fun `a memory that is empty, far too long or no text is refused, and the old one stays`() {
    saveSoul("The old one.")

    val troubles =
      mapOf(
        "  \n" to "empty",
        "a".repeat(Soul.LONGEST + 1) to "too long",
        "PNG\u0000\u0001\u0002" to "not a text",
        "My key is sk-ant-api03-AbC_123-xYz." to "key",
      )
    for ((text, words) in troubles) {
      val problem = runBlocking { soul.save(text) }
      assertTrue("$problem", problem != null && words in problem)
    }

    assertEquals("The old one.", runBlocking { soul.get() })
  }

  private fun saveKeys(vararg owners: Brain) = runBlocking {
    for (brain in owners) assertNull(BrainKey(application, brain).save(TEST_KEYS.getValue(brain)))
  }

  private fun saveSoul(text: String) = assertNull(runBlocking { soul.save(text) })

  private fun ask(work: Work, text: String = "Hello?"): BrainReply = runBlocking { brains.ask(work, Question(text, "Be kind.")) }

  private fun check(brain: Brain): BrainReply = runBlocking { brains.checkKey(brain) }

  private fun pick(work: Work): Brain = runBlocking { brains.pick(work) }

  private fun secondOpinionOn(brain: Brain): Brain? = runBlocking { brains.nextChecker(listOf(brain)) }

  private companion object {
    val TEST_KEYS = mapOf(Brain.Gemini to "AIza-test-key", Brain.Claude to "sk-ant-test-key", Brain.OpenAi to "sk-proj-test-key")
  }
}
