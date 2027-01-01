package com.example.ime

import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.PhoneKeyStore
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.ime.OpenKeyboard.Companion.SENTENCES
import kotlinx.coroutines.MainScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class SuggestionsTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val composeTestRule = createComposeRule()

  private val phone by lazy { OpenKeyboard(composeTestRule) }

  @After fun forgetTypos() = PhoneSpellChecker.reset()

  // --- Suggestions ---

  @Test
  fun `a typo brings suggestions, and a tap puts one in its place`() {
    PhoneSpellChecker.typos["helo"] = listOf("hello", "help", "hero")
    phone.open(PLAIN)

    write("say helo")
    pause()
    phone.find("help").assertExists()
    phone.tap("hello")

    assertEquals("say hello ", phone.text)
    phone.find("hello").assertDoesNotExist()
  }

  @Test
  fun `suggestions wait until the letters stop coming or the word is finished`() {
    PhoneSpellChecker.typos["hel"] = listOf("held")
    PhoneSpellChecker.typos["helo"] = listOf("hello")
    phone.open(PLAIN)

    write("hel")
    phone.find("held").assertDoesNotExist()
    pause()
    phone.find("held").assertExists()

    write("o")
    phone.find("held").assertDoesNotExist()
    write(" ")
    phone.find("hello").assertExists()
    phone.tap("hello")

    assertEquals("hello ", phone.text)
  }

  @Test
  fun `the tools stay while a word is right, and come back with one tap`() {
    PhoneSpellChecker.typos["helo"] = listOf("hello")
    phone.open(PLAIN)

    write("hello")
    pause()
    phone.find("Clipboard").assertExists()

    write(" helo")
    pause()
    phone.find("Clipboard").assertDoesNotExist()
    phone.tap("Tools")
    phone.find("Clipboard").assertExists()
    phone.find("hello").assertDoesNotExist()
  }

  @Test
  fun `suggestions keep the capitals of the typed word`() {
    PhoneSpellChecker.typos["Helo"] = listOf("hello")
    PhoneSpellChecker.typos["HELO"] = listOf("hello")
    phone.open(SENTENCES)

    write("Helo ")
    phone.tap("Hello")
    assertEquals("Hello ", phone.text)

    phone.tap("Shift", "Shift")
    write("HELO ")
    phone.tap("HELLO")
    assertEquals("Hello HELLO ", phone.text)
  }

  @Test
  fun `passwords, private tabs and a hidden keyboard tell the spell checker nothing`() {
    phone.open(PASSWORD)
    write("helo ")
    phone.open(PLAIN, options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    write("helo ")
    phone.open(PLAIN)
    phone.hold("1")
    write("helo ")
    phone.hold("2")
    phone.settings.change { it.copy(suggestions = false) }
    write("helo ")

    assertEquals(emptyList<String>(), PhoneSpellChecker.asked)
  }

  @Test
  fun `the spell checker is left alone as soon as the keyboard closes`() {
    phone.open(PLAIN)
    write("hi")
    assertEquals(1, PhoneSpellChecker.open)

    composeTestRule.runOnIdle { phone.keyboard.close() }

    assertEquals(0, PhoneSpellChecker.open)
  }

  @Test
  fun `a phone without a spell checker types all the same`() {
    PhoneSpellChecker.isSwitchedOn = false
    phone.settings.change { it.copy(autoCorrect = true) }
    phone.open(PLAIN)

    write("helo ")
    pause()

    assertEquals("helo ", phone.text)
    phone.find("Clipboard").assertExists()
  }

  // --- Auto-correct ---

  @Test
  fun `auto-correct fixes a word when the spell checker is sure about it`() {
    PhoneSpellChecker.sureTypos["teh"] = "the"
    PhoneSpellChecker.typos["helo"] = listOf("hello", "help")
    phone.settings.change { it.copy(autoCorrect = true) }
    phone.open(PLAIN)

    write("teh helo i ")

    assertEquals("the helo I ", phone.text)
  }

  @Test
  fun `auto-correct is off until the user switches it on`() {
    PhoneSpellChecker.sureTypos["teh"] = "the"
    phone.open(PLAIN)

    write("teh i ")

    assertEquals("teh i ", phone.text)
  }

  @Test
  fun `a correction that was taken back is never made again, in no app`() {
    PhoneSpellChecker.sureTypos["doysh"] = "dish"
    phone.settings.change { it.copy(autoCorrect = true) }
    phone.open(PLAIN)

    write("doysh ")
    assertEquals("dish ", phone.text)
    phone.tap("Backspace")
    assertEquals("doysh ", phone.text)
    pause()
    phone.find("dish").assertDoesNotExist()

    phone.open(PLAIN, app = "com.example.notes")
    write("doysh ")
    assertEquals("doysh ", phone.text)

    val afterRestart = Speller(phone.context, MainScope())
    phone.waitUntil { afterRestart.isKept("doysh") }
  }

  private fun write(words: String) = phone.tap(*words.map { if (it == ' ') "Space" else it.toString() }.toTypedArray())

  /** Nothing is typed for a moment. */
  private fun pause() {
    composeTestRule.mainClock.advanceTimeBy(1_000)
    composeTestRule.waitForIdle()
  }
}
