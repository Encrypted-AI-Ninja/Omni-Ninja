package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CompanionApp
import com.example.ui.KeyboardPage
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen is extra tall so that every button is on it without scrolling. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h16000dp-xhdpi", sdk = [36])
class ReadableButtonsTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val unreadable = mutableListOf<String>()

  @Test
  fun `button labels stand out from their buttons`() {
    composeTestRule.setContent { MyApplicationTheme { CompanionApp() } }

    for (tab in listOf("Dojo", "Ops", "BioSync", "Vault", "Tactical")) {
      composeTestRule.onNodeWithText(tab).performClick()
      checkButtonsOn(tab)
    }
    composeTestRule.onNodeWithText("START QUIZ").performClick()
    checkButtonsOn("Tactical during a quiz")
    composeTestRule.onNodeWithText("Ops").performClick()
    composeTestRule.onNodeWithTag("btn_call_consent").performClick()
    checkButtonsOn("Ops during a call")

    assertEquals("", unreadable.joinToString("\n"))
  }

  @Test
  fun `the page behind a dialog does not show through its buttons`() {
    composeTestRule.setContent { MyApplicationTheme { CompanionApp() } }

    composeTestRule.onNodeWithTag("emergency_trigger").performClick()
    checkButtonsOn("Emergency menu")
    composeTestRule.onNodeWithTag("btn_code_red").performClick()
    checkButtonsOn("Wipe confirmation")

    assertEquals("", unreadable.joinToString("\n"))
  }

  @Test
  fun `button labels on the keyboard's page stand out`() {
    composeTestRule.setContent { MyApplicationTheme { KeyboardPage(viewModel(), isForAi = false, onClose = {}) } }

    checkButtonsOn("Keyboard page")

    assertEquals("", unreadable.joinToString("\n"))
  }

  private fun checkButtonsOn(screen: String) {
    val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    val isText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    val labels =
      composeTestRule
        .onAllNodes(isText and hasAnyAncestor(isButton and isEnabled()), useUnmergedTree = true)
        .fetchSemanticsNodes()
    assertTrue("no buttons found on $screen", labels.isNotEmpty())

    // A dialog is a separate window, in front of the app's own.
    val window = labels.last().root
    val pixels = screenshot(window)
    for (label in labels.filter { it.root == window }) {
      val area = label.boundsInRoot
      val colors =
        (area.left.toInt() until area.right.toInt()).flatMap { x ->
          (area.top.toInt() until area.bottom.toInt()).map { y -> pixels[x, y] }
        }
      val text = label.config[SemanticsProperties.Text].joinToString()
      assertTrue("$screen: $text is below the end of the screen", colors.isNotEmpty())
      val shades = colors.map { it.compositeOver(Color.Black).luminance() }
      // WCAG contrast ratio. 3 to 1 is its minimum for controls.
      val contrast = (shades.max() + 0.05) / (shades.min() + 0.05)
      if (contrast < 3) unreadable += "$screen: $text (%.1f to 1)".format(contrast)
      if (colors.any { it.alpha < 1f }) unreadable += "$screen: $text (see-through)"
    }
  }

  private fun screenshot(window: RootForTest?) = composeTestRule.runOnIdle {
    val view = (window as ViewRootForTest).view
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    bitmap.asImageBitmap().toPixelMap()
  }
}
