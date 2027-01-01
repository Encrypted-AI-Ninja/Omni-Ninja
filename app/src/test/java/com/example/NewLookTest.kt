package com.example

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import com.example.ui.CompanionApp
import com.example.ui.theme.MyApplicationTheme
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A narrow phone, where labels have the least room. Extra tall, so that nothing has to scroll. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h4000dp-xhdpi", sdk = [36])
class NewLookTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `the anime button plays the cutscene`() {
    openApp()

    composeTestRule.onNodeWithText("ANIME CINEMATIC SEQUENCE").performClick()

    composeTestRule.onNodeWithTag("cinematic_overlay_container").assertExists()
  }

  @Test
  fun `taking off the red sash removes it from the ninja's picture`() {
    openApp()
    composeTestRule.onNodeWithContentDescription("Red sash").assertExists()

    composeTestRule.onNodeWithText("REMOVE RED SASH").performClick()

    composeTestRule.onNodeWithContentDescription("Red sash").assertDoesNotExist()
  }

  @Test
  fun `only the open tab is marked as open`() {
    openApp()

    for (open in TABS) {
      composeTestRule.onNodeWithText(open).performClick()

      assertEquals(
        listOf(open),
        TABS.filter {
          val tab = composeTestRule.onNodeWithText(it).fetchSemanticsNode()
          assertEquals(Role.Tab, tab.config.getOrNull(SemanticsProperties.Role))
          tab.config[SemanticsProperties.Selected]
        },
      )
    }
  }

  @Test
  @Config(qualifiers = "w411dp-h900dp-hdpi")
  fun `the bottom bar keeps its height when another tab opens`() {
    openApp()

    val heights =
      TABS.map {
        composeTestRule.onNodeWithText(it).performClick()
        composeTestRule.onNodeWithText(it).fetchSemanticsNode().size.height
      }

    assertEquals("heights on $TABS", TABS.map { heights.first() }, heights)
  }

  @Test fun `button labels fit on a narrow phone`() = checkAllLabels()

  @Test
  @Config(fontScale = 1.5f)
  fun `button labels fit on a narrow phone with large text`() = checkAllLabels()

  @Test
  @Config(qualifiers = "w411dp-h900dp-notnight-xhdpi")
  fun `the clock stays white on the dark top bar when the phone is in light mode`() {
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      scenario.onActivity {
        val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
        assertFalse("dark clock on a dark bar", bars.isAppearanceLightStatusBars)
        assertFalse("dark back button on a dark bar", bars.isAppearanceLightNavigationBars)
      }
    }
  }

  private fun openApp() = composeTestRule.setContent { MyApplicationTheme { CompanionApp() } }

  private fun checkAllLabels() {
    openApp()
    val misfits = mutableListOf<String>()

    for (tab in TABS) {
      composeTestRule.onNodeWithText(tab).performClick()
      misfits += misfitsOn(tab)
    }
    composeTestRule.onNodeWithText("Ops").performClick()
    composeTestRule.onNodeWithTag("btn_call_consent").performClick()
    misfits += misfitsOn("Ops during a call")
    composeTestRule.onNodeWithTag("emergency_trigger").performClick()
    misfits += misfitsOn("Emergency menu")
    composeTestRule.onNodeWithTag("btn_code_red").performClick()
    misfits += misfitsOn("Wipe confirmation")

    assertEquals("", misfits.joinToString("\n"))
  }

  /** Labels that wrap, are cut off, or stick out of their button or tab. */
  private fun misfitsOn(screen: String): List<String> {
    val isControl =
      SemanticsMatcher("is a button or a tab") {
        it.config.getOrNull(SemanticsProperties.Role) in listOf(Role.Button, Role.Tab)
      }
    val isText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    val labels =
      composeTestRule
        .onAllNodes(isText and hasAnyAncestor(isControl), useUnmergedTree = true)
        .fetchSemanticsNodes()
    assertTrue("no labels found on $screen", labels.isNotEmpty())

    return labels.mapNotNull { label ->
      val control = generateSequence(label.parent) { it.parent }.first { isControl.matches(it) }
      val layout = label.textLayout()
      val problem =
        when {
          layout.lineCount > 1 -> "wraps"
          layout.hasVisualOverflow -> "is cut off"
          control.boundsInRoot.union(label.boundsInRoot) != control.boundsInRoot -> "sticks out"
          else -> return@mapNotNull null
        }
      "$screen: ${layout.layoutInput.text} $problem"
    }
  }

  private fun Rect.union(other: Rect) =
    Rect(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

  private fun SemanticsNode.textLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    config[SemanticsActions.GetTextLayoutResult].action!!(results)
    return results.single()
  }

  private companion object {
    val TABS = listOf("Dojo", "Ops", "BioSync", "Vault", "Tactical")
  }
}
