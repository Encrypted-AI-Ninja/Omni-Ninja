package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.Brains
import com.example.data.SurvivalLog
import com.example.data.SurvivalLog.Kind
import com.example.ui.CompanionApp
import com.example.ui.CompanionViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h9000dp-xhdpi")
class SurvivalCardTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()

  @Test
  fun `a note is logged and can be cleared away`() {
    open()
    composeTestRule.onNodeWithTag("survival_add").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("survival_clear").assertIsNotEnabled()

    composeTestRule.onNodeWithTag("survival_input").performTextInput("Two gallons of water left")
    composeTestRule.onNodeWithTag("survival_add").performClick()
    waitFor("Two gallons of water left", times = 1)

    composeTestRule.onNodeWithTag("survival_clear").performClick()
    waitFor("Two gallons of water left", times = 0)
  }

  @Test
  fun `the newest five are shown, and the others on demand`() {
    runBlocking { repeat(7) { SurvivalLog(application).add(Kind.Note, "Note $it.") } }
    open()
    waitFor("Note 2.", times = 1)
    composeTestRule.onNodeWithText("Note 1.").assertDoesNotExist()

    composeTestRule.onNodeWithText("SHOW ALL 7").performClick()

    composeTestRule.onNodeWithText("Note 0.").assertExists()
  }

  @Test
  fun `the card says whether the network is up`() {
    PhoneNetwork.connect()
    open()
    composeTestRule.onNodeWithText("NETWORK IS UP").assertIsDisplayed()

    PhoneNetwork.cut()

    waitFor("NO NETWORK", times = 1)
  }

  private fun open() {
    val viewModel = CompanionViewModel(application, Brains(application, FakeBrain("Gemini"), FakeBrain("Claude")))
    composeTestRule.setContent { MyApplicationTheme { CompanionApp(viewModel) } }
    composeTestRule.onNodeWithText("Tactical").performClick()
  }

  private fun waitFor(text: String, times: Int) = composeTestRule.waitUntil(5_000) {
    shadowOf(Looper.getMainLooper()).idle()
    composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().size == times
  }
}
