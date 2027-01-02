package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.Brains
import com.example.data.Kennel
import com.example.ime.KeyboardSetup
import com.example.ui.Body
import com.example.ui.CarbonGoldForge
import com.example.ui.CompanionViewModel
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.GhostTip
import com.example.ui.GhostTipSetting
import com.example.ui.GhostTips
import com.example.ui.KeyboardTip
import com.example.ui.Look
import com.example.ui.MultiBrainKeyCard
import com.example.ui.Wear
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class GhostTipTest {
  @get:Rule(order = 0) val phoneKeyStore = PhoneKeyStore()
  @get:Rule(order = 1) val rule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private var time = 1_767_225_600_000
  private val tips = GhostTips(context) { time }
  private var step by mutableStateOf<String?>("one")
  private var taps = 0
  private lateinit var view: View

  @Before fun setUp() = GhostTips.use(tips)

  @After fun tearDown() = GhostTips.use(null)

  @Test
  fun `a hint comes after twelve quiet seconds, and not before`() {
    show { Card("card") }

    pass(11_500)
    assertGone()
    pass(1_000)
    assertShown("Hint for one")
  }

  @Test
  fun `a tap on the hint sends it away for good, and the button under it is not pressed`() {
    show { Card("card") }
    pass(13_000)

    rule.onNodeWithTag("ghost_tip").performTouchInput { click() }
    pass(50)
    assertGone()

    pass(60_000)
    assertGone()
    assertEquals(0, taps)
    assertFalse("not even after a restart", GhostTips(context) { time }.show("card/one"))
  }

  @Test
  fun `a touch of the card sends it away too, and still does what it should`() {
    show { Card("card") }
    pass(13_000)

    rule.onNodeWithTag("card_button").performTouchInput { click() }
    pass(50)

    assertGone()
    assertEquals(1, taps)
    pass(60_000)
    assertGone()
  }

  @Test
  fun `every step has a hint of its own`() {
    show { Card("card") }
    pass(13_000)
    step = "two"
    pass(50)
    assertGone()

    pass(13_000)
    assertShown("Hint for two")

    step = null
    pass(60_000)
    assertGone()
  }

  @Test
  fun `a touch starts the waiting anew`() {
    show { Card("card") }
    pass(10_000)
    rule.onNodeWithTag("card_button").performTouchInput { click() }
    pass(10_000)
    assertGone()
    pass(3_000)
    assertShown("Hint for one")
  }

  @Test
  fun `nobody is disturbed while typing`() {
    show { Card("card") }
    rule.onNodeWithTag("card_field").performTouchInput { click() }
    openKeyboard(true)
    pass(30_000)
    assertGone()

    // Dictated words come without the keyboard.
    openKeyboard(false)
    pass(10_000)
    rule.onNodeWithTag("card_field").performTextInput("Hello")
    pass(10_000)
    assertGone()
    pass(3_000)
    assertShown("Hint for one")
    rule.onNodeWithTag("card_field").performTextInput(" again")
    pass(50)
    assertGone()
  }

  @Test
  fun `only one hint at a time in the whole app`() {
    show {
      Card("first")
      Card("second")
    }
    pass(13_000)
    assertEquals(1, rule.onAllNodesWithTag("ghost_tip").fetchSemanticsNodes().size)
    pass(60_000)
    assertEquals(1, rule.onAllNodesWithTag("ghost_tip").fetchSemanticsNodes().size)

    rule.onNodeWithTag("ghost_tip").performTouchInput { click() }
    pass(5_000)
    assertGone()
    pass(8_000)
    assertEquals(1, rule.onAllNodesWithTag("ghost_tip").fetchSemanticsNodes().size)
  }

  @Test
  fun `a card that is out of sight waits until it is seen`() {
    show {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(1_500.dp))
        Card("card")
      }
    }
    pass(60_000)
    assertEquals(null, tips.shown)

    rule.mainClock.autoAdvance = true
    rule.onNodeWithTag("card_button").performScrollTo()
    rule.mainClock.autoAdvance = false
    pass(13_000)
    assertShown("Hint for one")
  }

  /** Who fetches a key in the browser has not stopped. */
  @Test
  fun `time in another app does not count`() {
    val phone = object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    show { CompositionLocalProvider(LocalLifecycleOwner provides phone) { Card("card") } }
    pass(5_000)
    phone.lifecycle.currentState = Lifecycle.State.CREATED
    pass(60_000)
    assertEquals(null, tips.shown)

    phone.lifecycle.currentState = Lifecycle.State.RESUMED
    pass(50)
    pass(11_000)
    assertGone()
    pass(2_000)
    assertShown("Hint for one")
  }

  @Test
  fun `kick rocks sends all hints away for a day`() {
    val viewModel = CompanionViewModel(context, Brains(context, FakeBrain("Gemini"), FakeBrain("Claude")))
    show { Card("card") }
    pass(13_000)
    assertShown("Hint for one")

    viewModel.sendMessage("Oh, KICK ROCKS already!")
    pass(60_000)
    assertGone()
    assertFalse(tips.isOn)

    time += 23 * 3_600_000
    assertFalse(tips.mayShow("other/one"))
    time += 2 * 3_600_000
    assertTrue(tips.mayShow("other/one"))
  }

  @Test
  fun `the switch turns them off, and back on after kick rocks`() {
    show {
      GhostTipSetting()
      Card("card")
    }
    rule.onNodeWithTag("switch_ghost_tips").assertIsOn().performClick()
    pass(50)
    rule.onNodeWithTag("switch_ghost_tips").assertIsOff()
    pass(60_000)
    assertGone()

    rule.onNodeWithTag("switch_ghost_tips").performClick()
    tips.hushForADay()
    pass(50)
    rule.onNodeWithText("because you said kick rocks", substring = true).assertExists()
    rule.onNodeWithTag("switch_ghost_tips").assertIsOff().performClick()
    pass(50)
    rule.onNodeWithTag("switch_ghost_tips").assertIsOn()
    pass(13_000)
    assertShown("Hint for one")
  }

  @Test
  fun `while the ninja is locked up, his hints keep quiet as well`() {
    Kennel(context).isCaged = true
    show { Card("card") }
    pass(60_000)
    assertGone()
  }

  // --- Blinking ---

  @Test
  fun `the edge glows softly, and stops by itself`() {
    show { Card("card") }
    pass(13_000)
    val first = picture()
    pass(700)
    assertFalse("nothing moves", first.sameAs(picture()))

    pass(20_000)
    val last = picture()
    pass(700)
    assertTrue("it never stops", last.sameAs(picture()))
  }

  @Test
  fun `nothing blinks for people who have switched animations off`() {
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    show { Card("card") }
    pass(13_000)
    assertShown("Hint for one")
    assertCalm()

    step = "two"
    pass(50)
    assertGone()
    pass(13_000)
    assertShown("Hint for two")
  }

  @Test
  fun `nothing blinks for people who listen to the screen`() {
    shadowOf(context.getSystemService(AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
    show { Card("card") }
    pass(13_000)
    assertShown("Hint for one")
    assertCalm()
  }

  /** Waiting must not cost any battery. */
  @Test
  fun `nothing is drawn while no hint is there`() {
    show { Card("card") }
    pass(5_000)
    assertCalm()
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
  }

  // --- Cards that have them ---

  @Test
  @Config(qualifiers = "w360dp-h6000dp-xhdpi")
  fun `the card with the AI keys helps where the user stops`() {
    val viewModel = CompanionViewModel(context, Brains(context, FakeBrain("Gemini"), FakeBrain("Claude")))
    show { MultiBrainKeyCard(viewModel) }
    waitFor("gemini_key_missing")
    pass(13_000)
    rule.onNodeWithTag("ghost_tip").assertExists()
    rule.onNodeWithText("Cypher is free to start with", substring = true).assertExists()

    rule.onNodeWithTag("ghost_tip").performTouchInput { click() }
    pass(60_000)
    assertGone()
    assertEquals("the other three keep quiet", null, tips.shown)
  }

  @Test
  @Config(qualifiers = "w360dp-h6000dp-xhdpi")
  fun `who changes a key is told what comes next`() {
    runBlocking { BrainKey(context, Brain.Claude).save("sk-ant-test-key") }
    runBlocking { BrainKey(context, Brain.Gemini).save("AIza-test-key") }
    val viewModel = CompanionViewModel(context, Brains(context, FakeBrain("Gemini"), FakeBrain("Claude")))
    show { MultiBrainKeyCard(viewModel) }
    waitFor("claude_key_saved")

    rule.onNodeWithTag("claude_key_rotate").performClick()
    pass(13_000)

    rule.onNodeWithText("tap PASTE NEW KEY", substring = true).assertExists()
  }

  @Test
  fun `turning the keyboard on has a hint for each of its steps`() {
    var state by mutableStateOf(KeyboardSetup.State.Off)
    show { KeyboardTip(state) { ForgedCard { Body("Turn it on") } } }
    pass(13_000)
    rule.onNodeWithText("Android's list", substring = true).assertExists()

    state = KeyboardSetup.State.Allowed
    pass(13_000)
    rule.onNodeWithText("CHOOSE KEYBOARD", substring = true).assertExists()

    state = KeyboardSetup.State.InUse
    pass(60_000)
    assertGone()
  }

  @Test
  @Config(qualifiers = "w320dp-h800dp-xhdpi", fontScale = 2f)
  fun `a long hint is not cut off on a narrow phone with huge letters`() {
    show { KeyboardTip(KeyboardSetup.State.Off) { ForgedCard { Body("Turn it on") } } }
    pass(13_000)

    val hint = rule.onNodeWithText("Android's list", substring = true, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(hint.textLayout().let { !it.didOverflowHeight && !it.didOverflowWidth && it.lineCount > 1 })
    val box = rule.onNodeWithTag("ghost_tip").fetchSemanticsNode().boundsInRoot
    assertTrue("$box", hint.boundsInRoot.top >= box.top && hint.boundsInRoot.bottom <= box.bottom && box.left >= 0)
  }

  // --- Tools ---

  private fun show(content: @Composable () -> Unit) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      view = LocalView.current
      MyApplicationTheme { Wear(Look.Star) { Column { content() } } }
    }
    pass(100)
  }

  @Composable
  private fun Card(name: String) {
    var typed by remember { mutableStateOf("") }
    GhostTip(name, step, "Hint for $step", activity = typed) {
      ForgedCard {
        Body("A card with steps")
        ForgedTextField(typed, { typed = it }, "Name", Modifier.fillMaxWidth().testTag("${name}_field"))
        ForgedButton("GO ON", CarbonGoldForge, { taps++ }, Modifier.fillMaxWidth().testTag("${name}_button"))
        Body("The hint comes here.")
        Body("And here.")
      }
    }
  }

  private fun pass(time: Long) {
    rule.mainClock.advanceTimeBy(time)
    rule.waitForIdle()
    rule.mainClock.advanceTimeByFrame()
  }

  private fun waitFor(tag: String) = rule.waitUntil(8_000) {
    rule.mainClock.advanceTimeByFrame()
    rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
  }

  private fun openKeyboard(isUp: Boolean) {
    rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, if (isUp) 600 else 0)).setVisible(WindowInsetsCompat.Type.ime(), isUp).build()) }
    pass(50)
  }

  private fun assertShown(text: String) = assertEquals(1, rule.onAllNodesWithText(text).fetchSemanticsNodes().size)

  private fun assertGone() = assertEquals(0, rule.onAllNodesWithTag("ghost_tip").fetchSemanticsNodes().size)

  private fun assertCalm() {
    val first = picture()
    pass(700)
    assertTrue("something moves", first.sameAs(picture()))
  }

  private fun SemanticsNode.textLayout(): TextLayoutResult = mutableListOf<TextLayoutResult>().also { config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()

  private fun picture(): Bitmap = rule.runOnUiThread<Bitmap> { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
}
