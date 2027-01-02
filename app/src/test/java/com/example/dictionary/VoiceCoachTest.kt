package com.example.dictionary

import android.Manifest
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.FakeGoogle
import com.example.FakeGoogle.Companion.answer
import com.example.PhoneKeyStore
import com.example.PhoneNetwork
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.SavedSwitch
import com.example.ime.OpenKeyboard
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.ime.OpenKeyboard.Companion.SENTENCES
import com.example.ime.Shift
import com.example.ime.Spot
import com.example.ime.Tool
import com.example.ime.put
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

/** The whole way: the user speaks, corrects what was heard wrong with the keys, and speaks again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class VoiceCoachTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val google = FakeGoogle()
  private val phone by lazy { OpenKeyboard(rule, google) }
  private val dictionary by lazy { LivingDictionary(phone.context) }

  @Before
  fun giveThePhoneEars() {
    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    val packages = shadowOf(phone.context.packageManager)
    packages.addServiceIfNotPresent(SERVICE)
    packages.addIntentFilterForService(SERVICE, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
    PhoneNetwork.connect()
  }

  // --- Learning by hand ---

  @Test
  fun `after two corrections the phone gets it right`() {
    phone.open(SENTENCES)

    say("call cal vara today.")
    assertEquals("Call cal vara today.", phone.text)
    correct("cal vara", "kalvara")
    say("cal vara owes me.")
    assertEquals("one correction is not enough", "Call kalvara today. Cal vara owes me.", phone.text)
    correct("Cal vara", "kalvara")
    pause()
    val entry = entries { it.singleOrNull()?.byHand == 2 }.single()
    assertEquals("cal vara" to "kalvara", entry.heard to entry.meant)
    say("I called cal vara twice")

    assertEquals("Call kalvara today. Kalvara owes me. I called kalvara twice", phone.text)
    assertTrue(entry.isAnywhere)
  }

  @Test
  fun `an everyday word is only replaced where it fits`() {
    repeat(2) {
      phone.open(PLAIN)
      say("the mascot is a spiral with a hat")
      correct("spiral", "squirrel")
      phone.close()
    }
    assertEquals("mascot hat", entries { it.singleOrNull()?.byHand == 2 }.single().context)

    phone.open(PLAIN)
    say("we need a spiral staircase")
    assertEquals("we need a spiral staircase", phone.text)
    say("and the mascots are a spiral and a duck")
    assertEquals("we need a spiral staircase and the mascots are a squirrel and a duck", phone.text)
  }

  @Test
  fun `the next lesson does not wait for the user to leave, a pause is enough`() {
    phone.open(PLAIN)
    say("call cal vara")
    correct("cal vara", "kalvara")

    pause()

    assertEquals(1, entries { it.isNotEmpty() }.single().byHand)
  }

  @Test
  fun `half a word that was learned in a pause is forgotten when the user goes on`() {
    phone.open(PLAIN)
    say("call cal vara")
    correct("cal vara", "kalvar")
    pause()
    assertEquals("kalvar", entries { it.isNotEmpty() }.single().meant)

    phone.tap("a")
    phone.close()

    assertEquals(listOf("kalvara"), entries { all -> all.any { it.meant == "kalvara" } }.map { it.meant })
  }

  @Test
  fun `a message that was sent still teaches`() {
    phone.open(PLAIN, options = EditorInfo.IME_ACTION_SEND)
    say("call cal vara")
    correct("cal vara", "kalvara")
    phone.tap("Send")

    phone.change("")

    assertEquals(listOf("kalvara"), entries { it.isNotEmpty() }.map { it.meant })
  }

  @Test
  fun `words that a key cut short can be corrected, too`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    tell { triggerOnPartialResults(words("call cal vara")) }
    phone.tap(".")
    assertEquals("call cal vara.", phone.text)

    correct("cal vara", "kalvara")
    phone.close()

    assertEquals(listOf("kalvara"), entries { it.isNotEmpty() }.map { it.meant })
  }

  // --- Undo ---

  @Test
  fun `undo brings back what was heard, and that counts against the entry`() {
    learn(Entry("cal vara", "Kalvara", isAnywhere = true, byHand = 2))
    phone.open(PLAIN)
    say("call cal vara")
    assertEquals("call Kalvara", phone.text)

    phone.tap("Undo")
    assertEquals("call cal vara", phone.text)
    phone.close()
    assertEquals(1, entries { it.single().undone == 1 }.single().undone)

    phone.open(PLAIN)
    say("call cal vara")
    assertEquals("call cal vara", phone.text)
    phone.tap("Undo")
    assertEquals("", phone.text)
  }

  @Test
  fun `a second undo takes the whole sentence, and that says nothing about the word`() {
    phone.settings.change { it.put(Tool.Redo, Spot.Strip) }
    learn(Entry("cal vara", "Kalvara", isAnywhere = true, byHand = 2))
    phone.open(PLAIN, "hello ")
    say("call cal vara")

    phone.tap("Undo", "Undo")
    assertEquals("hello ", phone.text)
    phone.tap("Redo", "Redo")
    assertEquals("hello call Kalvara", phone.text)
    phone.close()

    assertEquals(0, entries { it.single().used > 0 }.single().undone)
  }

  // --- FIX VOICE ---

  @Test
  fun `FIX VOICE teaches, and together with one correction by hand it is enough`() {
    runBlocking { BrainKey(phone.context, Brain.Gemini).save("AIzaNotARealKey") }
    google.respond = { 200 to answer("Please call Kalvara today.") }
    phone.open(PLAIN)
    say("please call cal vara today")
    phone.tap("AI CORE", "FIX VOICE")
    phone.waitFor("Please call Kalvara today.")
    phone.tap("REPLACE")
    assertEquals("Please call Kalvara today.", phone.text)
    assertEquals(listOf(1 to 0), entries { it.isNotEmpty() }.map { it.byAi to it.byHand })

    say("cal vara owes me")
    assertEquals("Please call Kalvara today. cal vara owes me", phone.text)
    correct("cal vara", "kalvara")
    pause()
    assertEquals(listOf(1 to 1), entries { it.single().byHand == 1 }.map { it.byAi to it.byHand })
    say("and cal vara pays")

    assertTrue(phone.text, phone.text.endsWith("and Kalvara pays"))
  }

  @Test
  fun `an answer that was put behind the text teaches just as well, and another task teaches nothing`() {
    runBlocking { BrainKey(phone.context, Brain.Gemini).save("AIzaNotARealKey") }
    google.respond = { 200 to answer("call Kalvara") }
    phone.open(PLAIN)
    say("call cal vara")
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("call Kalvara")
    phone.tap("REPLACE")
    phone.close()
    nothingIsLearned()

    phone.open(PLAIN)
    say("call cal vara")
    phone.tap("AI CORE", "FIX VOICE")
    phone.waitFor("call Kalvara")
    phone.tap("INSERT")
    assertEquals(listOf(1), entries { it.isNotEmpty() }.map { it.byAi })
  }

  // --- Noise ---

  @Test
  fun `the television is left out, and undo brings it back for good`() {
    phone.open(SENTENCES)
    say("dear Jim,")
    say("get on the ground!")
    assertEquals("Dear Jim,", phone.text)
    assertTrue(phone.keyboard.notice.orEmpty(), "get on the ground" in phone.keyboard.notice.orEmpty())

    phone.tap("UNDO")
    assertEquals("Dear Jim, get on the ground!", phone.text)
    phone.close()
    waitFor { book -> book.noise.none { it.line == "get on the ground" && it.isOn } }

    phone.open(PLAIN)
    say("get on the ground")
    assertEquals("get on the ground", phone.text)
  }

  @Test
  fun `a sentence with one more word in it is not noise, and the filter can be switched off`() {
    phone.open(PLAIN)
    say("he said get on the ground")
    assertEquals("he said get on the ground", phone.text)

    LivingDictionary.dropsNoise(phone.context).isOn = false
    phone.open(PLAIN)
    say("stop resisting")
    assertEquals("stop resisting", phone.text)
  }

  @Test
  fun `what was marked stays when only noise is heard`() {
    phone.open(PLAIN, "my precious text")
    phone.select(3, 11)
    say("stop resisting")
    assertEquals("my precious text", phone.text)
  }

  @Test
  fun `the same sentence thrown out three times becomes noise`() {
    repeat(3) { round ->
      phone.open(PLAIN)
      say("note number one")
      say("tonight at eleven after the game")
      phone.select("note number one".length, phone.text.length)
      phone.tap("Backspace")
      phone.close()
      waitFor { book -> if (round < 2) book.suspects.singleOrNull()?.times == round + 1 else book.noise.any { it.line == "tonight at eleven after the game" } }
    }

    phone.open(PLAIN)
    say("tonight at eleven after the game")
    assertEquals("", phone.text)
  }

  // --- Where nothing may be learned ---

  @Test
  fun `nothing is learned in private fields`() {
    phone.open(PLAIN, options = 0x1000000)
    say("call cal vara")
    correct("cal vara", "kalvara")
    phone.close()
    nothingIsLearned()
  }

  @Test
  fun `nothing is learned behind the incognito shield, not even what was said before it`() {
    phone.open(PLAIN)
    say("call cal vara")
    SavedSwitch.incognito(phone.context).isOn = true
    rule.waitUntil { phone.keyboard.isIncognito }
    correct("cal vara", "kalvara")
    phone.close()
    nothingIsLearned()
  }

  @Test
  fun `nothing is learned while the keyboard is hidden`() {
    phone.open(PLAIN)
    phone.hold("1")
    say("call cal vara")
    correct("cal vara", "kalvara")
    phone.close()
    nothingIsLearned()
  }

  @Test
  fun `nothing is learned on a locked phone`() {
    shadowOf(phone.context.getSystemService(KeyguardManager::class.java)).setIsDeviceLocked(true)
    phone.open(PLAIN)
    say("call cal vara")
    correct("cal vara", "kalvara")
    phone.close()
    nothingIsLearned()
  }

  @Test
  fun `the switches work`() {
    learn(Entry("sick", "Seek", isAnywhere = true, byHand = 2))
    LivingDictionary.learns(phone.context).isOn = false
    LivingDictionary.applies(phone.context).isOn = false
    phone.open(PLAIN)
    say("call cal vara with ninja sick")
    assertEquals("call cal vara with ninja sick", phone.text)
    correct("cal vara", "kalvara")
    phone.close()
    assertEquals(listOf("sick"), entries { true }.map { it.heard })

    LivingDictionary.applies(phone.context).isOn = true
    phone.open(PLAIN)
    say("with ninja sick")
    assertEquals("with ninja Seek", phone.text)
  }

  @Test
  fun `the detonator takes the lesson with it`() {
    phone.open(PLAIN)
    say("call cal vara")
    rule.runOnIdle { phone.keyboard.detonate() }
    phone.settle()
    phone.change("call kalvara")
    phone.close()
    nothingIsLearned()
  }

  @Test
  fun `the prompt of the AI panel gets the right words, and teaches nothing`() {
    learn(Entry("cal vara", "Kalvara", isAnywhere = true, byHand = 2))
    phone.open(PLAIN, "my letter")
    phone.tap("AI CORE")
    say("write to cal vara")

    rule.onNodeWithTag("ai_prompt").assertTextContains("Write to Kalvara")
    assertEquals("my letter", phone.text)
  }

  @Test
  fun `an app that talks nonsense about its cursor stops nobody from speaking`() {
    phone.open(PLAIN)
    phone.keyboard.cursorMoved(500, 500)
    rule.runOnIdle { phone.keyboard.typist!!.hear("x") }
    say("call cal vara")
    phone.close()
    assertTrue(phone.text, "cal vara" in phone.text)
  }

  @Test
  fun `a broken key store stops nobody from speaking`() {
    keyStore.loseKeys()
    phone.open(PLAIN)
    say("call cal vara")
    keyStore.failOnce()
    correct("cal vara", "kalvara")
    phone.close()
    assertEquals("call kalvara", phone.text)
  }

  // --- How it is done ---

  /** Somebody taps the microphone, says one sentence and is done. */
  private fun say(words: String) {
    phone.tap("Voice typing")
    tell { triggerOnPartialResults(words(words.substringBeforeLast(' '))) }
    tell { triggerOnResults(words(words)) }
    phone.tap("DONE")
    tell { triggerOnError(SpeechRecognizer.ERROR_NO_MATCH) }
  }

  /** Marks the wrong words and types the right ones. */
  private fun correct(wrong: String, right: String) {
    val at = phone.text.indexOf(wrong)
    assertTrue("$wrong is not in ${phone.text}", at >= 0)
    phone.select(at, at + wrong.length)
    for (letter in right) phone.tap(if (phone.keyboard.shift == Shift.Off) "$letter" else letter.uppercase())
    phone.select(phone.text.length, phone.text.length)
  }

  /** Longer than anybody thinks about the next letter. */
  private fun pause() = rule.mainClock.advanceTimeBy(8_000)

  private fun tell(news: ShadowSpeechRecognizer.() -> Unit) {
    rule.runOnIdle { shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).news() }
    phone.settle()
  }

  private fun words(words: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words)) }

  private fun learn(entry: Entry) {
    runBlocking { dictionary.merge(listOf(Book(listOf(entry.copy(changed = 1))))) }
  }

  private fun waitFor(isDone: (Book) -> Boolean): Book {
    lateinit var book: Book
    phone.waitUntil { runBlocking { dictionary.load() }.also { book = it }.let(isDone) }
    rule.waitForIdle()
    return book
  }

  private fun entries(isDone: (List<Entry>) -> Boolean) = waitFor { isDone(it.entries) }.entries

  /** Gives it some time, because learning happens in the background. */
  private fun nothingIsLearned() {
    repeat(10) {
      Thread.sleep(20)
      rule.mainClock.advanceTimeBy(1_000)
      rule.waitForIdle()
    }
    val book = runBlocking { dictionary.load() }
    assertEquals(emptyList<Entry>(), book.entries)
    assertEquals(emptyList<Suspect>(), book.suspects)
  }

  private companion object {
    val SERVICE = ComponentName("com.example.speech", "com.example.speech.Listener")
  }
}
