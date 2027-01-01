package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.FakeGoogle.Companion.answer
import com.example.FakeGoogle.Companion.error
import com.example.data.Gemini
import com.example.data.GeminiKey
import com.example.data.SavedSwitch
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiKeyCardTest {

  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val clipboard = application.getSystemService(ClipboardManager::class.java)
  private val google =
    FakeGoogle().apply { respond = { 200 to if (it.method == "GET") "{}" else answer("Gemini reply") } }

  @Test
  fun `a key from the clipboard is saved with one tap and makes chat work`() {
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-test-key\n"))
    openKeyCard()
    waitFor("NO KEY YET")

    tap("PASTE KEY")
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
    waitFor("NO KEY YET")

    composeTestRule.onNodeWithTag("gemini_key_input").performScrollTo().performTextInput("AIza-typed-key")
    composeTestRule.onNodeWithTag("gemini_key_input").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    tap("SAVE KEY")

    waitFor("The key works.")
    assertEquals("AIza-typed-key", runBlocking { GeminiKey(application).get() })
    composeTestRule.onNodeWithText("AIza", substring = true).assertDoesNotExist()
  }

  @Test
  fun `a wrong key is reported right away`() {
    google.respond = { 400 to error(400, "INVALID_ARGUMENT", "API key not valid.", "API_KEY_INVALID") }
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-wrong-key"))
    openKeyCard()
    waitFor("NO KEY YET")

    tap("PASTE KEY")

    waitFor("doesn't work")
  }

  @Test
  fun `pasting something that is not a key says so`() {
    openKeyCard()
    waitFor("NO KEY YET")

    tap("PASTE KEY")
    waitFor("Nothing is copied")

    clipboard.setPrimaryClip(ClipData.newPlainText("joke", "Chuck Norris — no key needed"))
    tap("PASTE KEY")
    waitFor("can't be a Gemini key")
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `offline mode also keeps the key check off the internet`() {
    SavedSwitch.offlineMode(application).isOn = true
    clipboard.setPrimaryClip(ClipData.newPlainText("key", "AIza-test-key"))
    openKeyCard()
    waitFor("NO KEY YET")

    tap("PASTE KEY")

    waitFor("Offline mode is on")
    assertEquals("AIza-test-key", runBlocking { GeminiKey(application).get() })
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `a saved key can be checked again and removed`() {
    runBlocking { assertNull(GeminiKey(application).save("AIza-test-key")) }
    openKeyCard()
    waitFor("KEY SAVED")

    tap("CHECK KEY")
    waitFor("The key works.")

    tap("REMOVE KEY")
    waitFor("NO KEY YET")
    assertFalse(runBlocking { GeminiKey(application).isSaved.first() })
  }

  /** Opening the page must not use the internet or Google's quota. */
  @Test
  fun `looking at the card sends nothing`() {
    runBlocking { GeminiKey(application).save("AIza-test-key") }

    openKeyCard()
    waitFor("KEY SAVED")

    assertTrue(google.requests.isEmpty())
  }

  private fun openKeyCard() {
    val viewModel = CompanionViewModel(application, Gemini(application, google.api))
    composeTestRule.setContent { MyApplicationTheme { CompanionApp(viewModel) } }
    composeTestRule.onNodeWithText("Tactical").performClick()
  }

  private fun tap(label: String) {
    composeTestRule.onNodeWithText(label).performScrollTo().performClick()
  }

  private fun waitFor(text: String) =
    composeTestRule.waitUntil("\"$text\" to show", 5_000) {
      composeTestRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
