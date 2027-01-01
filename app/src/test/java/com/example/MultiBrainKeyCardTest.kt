package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.FakeGoogle.Companion.answer
import com.example.FakeGoogle.Companion.error
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.Brains
import com.example.data.Claude
import com.example.data.Gemini
import com.example.data.SavedSwitch
import com.example.data.SlotFourBrain
import com.example.data.Vector
import com.example.ui.CompanionApp
import com.example.ui.CompanionViewModel
import com.example.ui.theme.MyApplicationTheme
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiBrainKeyCardTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val clipboard = application.getSystemService(ClipboardManager::class.java)
  private val anthropic = FakeAnthropic()
  private val openAi = FakeChatServer()
  private val google =
    FakeGoogle().apply { respond = { 200 to if (it.method == "GET") "{}" else answer("Gemini reply") } }

  @Test
  fun `a key from the clipboard is saved with one tap and makes chat work`() {
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-test-key\n"))
    openKeyCard()
    waitForTag("gemini_key_missing")

    tap("gemini_key_save")
    waitFor("The key works.")
    assertEquals("GET", google.requests.single().method)

    composeTestRule.onNodeWithText("Ops").performClick()
    composeTestRule.onNodeWithTag("chat_text_input").performScrollTo().performTextInput("What is next?")
    composeTestRule.onNodeWithTag("chat_send_button").performClick()
    waitFor("Gemini reply")
    assertEquals("AIza-test-key", google.requests.last().header("x-goog-api-key"))
  }

  @Test
  fun `a typed key stays hidden`() {
    openKeyCard()
    waitForTag("gemini_key_missing")

    composeTestRule.onNodeWithTag("gemini_key_input").performScrollTo().performTextInput("AIza-typed-key")
    composeTestRule.onNodeWithTag("gemini_key_input").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    tap("gemini_key_save")

    waitFor("The key works.")
    assertEquals("AIza-typed-key", runBlocking { BrainKey(application, Brain.Gemini).get() })
    composeTestRule.onNodeWithText("AIza", substring = true).assertDoesNotExist()
  }

  @Test
  fun `a wrong key is reported right away`() {
    google.respond = { 400 to error(400, "INVALID_ARGUMENT", "API key not valid.", "API_KEY_INVALID") }
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-wrong-key"))
    openKeyCard()
    waitForTag("gemini_key_missing")

    tap("gemini_key_save")

    waitFor("doesn't work")
  }

  @Test
  fun `pasting something that is not a key says so`() {
    openKeyCard()
    waitForTag("gemini_key_missing")

    tap("gemini_key_save")
    waitFor("Nothing is copied")

    clipboard.setPrimaryClip(ClipData.newPlainText("joke", "Chuck Norris — no key needed"))
    tap("gemini_key_save")
    waitFor("can't be a key for Cypher")
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `offline mode also keeps the key check off the internet`() {
    SavedSwitch.offlineMode(application).isOn = true
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-test-key"))
    openKeyCard()
    waitForTag("gemini_key_missing")

    tap("gemini_key_save")

    waitFor("Offline mode is on, so nothing was sent.")
    assertEquals("AIza-test-key", runBlocking { BrainKey(application, Brain.Gemini).get() })
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `a saved key can be checked again and removed`() {
    runBlocking { assertNull(BrainKey(application, Brain.Gemini).save("AIza-test-key")) }
    openKeyCard()
    waitForTag("gemini_key_saved")

    tap("gemini_key_check")
    waitFor("The key works.")

    tap("gemini_key_remove")
    waitForTag("gemini_key_missing")
    assertFalse(runBlocking { BrainKey(application, Brain.Gemini).isSaved.first() })
  }

  // --- A new key for the old one ---

  @Test
  fun `a new key takes over with two taps`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-old-key") }
    openKeyCard()
    waitForTag("gemini_key_saved")
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-new-key"))

    tap("gemini_key_rotate")
    tap("gemini_key_save")

    waitFor("has taken over")
    assertEquals("AIza-new-key", runBlocking { BrainKey(application, Brain.Gemini).get() })
  }

  @Test
  fun `a new key that does not work leaves the old one in its place`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-old-key") }
    google.respond = { 400 to error(400, "INVALID_ARGUMENT", "API key not valid.", "API_KEY_INVALID") }
    openKeyCard()
    waitForTag("gemini_key_saved")
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-wrong-key"))

    tap("gemini_key_rotate")
    tap("gemini_key_save")

    waitFor("the old one stays")
    assertEquals("AIza-old-key", runBlocking { BrainKey(application, Brain.Gemini).get() })
  }

  /** Google may be out of reach. That says nothing about the key. */
  @Test
  fun `a new key that could not be checked is kept`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-old-key") }
    google.respond = { 503 to "" }
    openKeyCard()
    waitForTag("gemini_key_saved")
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-new-key"))

    tap("gemini_key_rotate")
    tap("gemini_key_save")

    waitFor("overloaded")
    assertEquals("AIza-new-key", runBlocking { BrainKey(application, Brain.Gemini).get() })
  }

  // --- Vector and slot 4 ---

  @Test
  fun `Vector gives the third opinion on a document`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    runBlocking { BrainKey(application, Brain.Claude).save("sk-ant-test-key") }
    runBlocking { BrainKey(application, Brain.OpenAi).save("sk-proj-test-key") }
    anthropic.respond = { 200 to claudeAnswer("Three duties") }
    openAi.respond = { 200 to chatAnswer("One deadline is missing") }
    pickedFile = file("letter.pdf", "%PDF-1.7 a letter".toByteArray())
    openKeyCard()
    composeTestRule.onNodeWithText("Ops").performClick()

    tap("btn_scan_file")
    waitFor("Three duties")
    waitFor("SECOND OPINION FROM VECTOR")
    tap("btn_second_opinion")
    waitFor("One deadline is missing")
    waitFor("THIRD OPINION FROM CYPHER")
    tap("btn_second_opinion")
    waitFor("Gemini reply")

    composeTestRule.onNodeWithText("One deadline is missing").assertExists()
    composeTestRule.onNodeWithTag("btn_second_opinion").assertDoesNotExist()
  }

  @Test
  fun `the user can talk to one of them by name`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    runBlocking { BrainKey(application, Brain.OpenAi).save("sk-proj-test-key") }
    openKeyCard()
    composeTestRule.onNodeWithText("Ops").performClick()
    waitForTag("brain_OpenAi")

    tap("brain_OpenAi")
    chat("Hello?")

    waitFor("Vector reply")
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `slot 4 takes Lumo with its token`() {
    openKeyCard()
    waitForTag("custom_key_missing")

    tap("custom_lumo")
    composeTestRule.onNodeWithTag("custom_key_input").performScrollTo().performTextInput("my-token")
    tap("custom_key_save")

    waitFor("LUMO-LITE")
    waitFor("Slot 4 answers.")
    assertEquals("https://lumo-api.proton.me/v1/models", openAi.requests.single().url.toString())
    assertEquals("Bearer my-token", openAi.requests.single().header("Authorization"))
  }

  /** Opening the page must not use the internet or Google's quota. */
  @Test
  fun `looking at the card sends nothing`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }

    openKeyCard()
    waitForTag("gemini_key_saved")

    assertTrue(google.requests.isEmpty())
  }

  // --- Claude ---

  @Test
  fun `a Claude key is checked without a question, and then chat goes to Claude`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    anthropic.respond = { 200 to if (it.method == "GET") "{}" else claudeAnswer("Claude reply") }
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "sk-ant-test-key\n"))
    openKeyCard()
    waitForTag("claude_key_missing")

    tap("claude_key_save")
    waitFor("The key works.")
    assertEquals("GET", anthropic.requests.single().method)

    chat("What is next?")
    waitFor("Claude reply")
    assertEquals("sk-ant-test-key", anthropic.requests.last().header("x-api-key"))
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `a key in the wrong box says where it belongs`() {
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "sk-ant-test-key"))
    openKeyCard()
    waitForTag("gemini_key_missing")

    tap("gemini_key_save")

    waitFor("belongs in the box for Sugartaint")
  }

  @Test
  fun `the chosen team decides who gets the question`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    runBlocking { BrainKey(application, Brain.Claude).save("sk-ant-test-key") }
    openKeyCard()

    tap("team_GeminiOnly")
    chat("Hello?")

    waitFor("Gemini reply")
    assertEquals(0, anthropic.requests.size)
  }

  @Test
  fun `the chat remembers what was said before`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    openKeyCard()
    chat("My cat is called Katana.")
    waitFor("Gemini reply")

    composeTestRule.onNodeWithTag("chat_text_input").performTextInput("What is my cat called?")
    tap("chat_send_button")
    composeTestRule.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      google.requests.size == 2
    }

    assertTrue(google.sent(), "My cat is called Katana." in google.sent())
  }

  // --- The memory ---

  @Test
  fun `a memory file is imported and goes along with the chat`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    pickedFile = file("Soul.md", "Call me Doysh. I have two girls.".toByteArray())
    openKeyCard()
    waitFor("NO MEMORY YET")

    tap("memory_pick")
    waitFor("MEMORY SAVED: 7 WORDS")
    chat("Hello?")
    waitFor("Gemini reply")

    assertTrue(google.sent(), "I have two girls." in google.sent())
  }

  @Test
  fun `a picture is no memory, and a pasted one can be forgotten again`() {
    pickedFile = file("ninja.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0, 1, 2))
    openKeyCard()
    tap("memory_pick")
    waitFor("That is not a text.")

    clipboard.setPrimaryClip(ClipData.newPlainText("memory", "Call me Doysh."))
    tap("memory_paste")
    waitFor("MEMORY SAVED: 3 WORDS")
    composeTestRule.onNodeWithText("That is not a text.", substring = true).assertDoesNotExist()

    tap("memory_remove")
    waitFor("NO MEMORY YET")
  }

  // --- Documents ---

  @Test
  fun `a real document goes to the AI, and the other one gives a second opinion on it`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    runBlocking { BrainKey(application, Brain.Claude).save("sk-ant-test-key") }
    anthropic.respond = { 200 to claudeAnswer("Three duties") }
    google.respond = { 200 to answer("It holds up") }
    pickedFile = file("letter.pdf", "%PDF-1.7 a letter".toByteArray())
    openKeyCard()
    composeTestRule.onNodeWithText("Ops").performClick()

    tap("btn_scan_file")
    waitFor("Three duties")
    val inBase64 = "JVBERi0xLjcgYSBsZXR0ZXI="
    assertTrue(anthropic.sent(), """{"type":"document","source":{"media_type":"application/pdf","data":"$inBase64","type":"base64"}}""" in anthropic.sent())
    tap("btn_second_opinion")
    waitFor("It holds up")

    assertTrue(google.sent(), """"inlineData":{"mimeType":"application/pdf","data":"$inBase64"}""" in google.sent())
    assertTrue(google.sent(), "Three duties" in google.sent())
  }

  @Test
  fun `a document that nobody could read is not offered to sign`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    google.respond = { 503 to "" }
    pickedFile = file("letter.pdf", "%PDF-1.7 a letter".toByteArray())
    openKeyCard()
    composeTestRule.onNodeWithText("Ops").performClick()

    tap("btn_scan_file")

    waitFor("Gemini is overloaded")
    composeTestRule.onNodeWithText("SIGN DOC").assertDoesNotExist()
  }

  /** The switch works on words. A file would go out with everything in it. */
  @Test
  fun `with the privacy switch on a file stays on the phone`() {
    runBlocking { BrainKey(application, Brain.Gemini).save("AIza-test-key") }
    SavedSwitch.privacy(application).isOn = true
    pickedFile = file("letter.pdf", "%PDF-1.7 a letter".toByteArray())
    openKeyCard()
    composeTestRule.onNodeWithText("Ops").performClick()

    tap("btn_scan_file")

    waitFor("The privacy switch is on")
    assertEquals(0, google.requests.size)
  }

  private var pickedFile: Uri? = null

  private fun file(name: String, content: ByteArray): Uri =
    Uri.parse("content://files/$name").also { shadowOf(application.contentResolver).registerInputStreamSupplier(it) { content.inputStream() } }

  /** Android's file picker, in which the user has already picked. */
  private class FilePicker(private val file: Uri?) : ActivityResultRegistryOwner {
    override val activityResultRegistry =
      object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
          dispatchResult(requestCode, file)
        }
      }
  }

  private fun chat(text: String) {
    composeTestRule.onNodeWithText("Ops").performClick()
    composeTestRule.onNodeWithTag("chat_text_input").performScrollTo().performTextInput(text)
    tap("chat_send_button")
  }

  private fun openKeyCard() {
    val viewModel = CompanionViewModel(application, Brains(application, Gemini(application, google.api), Claude(application, anthropic.api), Vector(application, openAi.chat), SlotFourBrain(application, openAi.chat)))
    composeTestRule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides FilePicker(pickedFile)) {
        MyApplicationTheme { CompanionApp(viewModel) }
      }
    }
    composeTestRule.onNodeWithText("Tactical").performClick()
  }

  private fun tap(tag: String) {
    composeTestRule.onNodeWithTag(tag).performScrollTo().performClick()
  }

  private fun waitForTag(tag: String) =
    composeTestRule.waitUntil("$tag to show", 5_000) {
      composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

  private fun waitFor(text: String) =
    composeTestRule.waitUntil("\"$text\" to show", 5_000) {
      composeTestRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
