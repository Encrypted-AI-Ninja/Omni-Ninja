package com.example.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.ime.Comm
import com.example.ime.KeyboardSettings
import com.example.ime.LetterColor
import com.example.ime.QuickAnswers
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h4000dp-xhdpi")
class CommCardsTest {
  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private var settings by mutableStateOf(KeyboardSettings())

  @Test
  fun `each button has a switch and a color of its own`() {
    rule.setContent { MyApplicationTheme { CommsCard(settings) { settings = it(settings) } } }

    rule.onNodeWithContentDescription("Pink: Mail").performClick()
    rule.onNodeWithContentDescription("Red: Texts").performClick()
    rule.onNodeWithContentDescription("Pink: Mail").assertIsSelected()
    assertEquals(mapOf(Comm.Mail to LetterColor.Pink, Comm.Texts to LetterColor.Red), settings.commColors)
    rule.onNodeWithContentDescription("The theme's own: Mail").performClick()
    assertEquals(setOf(Comm.Texts), settings.commColors.keys)

    rule.onNodeWithText("Calls").performClick()
    assertEquals(setOf(Comm.Texts, Comm.Mail), settings.comms)
    rule.onNodeWithTag("colors_Phone").assertDoesNotExist()
  }

  @Test
  fun `the quick answers are the user's own words, and they are saved`() {
    rule.setContent { MyApplicationTheme { QuickAnswersCard() } }
    rule.waitUntil(5_000) { rule.onAllNodesWithText(QuickAnswers.FIRST[0]).fetchSemanticsNodes().isNotEmpty() }

    rule.onNodeWithTag("quick_answer_1").performTextReplacement("Diaper duty. Give me ten.")
    rule.waitUntil(5_000) { runBlocking { QuickAnswers(context).all.first() } == listOf(QuickAnswers.FIRST[0], "Diaper duty. Give me ten.") }
  }
}
