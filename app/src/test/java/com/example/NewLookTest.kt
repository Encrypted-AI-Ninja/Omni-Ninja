package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import com.example.ime.KeyboardTheme
import com.example.ui.CinematicSequenceOverlay
import com.example.ui.CompanionApp
import com.example.ui.KeyboardPage
import com.example.ui.theme.MyApplicationTheme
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
  fun `the cutscene's buttons keep clear of the clock and the phone's own buttons`() {
    lateinit var view: View
    composeTestRule.setContent {
      view = LocalView.current
      MyApplicationTheme { CompanionApp() }
    }
    composeTestRule.onNodeWithText("ANIME CINEMATIC SEQUENCE").performClick()

    val phoneBars = Insets.of(0, 100, 0, 150)
    composeTestRule.runOnIdle {
      ViewCompat.dispatchApplyWindowInsets(
        view,
        WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), phoneBars).build(),
      )
    }

    val screen = composeTestRule.onNodeWithTag("cinematic_overlay_container").fetchSemanticsNode().boundsInRoot
    val close = composeTestRule.onNodeWithTag("btn_close_cinematic").fetchSemanticsNode().boundsInRoot
    val speed = composeTestRule.onNodeWithText("1.0x SPEED").fetchSemanticsNode().boundsInRoot
    assertTrue("close button at $close", close.top >= phoneBars.top)
    assertTrue("speed button at $speed on $screen", speed.bottom <= screen.bottom - phoneBars.bottom)
  }

  @Test
  fun `taps on the cutscene do not reach the screen behind it`() {
    var tapsBehind = 0
    composeTestRule.setContent {
      Box(Modifier.fillMaxSize().clickable { tapsBehind++ })
      CinematicSequenceOverlay(onDismiss = {})
    }

    composeTestRule.onNodeWithTag("cinematic_overlay_container").performTouchInput { click(Offset(4f, 4f)) }

    assertEquals(0, tapsBehind)
  }

  @Test
  fun `the back gesture closes the cutscene and not the app`() {
    lateinit var back: OnBackPressedDispatcher
    composeTestRule.setContent {
      back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
      MyApplicationTheme { CompanionApp() }
    }
    composeTestRule.onNodeWithText("ANIME CINEMATIC SEQUENCE").performClick()

    composeTestRule.runOnIdle { back.onBackPressed() }

    composeTestRule.onNodeWithTag("cinematic_overlay_container").assertDoesNotExist()
    composeTestRule.onNodeWithText("Dojo").assertExists()
  }

  @Test
  fun `taking off the red sash removes it from the ninja's picture`() {
    openApp()
    val ninja = composeTestRule.onNode(hasStateDescription("With his red sash"))
    ninja.assertExists()

    composeTestRule.onNodeWithText("REMOVE RED SASH").performClick()

    ninja.assertDoesNotExist()
    composeTestRule.onNode(hasStateDescription("Without his red sash")).assertExists()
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

  @Test
  @Config(qualifiers = "w411dp-h900dp-xhdpi")
  fun `the top bar looks the same on every tab`() {
    lateinit var view: View
    composeTestRule.setContent {
      view = LocalView.current
      MyApplicationTheme { CompanionApp() }
    }

    val bars =
      TABS.map { tab ->
        composeTestRule.onNodeWithText(tab).performClick()
        val end = composeTestRule.onNodeWithTag("scan_star_btn").fetchSemanticsNode().boundsInRoot.bottom.toInt()
        composeTestRule.runOnIdle {
          val bar = Bitmap.createBitmap(view.width, end, Bitmap.Config.ARGB_8888)
          view.draw(Canvas(bar))
          bar
        }
      }

    TABS.zip(bars).forEach { (tab, bar) -> assertTrue("other top bar on $tab", bar.sameAs(bars[1])) }
  }

  @Test fun `button labels fit on a narrow phone`() = checkAllLabels()

  @Test
  @Config(fontScale = 1.5f)
  fun `button labels fit on a narrow phone with large text`() = checkAllLabels()

  @Test fun `button labels on the keyboard's page fit on a narrow phone`() = checkKeyboardPage()

  @Test
  @Config(fontScale = 1.5f)
  fun `button labels on the keyboard's page fit on a narrow phone with large text`() = checkKeyboardPage()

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

    composeTestRule.onNodeWithText("ANIME CINEMATIC SEQUENCE").performClick()
    misfits += misfitsOn("Cutscene")
    composeTestRule.onNodeWithTag("btn_close_cinematic").performClick()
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

  private fun checkKeyboardPage() {
    composeTestRule.setContent { MyApplicationTheme { KeyboardPage(viewModel(), isForAi = false, onClose = {}) } }

    assertEquals("", misfitsOn("Keyboard page").joinToString("\n"))
    val namesCutInTwo =
      KeyboardTheme.entries.map { it.label }.filter { name ->
        val layout = composeTestRule.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().textLayout()
        (0 until layout.lineCount - 1).any { line -> !name[layout.getLineEnd(line) - 1].isWhitespace() }
      }
    assertEquals(emptyList<String>(), namesCutInTwo)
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
      val button = Rect(control.positionInRoot, control.size.toSize()).inflate(1f)
      val layout = label.textLayout()
      val problem =
        when {
          layout.lineCount > 1 -> "wraps"
          layout.multiParagraph.maxIntrinsicWidth > layout.size.width || layout.didOverflowHeight -> "is cut off"
          label.place().let { !button.contains(it.topLeft) || !button.contains(it.bottomRight) } -> "sticks out"
          else -> return@mapNotNull null
        }
      "$screen: ${layout.layoutInput.text} $problem"
    }
  }

  /** As large as it is drawn, for labels that were made to fit, and also where the edge of the screen cuts something off: one only has to scroll for that. */
  private fun SemanticsNode.place() =
    layoutInfo.coordinates.let { Rect(it.localToRoot(Offset.Zero), it.localToRoot(Offset(it.size.width.toFloat(), it.size.height.toFloat()))) }

  private fun SemanticsNode.textLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    config[SemanticsActions.GetTextLayoutResult].action!!(results)
    return results.single()
  }

  private companion object {
    val TABS = listOf("Dojo", "Ops", "BioSync", "Vault", "Tactical")
  }
}
