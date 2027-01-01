package com.example.ime

import android.app.KeyguardManager
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.FakeAnthropic
import com.example.FakeGoogle
import com.example.FakeGoogle.Companion.answer
import com.example.PhoneKeyStore
import com.example.claudeAnswer
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.LocalModel
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class AiCoreTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val composeTestRule = createComposeRule()

  private val google = FakeGoogle()
  private val anthropic = FakeAnthropic()
  private val phone by lazy {
    OpenKeyboard(composeTestRule, google, anthropic).also { runBlocking { BrainKey(it.context, Brain.Gemini).save("AIzaNotARealKey") } }
  }

  /** The line for the user's own words. */
  private val prompt
    get() = composeTestRule.onNodeWithTag("ai_prompt")

  // --- With a text ---

  @Test
  fun `one tap fixes the typos, and REPLACE puts the answer in the place of the text`() {
    google.respond = { 200 to answer("I have a cheeseburger.") }
    phone.open(PLAIN, "i has cheezburger")

    phone.tap("AI CORE")
    composeTestRule.onNodeWithTag("ai_source").assertTextContains("i has cheezburger", substring = true)
    phone.tap("FIX TYPOS")
    phone.waitFor("I have a cheeseburger.")
    phone.tap("REPLACE")

    assertEquals("I have a cheeseburger.", phone.text)
    assertTrue(google.sent(), "i has cheezburger" in google.sent())
    assertEquals(1, google.requests.size)
    phone.find("q").assertExists()
    phone.find("FIX TYPOS").assertDoesNotExist()

    phone.tap("Undo")
    assertEquals("i has cheezburger", phone.text)
  }

  @Test
  fun `the user's own words tell Gemini what to do, and enter sends them`() {
    google.respond = { 200 to answer("Yarr, hello.") }
    phone.open(PLAIN, "hello")
    phone.tap("AI CORE")

    phone.tap("L", "i", "k", "e", "Space", "a", "Space", "p", "i", "r", "a", "t", "e")
    assertEquals("the field of the app", "hello", phone.text)
    prompt.assertTextContains("Like a pirate")
    phone.tap("Go")
    phone.waitFor("Yarr, hello.")

    assertTrue(google.sent(), "Like a pirate" in google.sent())
    assertTrue(google.sent(), "hello" in google.sent())
    assertEquals(emptyList<Int>(), phone.actions)
  }

  @Test
  fun `INSERT keeps the text and adds the answer on a line of its own`() {
    google.respond = { 200 to answer("Short version.") }
    phone.open(PLAIN or InputType.TYPE_TEXT_FLAG_MULTI_LINE, "A long story.")

    phone.tap("AI CORE", "SHORTER")
    phone.waitFor("Short version.")
    phone.tap("INSERT")

    assertEquals("A long story.\nShort version.", phone.text)
  }

  @Test
  fun `a selection is what Gemini works on`() {
    google.respond = { 200 to answer("splendid") }
    phone.open(PLAIN, "this is good stuff")
    phone.select(8, 12)

    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("splendid")
    assertFalse(google.sent(), "stuff" in google.sent())
    phone.tap("INSERT")
    assertEquals("this is good splendid stuff", phone.text)

    phone.tap("Undo")
    phone.select(8, 12)
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("splendid")
    phone.tap("REPLACE")
    assertEquals("this is splendid stuff", phone.text)
  }

  @Test
  fun `REPLACE leaves a text alone that has changed in the meantime`() {
    phone.open(PLAIN, "old text")
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("Gemini reply")

    phone.change("a new text from the app")
    phone.tap("REPLACE")

    assertEquals("a new text from the app", phone.text)
    phone.find(AiCore.HAS_CHANGED).assertExists()
    phone.tap("INSERT")
    assertEquals("a new text from the app Gemini reply", phone.text)
  }

  @Test
  fun `AGAIN asks for another answer to the same question`() {
    phone.open(PLAIN, "hello")
    phone.tap("AI CORE", "FORMAL")
    phone.waitFor("Gemini reply")

    google.respond = { 200 to answer("Another reply") }
    phone.tap("AGAIN")
    phone.waitFor("Another reply")

    assertEquals(google.sent(0), google.sent(1))
  }

  // --- Without a text ---

  @Test
  fun `in an empty field Gemini writes something new`() {
    google.respond = { 200 to answer("Happy birthday!") }
    phone.open(PLAIN)

    phone.tap("AI CORE")
    phone.find("FIX TYPOS").assertDoesNotExist()
    phone.find("GO").assertIsNotEnabled()
    phone.tap("W", "i", "s", "h", "GO")
    phone.waitFor("Happy birthday!")
    phone.find("REPLACE").assertDoesNotExist()
    phone.tap("INSERT")

    assertEquals("Happy birthday!", phone.text)
  }

  // --- The line for the user's own words ---

  @Test
  fun `backspace, undo and the swipe work on the prompt and never touch the text behind it`() {
    phone.open(PLAIN, "my letter")
    phone.tap("AI CORE")

    phone.tap("Backspace")
    phone.tap("H", "i", "Backspace")
    prompt.assertTextContains("H")
    phone.tap("Undo")
    prompt.assertTextContains("Hi")
    composeTestRule.runOnIdle { phone.keyboard.swipeLeft() }
    phone.settle()
    prompt.assertTextContains(AiCore.ASK_WITH_TEXT)

    assertEquals("my letter", phone.text)
  }

  @Test
  fun `the prompt is still there after a look at the clipboard, but not in the next field`() {
    phone.open(PLAIN, "hello")
    phone.tap("AI CORE", "H", "i")

    phone.tap("Clipboard", "AI CORE")
    prompt.assertTextContains("Hi")

    phone.open(PLAIN, "hello")
    phone.find("FIX TYPOS").assertDoesNotExist()
    phone.tap("AI CORE")
    prompt.assertTextContains(AiCore.ASK_WITH_TEXT)
  }

  @Test
  fun `a number field gets letters for the prompt, and its number pad back`() {
    phone.open(InputType.TYPE_CLASS_NUMBER)
    phone.find("q").assertDoesNotExist()

    phone.tap("AI CORE")
    phone.find("Q").assertExists()
    phone.tap("AI CORE")

    phone.find("Q").assertDoesNotExist()
    phone.find("q").assertDoesNotExist()
  }

  // --- When nothing may be sent ---

  @Test
  fun `passwords, private tabs, a locked phone and offline mode send nothing`() {
    phone.open(PASSWORD, "hunter2")
    phone.tap("AI CORE")
    phone.find(AiCore.PRIVATE).assertExists()

    phone.open(PLAIN, "secret", options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    phone.tap("AI CORE")
    phone.find(AiCore.PRIVATE).assertExists()

    val lock = shadowOf(phone.context.getSystemService(KeyguardManager::class.java))
    lock.setIsDeviceLocked(true)
    phone.open(PLAIN, "secret")
    phone.tap("AI CORE")
    phone.find(AiCore.LOCKED).assertExists()
    lock.setIsDeviceLocked(false)

    SavedSwitch.offlineMode(phone.context).isOn = true
    phone.open(PLAIN, "secret")
    phone.tap("AI CORE", "REWRITE")
    phone.waitForPart("Offline mode is on, so nothing was sent")

    assertEquals(0, google.requests.size)
  }

  @Test
  fun `a hidden keyboard shows no panel`() {
    phone.open(PLAIN, "secret")
    phone.tap("AI CORE")

    phone.hold("1")
    phone.find("FIX TYPOS").assertDoesNotExist()
    phone.tap("AI CORE")

    phone.find("FIX TYPOS").assertDoesNotExist()
    phone.find(AiCore.HIDDEN).assertExists()
  }

  @Test
  fun `a problem is explained, and can't be put into the text`() {
    google.respond = { 503 to "" }
    phone.open(PLAIN, "hello")

    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("Gemini is overloaded right now. Try again in a minute.")
    phone.find("INSERT").assertDoesNotExist()
    phone.find("REPLACE").assertDoesNotExist()

    google.respond = { 200 to answer("It works again") }
    phone.tap("AGAIN")
    phone.waitFor("It works again")
  }

  @Test
  fun `without a key the panel leads to the app`() {
    runBlocking { BrainKey(phone.context, Brain.Gemini).remove() }
    phone.open(PLAIN, "hello")

    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("OPEN THE APP")
    phone.tap("OPEN THE APP")

    assertEquals(listOf("AI settings"), phone.phone.opened)
    assertEquals(0, google.requests.size)
  }

  // --- Two brains ---

  @Test
  fun `dictated text gets its own repair`() {
    google.respond = { 200 to answer("Call me tomorrow.") }
    phone.open(PLAIN, "uh call me um call me tomorrow")

    phone.tap("AI CORE", "FIX VOICE")
    phone.waitFor("Call me tomorrow.")
    phone.tap("REPLACE")

    assertEquals("Call me tomorrow.", phone.text)
    assertTrue(google.sent(), "dictated" in google.sent())
  }

  @Test
  fun `Claude gives a second opinion on Gemini's answer, and that one can take the place of the text`() {
    google.respond = { 200 to answer("Their going home.") }
    anthropic.respond = { 200 to claudeAnswer("They're going home.") }
    phone.open(PLAIN, "there going home")
    saveClaudeKey()

    phone.tap("AI CORE", "FIX TYPOS")
    phone.waitFor("Their going home.")
    assertEquals(0, anthropic.requests.size)
    phone.tap("SECOND OPINION FROM SUGARTAINT")
    phone.waitFor("They're going home.")
    phone.find("SECOND OPINION FROM SUGARTAINT").assertDoesNotExist()
    phone.find("SECOND OPINION FROM CYPHER").assertDoesNotExist()
    phone.tap("REPLACE")

    assertEquals("They're going home.", phone.text)
    for (part in listOf("there going home", "Their going home.", "Correct the spelling")) assertTrue(part, part in anthropic.sent())
  }

  @Test
  fun `a second opinion that fails can be asked for again`() {
    anthropic.respond = { 529 to "" }
    phone.open(PLAIN, "hello")
    saveClaudeKey()
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("Gemini reply")

    phone.tap("SECOND OPINION FROM SUGARTAINT")
    phone.waitFor("Claude is overloaded right now. Try again in a minute.")
    anthropic.respond = { 200 to claudeAnswer("Claude agrees") }
    phone.tap("AGAIN")

    phone.waitFor("Claude agrees")
    assertEquals(1, google.requests.size)
  }

  @Test
  fun `without a key for Claude there is no second opinion`() {
    phone.open(PLAIN, "hello")
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("Gemini reply")

    phone.find("SECOND OPINION FROM SUGARTAINT").assertDoesNotExist()
  }

  private fun saveClaudeKey() = runBlocking { BrainKey(phone.context, Brain.Claude).save("sk-ant-not-a-real-key") }

  // --- The phone's own AI ---

  @Test
  fun `the phone's own AI rewrites without the cloud, even in offline mode`() {
    useLocalAi()
    SavedSwitch.offlineMode(phone.context).isOn = true
    phone.open(PLAIN, "i has cheezburger")

    phone.tap("AI CORE", "FIX TYPOS")
    phone.waitFor("Local reply")

    assertTrue(phone.phone.model.asked.single(), "i has cheezburger" in phone.phone.model.asked.single())
    phone.tap("REPLACE")
    assertEquals("Local reply", phone.text)
    assertEquals(0, google.requests.size + anthropic.requests.size)
  }

  @Test
  fun `after the phone's own AI there is no second opinion from the cloud`() {
    useLocalAi()
    runBlocking { BrainKey(phone.context, Brain.Claude).save("sk-ant-not-a-real-key") }
    phone.open(PLAIN, "hello")

    phone.tap("AI CORE", "FORMAL")
    phone.waitFor("Local reply")

    phone.find("SECOND OPINION FROM SUGARTAINT").assertDoesNotExist()
    phone.find("SECOND OPINION FROM CYPHER").assertDoesNotExist()
  }

  @Test
  fun `a phone without an AI of its own asks the cloud, whatever the switch says`() {
    useLocalAi()
    phone.phone.model.status = LocalModel.Status.Missing
    phone.open(PLAIN, "hello")

    phone.tap("AI CORE", "FORMAL")
    phone.waitFor("Gemini reply")
  }

  @Test
  fun `the answer is there when the text field comes back from behind our own screen`() {
    useLocalAi()
    phone.phone.model.needsFront = true
    phone.phone.onLeave = { phone.keyboard.close() }
    phone.open(PLAIN, "i has cheezburger")

    phone.tap("AI CORE", "FIX TYPOS")
    phone.waitFor("Local reply")
    phone.open(PLAIN, "i has cheezburger")

    phone.find("Local reply").assertExists()
    phone.tap("REPLACE")
    assertEquals("Local reply", phone.text)
  }

  /** Android does not simply swap the two screens. It starts our screen as if it had a text field, and the real one twice. */
  @Test
  fun `the answer survives all that Android does on the way there and back`() {
    useLocalAi()
    phone.phone.model.needsFront = true
    phone.phone.onLeave = {
      phone.keyboard.open(BaseInputConnection(View(phone.context), false), EditorInfo().apply { packageName = phone.context.packageName })
      phone.keyboard.close()
    }
    phone.open(PLAIN, "i has cheezburger")

    phone.tap("AI CORE", "FIX TYPOS")
    phone.waitFor("Local reply")
    phone.open(PLAIN, "i has cheezburger")
    phone.close()
    phone.open(PLAIN, "i has cheezburger")

    phone.find("Local reply").assertExists()
    phone.tap("REPLACE")
    assertEquals("Local reply", phone.text)
  }

  @Test
  fun `back from our own screen, leaving the field stops a question to the cloud as always`() {
    useLocalAi()
    phone.phone.model.needsFront = true
    phone.open(PLAIN, "hello")
    phone.tap("AI CORE", "REWRITE")
    phone.waitFor("Local reply")
    val patience = CountDownLatch(1)
    google.respond = { patience.await(); 200 to answer("Too late") }
    phone.phone.model.status = LocalModel.Status.Missing

    phone.tap("AGAIN")
    phone.waitUntil { google.calls.size == 1 }
    phone.close()

    phone.waitUntil { google.calls[0].isCanceled() }
    patience.countDown()
  }

  @Test
  fun `another field than the one before never sees the answer`() {
    useLocalAi()
    phone.phone.model.needsFront = true
    phone.phone.onLeave = { phone.keyboard.close() }
    phone.open(PLAIN, "my secret")
    phone.tap("AI CORE", "FIX TYPOS")
    phone.waitFor("Local reply")

    phone.open(PLAIN, "", app = "com.example.other")

    phone.find("Local reply").assertDoesNotExist()
    phone.find("q").assertExists()
  }

  private fun useLocalAi() {
    Pathways(phone.context).local.isOn = true
    phone.phone.model.status = LocalModel.Status.Ready
  }

  // --- The end ---

  @Test
  fun `CANCEL stops the request, and so does leaving the field`() {
    val patience = CountDownLatch(1)
    google.respond = { patience.await(); 200 to answer("Too late") }
    phone.open(PLAIN, "hello")

    phone.tap("AI CORE", "REWRITE")
    phone.waitUntil { google.calls.size == 1 }
    phone.tap("CANCEL")
    phone.find("REWRITE").assertExists()
    phone.waitUntil { google.calls[0].isCanceled() }

    phone.tap("REWRITE")
    phone.waitUntil { google.calls.size == 2 }
    phone.open(PLAIN)
    phone.waitUntil { google.calls[1].isCanceled() }
    patience.countDown()

    phone.find("Too late").assertDoesNotExist()
  }
}
