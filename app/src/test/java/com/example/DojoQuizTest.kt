package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.CompanionDatabase
import com.example.ui.CompanionViewModel
import com.example.ui.FlashCard
import com.example.ui.TacticalTab
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DojoQuizTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val viewModel = CompanionViewModel(application)

  @Test
  fun `a right answer earns 150 stars, locks the question and offers the next one`() {
    val card = openQuiz()
    waitUntil("the saved profile to load") { stars() != null }
    val starsBefore = stars()!!

    tap(card.options[card.correctAnswerIndex])

    composeTestRule.onNodeWithText("CORRECT! +150 Stars.", substring = true).assertExists()
    card.options.forEach { composeTestRule.onNodeWithText(it).assertIsNotEnabled() }
    waitUntil("the stars to arrive") { stars() == starsBefore + 150 }

    tap("NEXT QUESTION")

    composeTestRule.onNodeWithText("CORRECT!", substring = true).assertDoesNotExist()
    val next = viewModel.activeQuizCard.value!!
    composeTestRule.onNodeWithText(next.question).assertExists()
    next.options.forEach { composeTestRule.onNodeWithText(it).assertIsEnabled() }
  }

  @Test
  fun `a wrong answer gives the right one and dents the armor`() {
    val armorBefore = viewModel.armorHealth.value
    val card = openQuiz()

    tap(card.options[card.wrongAnswerIndex])

    composeTestRule
      .onNodeWithText("Answer: ${card.options[card.correctAnswerIndex]}", substring = true)
      .assertExists()
    composeTestRule.onNodeWithText("Armor Integrity: ${armorBefore - 15}%").assertExists()
  }

  /** Two quick taps can both land before the buttons are redrawn as locked. */
  @Test
  fun `only the first answer to a question counts`() {
    viewModel.startNewQuiz()
    val card = viewModel.activeQuizCard.value!!
    viewModel.answerQuiz(card.wrongAnswerIndex)
    val armor = viewModel.armorHealth.value
    val feedback = viewModel.quizFeedback.value

    viewModel.answerQuiz(card.wrongAnswerIndex)
    viewModel.answerQuiz(card.correctAnswerIndex)

    assertEquals(armor, viewModel.armorHealth.value)
    assertEquals(feedback, viewModel.quizFeedback.value)
  }

  @Test
  fun `the next question is never the one just asked`() {
    viewModel.startNewQuiz()
    repeat(50) {
      val previous = viewModel.activeQuizCard.value
      viewModel.startNewQuiz()
      assertNotEquals(previous, viewModel.activeQuizCard.value)
    }
  }

  private fun openQuiz(): FlashCard {
    composeTestRule.setContent { MyApplicationTheme { TacticalTab(viewModel) } }
    tap("START QUIZ")
    return viewModel.activeQuizCard.value!!
  }

  private fun tap(label: String) {
    composeTestRule.onNodeWithText(label).performScrollTo().performClick()
  }

  /** Saving goes back and forth between the database and the main thread, which only runs when it is told to. */
  private fun waitUntil(what: String, isDone: () -> Boolean) =
    composeTestRule.waitUntil(what, 5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      isDone()
    }

  private fun stars() = runBlocking {
    CompanionDatabase.getDatabase(application).companionDao().getProfileSync()?.totalStars
  }

  private val FlashCard.wrongAnswerIndex
    get() = options.indices.first { it != correctAnswerIndex }
}
