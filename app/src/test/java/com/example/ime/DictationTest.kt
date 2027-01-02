package com.example.ime

import android.Manifest
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.PhoneKeyStore
import com.example.PhoneNetwork
import com.example.data.SavedSwitch
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.ime.OpenKeyboard.Companion.SENTENCES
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
import org.robolectric.util.ReflectionHelpers.getField

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class DictationTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val composeTestRule = createComposeRule()

  private val phone by lazy { OpenKeyboard(composeTestRule) }

  /** The phone's speech service, as far as the keyboard sees it. */
  private val service: ShadowSpeechRecognizer
    get() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

  @Before
  fun giveThePhoneEars() {
    shadowOf(phone.context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    addSpeechService()
    ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
    PhoneNetwork.connect()
  }

  @Test
  fun `words show up while they are spoken`() {
    phone.open(SENTENCES)

    phone.tap("Voice typing")
    hear("hello")
    assertEquals("Hello", phone.text)
    hear("hello nin jack")
    assertEquals("Hello nin jack", phone.text)
    finishSentence("hello ninja")

    assertEquals("Hello ninja", phone.text)
  }

  @Test
  fun `it listens sentence after sentence until DONE`() {
    phone.open(SENTENCES)
    phone.tap("Voice typing")

    finishSentence("first one.")
    finishSentence("second one")
    hear("third")
    phone.tap("DONE")
    finishSentence("third one")

    assertEquals("First one. Second one third one", phone.text)
    phone.find("DONE").assertDoesNotExist()
    phone.find("Voice typing").assertExists()
    assertTrue(service.isDestroyed)
  }

  @Test
  fun `the strip says when the phone really listens`() {
    phone.open(PLAIN)

    phone.tap("Voice typing")
    phone.find(Dictation.ONE_MOMENT).assertExists()
    tell { triggerOnReadyForSpeech(Bundle()) }
    phone.find(Dictation.LISTENING).assertExists()
    tell { triggerOnEndOfSpeech() }
    phone.find(Dictation.ONE_MOMENT).assertExists()
  }

  @Test
  fun `the sound wave knows how loud it was lately`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    assertEquals(emptyList<Float>(), phone.keyboard.dictation.sound)

    for (volume in listOf(-2f, 5f, 20f)) tell { triggerOnRmsChanged(volume) }
    assertEquals(listOf(0f, 0.5f, 1f), phone.keyboard.dictation.sound)

    repeat(200) { tell { triggerOnRmsChanged(1f) } }
    assertEquals(List(Dictation.MOMENTS) { 0.1f }, phone.keyboard.dictation.sound)

    phone.tap(".")
    assertEquals(emptyList<Float>(), phone.keyboard.dictation.sound)
  }

  @Test
  fun `a tap on the mic by somebody who says nothing gets an answer`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")

    fail(SpeechRecognizer.ERROR_NO_MATCH)

    phone.find(Dictation.NOTHING_HEARD).assertExists()
  }

  @Test
  fun `silence ends it without a word`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    finishSentence("hello")

    fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)

    assertEquals("hello", phone.text)
    phone.find("Voice typing").assertExists()
    assertTrue(service.isDestroyed)
  }

  @Test
  fun `a key keeps the words heard so far and stops listening`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    hear("hello")
    val listener = service

    phone.tap(".")
    listener.triggerOnPartialResults(words("hello ninja"))
    phone.settle()

    assertEquals("hello.", phone.text)
    assertTrue(listener.isDestroyed)
  }

  @Test
  fun `a tap on another place in the text stops listening`() {
    phone.open(PLAIN, "typed")
    phone.tap("Voice typing")
    hear("and spoken")

    phone.select(0, 0)

    assertEquals("typed and spoken", phone.text)
    assertTrue(service.isDestroyed)
  }

  @Test
  fun `the mic brings the keys back when a panel hides them`() {
    phone.open(PLAIN)
    phone.tap("Clipboard", "Voice typing")

    finishSentence("hello")

    phone.find("q").assertExists()
    assertEquals("hello", phone.text)
  }

  @Test
  fun `undo takes back what was spoken`() {
    phone.open(PLAIN, "typed")
    phone.tap("Voice typing")
    hear("and spo")
    finishSentence("and spoken")
    phone.tap("DONE")
    fail(SpeechRecognizer.ERROR_NO_MATCH)
    assertEquals("typed and spoken", phone.text)

    phone.tap("Undo")

    assertEquals("typed", phone.text)
  }

  @Test
  fun `speech goes into the prompt while the AI panel is open`() {
    phone.open(PLAIN, "my letter")
    phone.tap("AI CORE", "Voice typing")

    finishSentence("make it rhyme")

    composeTestRule.onNodeWithTag("ai_prompt").assertTextContains("Make it rhyme")
    assertEquals("my letter", phone.text)
  }

  @Test
  fun `leaving the field stops it, and what was heard stays where it was`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    hear("hello")
    val listener = service

    phone.open(PLAIN, "next field")
    listener.triggerOnResults(words("hello ninja"))
    phone.settle()

    assertEquals("next field", phone.text)
    assertTrue(listener.isDestroyed)
  }

  @Test
  fun `the first tap asks for the microphone`() {
    shadowOf(phone.context).denyPermissions(Manifest.permission.RECORD_AUDIO)
    phone.open(PLAIN)

    phone.tap("Voice typing")

    assertEquals(listOf("microphone"), phone.phone.opened)
    assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
  }

  @Test
  fun `passwords are never spoken`() {
    phone.open(PASSWORD)

    phone.tap("Voice typing")

    phone.find(Dictation.NO_PASSWORDS).assertExists()
    assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    phone.tap("x")
    phone.find(Dictation.NO_PASSWORDS).assertDoesNotExist()
  }

  @Test
  fun `offline mode only lets the phone itself listen`() {
    SavedSwitch.offlineMode(phone.context).isOn = true
    phone.open(PLAIN)

    phone.tap("Voice typing")
    phone.find(Dictation.NEEDS_INTERNET).assertExists()
    assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
    phone.tap("Close the message", "Voice typing")
    hear("hello")
    assertEquals("hello", phone.text)
  }

  @Test
  fun `in a blackout the phone listens by itself`() {
    ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
    phone.open(PLAIN)
    phone.tap("Voice typing")
    assertFalse("used without need", isOnDevice())
    assertFalse(service.lastRecognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))

    PhoneNetwork.cut()
    phone.tap("DONE", "Voice typing")
    assertTrue(isOnDevice())
    hear("hello")

    assertEquals("hello", phone.text)
  }

  /** Older phones can't tell whether they understand speech without a network. So they get a try. */
  @Test
  fun `in a blackout the speech service is asked to work without a network`() {
    PhoneNetwork.cut()
    phone.open(PLAIN)
    phone.tap("Voice typing")
    assertTrue(service.lastRecognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))

    fail(SpeechRecognizer.ERROR_NETWORK)

    phone.find(Dictation.BLACKOUT).assertExists()
  }

  @Test
  fun `a phone without a speech service says so`() {
    shadowOf(phone.context.packageManager).removeService(SERVICE)
    phone.open(PLAIN)

    phone.tap("Voice typing")

    phone.find(Dictation.NO_SERVICE).assertExists()
  }

  @Test
  fun `a problem is explained in plain words`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")
    hear("hello")

    fail(SpeechRecognizer.ERROR_NETWORK)

    phone.find(Dictation.NO_INTERNET).assertExists()
    assertEquals("hello", phone.text)
    phone.tap("Close the message")
    phone.find("Voice typing").assertExists()
  }

  @Test
  fun `it asks for words while they are spoken, and for commas and full stops`() {
    phone.open(PLAIN)
    phone.tap("Voice typing")

    val order = service.lastRecognizerIntent

    assertTrue(order.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
    assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM, order.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
    assertEquals(
      RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY,
      order.getStringExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING),
    )
    assertFalse(service.isDestroyed)
  }

  /** Android keeps to itself which kind of speech service this is. */
  private fun isOnDevice(): Boolean =
    getField(getField(ShadowSpeechRecognizer.getLatestSpeechRecognizer(), "mDelegate"), "mOnDevice")

  private fun hear(words: String) = tell { triggerOnPartialResults(words(words)) }

  private fun finishSentence(words: String) = tell { triggerOnResults(words(words)) }

  private fun fail(error: Int) = tell { triggerOnError(error) }

  private fun tell(news: ShadowSpeechRecognizer.() -> Unit) {
    composeTestRule.runOnIdle { service.news() }
    phone.settle()
  }

  private fun words(words: String) =
    Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words)) }

  private fun addSpeechService() {
    val packages = shadowOf(phone.context.packageManager)
    packages.addServiceIfNotPresent(SERVICE)
    packages.addIntentFilterForService(SERVICE, IntentFilter(RecognitionService.SERVICE_INTERFACE))
  }

  private companion object {
    val SERVICE = ComponentName("com.example.speech", "com.example.speech.Listener")
  }
}
