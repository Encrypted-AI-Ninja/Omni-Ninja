package com.example.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.example.PhoneKeyStore
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import com.example.ime.OpenKeyboard.Companion.SENTENCES
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class KeyboardTest {

  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val composeTestRule = createComposeRule()

  private val phone by lazy { OpenKeyboard(composeTestRule) }

  // --- Typing ---

  @Test
  fun `the keys show what they type, and type it`() {
    phone.open(SENTENCES)

    phone.tap("H", "i", "Space", "j", "o", "s", "h")

    assertEquals("Hi josh", phone.text)
  }

  @Test
  fun `shift makes one capital, twice keeps them on`() {
    phone.open(PLAIN)

    phone.tap("Shift", "A", "b")
    phone.tap("Shift", "Shift")
    phone.find("Shift").assertIsSelected()
    phone.tap("C", "D", "Shift", "e")

    assertEquals("AbCDe", phone.text)
  }

  @Test
  fun `backspace takes back a letter and enter starts a new line`() {
    phone.open(PLAIN or InputType.TYPE_TEXT_FLAG_MULTI_LINE)

    phone.tap("a", "b", "Backspace", "Enter", "c")

    assertEquals("a\nc", phone.text)
  }

  @Test
  fun `after a sign the space bar goes back to the letters`() {
    phone.open(PLAIN)

    phone.tap("Symbols", "&", "Space", "q")

    assertEquals("& q", phone.text)
  }

  @Test
  fun `an apostrophe goes back to the letters at once`() {
    phone.open(PLAIN, "don")

    phone.tap("Symbols", "'", "t")

    assertEquals("don't", phone.text)
  }

  @Test
  fun `more signs and the pictures have pages of their own`() {
    phone.open(PLAIN)

    phone.tap("Symbols", "More symbols", "€", "Letters", "Emoji", "🔥", "👻", "Letters", "x")

    assertEquals("€🔥👻x", phone.text)
  }

  @Test
  fun `a number field opens with a number pad`() {
    phone.open(InputType.TYPE_CLASS_PHONE)

    phone.tap("5", "5", "5", "-")

    assertEquals("555-", phone.text)
    assertTrue(phone.find("5").getUnclippedBoundsInRoot().run { right - left } > 90.dp)
  }

  @Test
  fun `the enter key says what it does and does it`() {
    phone.open(PLAIN, options = EditorInfo.IME_ACTION_SEARCH)
    phone.tap("Search")
    phone.open(PLAIN, options = EditorInfo.IME_ACTION_DONE)
    phone.tap("Done")

    assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_DONE), phone.actions)
  }

  @Test
  fun `the enter key shows the app's own word for it`() {
    phone.open(PLAIN, label = "Log in")

    phone.find("Log in").assertExists()
  }

  @Test
  fun `the next field starts on the letters page with nothing to undo`() {
    phone.open(PLAIN)
    phone.tap("a", "Symbols")

    phone.open(PLAIN)

    phone.find("q").assertExists()
    phone.find("Undo").assertIsNotEnabled()
  }

  @Test
  fun `an app that starts its field again changes neither caps lock nor the page`() {
    phone.open(PLAIN)
    phone.tap("Shift", "Shift", "A", "Symbols")

    phone.open(PLAIN, "A", again = true)
    phone.tap("&", "Letters", "B")

    assertEquals("A&B", phone.text)
  }

  @Test
  fun `the same field turned into a number field brings the number pad`() {
    phone.open(PLAIN)

    phone.open(InputType.TYPE_CLASS_NUMBER, again = true)

    phone.find("Numbers").assertDoesNotExist()
    phone.find("q").assertDoesNotExist()
    phone.find("7").assertExists()
  }

  // --- Macros ---

  @Test
  fun `holding a letter with a macro types the macro, a tap the letter`() {
    phone.open(PLAIN)

    phone.tap("e")
    phone.hold("e")
    phone.hold("r")

    assertEquals("e🚀r", phone.text)
  }

  @Test
  fun `the macro keys on the symbols page type the user's own texts`() {
    runBlocking { Macros(phone.context).save(listOf(Macro("j", "on my way"), Macro("k", "ok"), Macro("l", ""))) }
    phone.open(PLAIN)

    phone.tap("Symbols", "on my way")

    assertEquals("on my way", phone.text)
  }

  @Test
  fun `an empty macro leaves its letter alone`() {
    runBlocking { Macros(phone.context).save(listOf(Macro("j", ""), Macro("", "nothing"), Macro("l", "hi"))) }
    phone.open(PLAIN)

    phone.hold("j")
    phone.hold("l")

    assertEquals("jhi", phone.text)
  }

  // --- Stealth, purge, undo ---

  @Test
  fun `holding 1 hides the keyboard from curious eyes, holding 2 brings it back`() {
    phone.open(PLAIN)

    phone.hold("1")
    assertTrue(phone.keyboard.isStealth)
    phone.tap("a", "1")

    phone.hold("2")
    assertFalse(phone.keyboard.isStealth)

    assertEquals("a1", phone.text)
  }

  @Test
  fun `holding 2 types a 2 when nothing is hidden`() {
    phone.open(PLAIN)

    phone.hold("2")

    assertEquals("2", phone.text)
  }

  @Test
  fun `a swipe to the left wipes out five words, and undo brings them back`() {
    phone.settings.change { it.put(Tool.Redo, Spot.Strip) }
    phone.open(PLAIN, "one two three four five six")

    swipeLeft()
    assertEquals("one ", phone.text)

    phone.tap("Undo")
    assertEquals("one two three four five six", phone.text)
    phone.tap("Redo")
    assertEquals("one ", phone.text)
  }

  @Test
  fun `with the wipe switched off a swipe only types where it ends`() {
    phone.settings.change { it.copy(swipePurge = false) }
    phone.open(PLAIN, "one two")

    swipeLeft()

    assertTrue(phone.text, phone.text.startsWith("one two"))
  }

  @Test
  fun `undo is off until something was typed`() {
    phone.settings.change { it.put(Tool.Redo, Spot.Strip) }
    phone.open(PLAIN)
    phone.find("Undo").assertIsNotEnabled()

    phone.tap("a")

    phone.find("Undo").assertIsEnabled()
    phone.find("Redo").assertIsNotEnabled()
  }

  @Test
  fun `passwords are typed but never kept for undo`() {
    phone.open(PASSWORD)

    phone.tap("a", "b")

    assertEquals("ab", phone.text)
    phone.find("Undo").assertIsNotEnabled()
  }

  @Test
  fun `every kind of key feels different`() {
    phone.open(PLAIN or InputType.TYPE_TEXT_FLAG_MULTI_LINE)

    phone.hold("a", millis = 50)
    phone.hold("Backspace", millis = 50)
    phone.hold("Space", millis = 50)
    phone.hold("Enter", millis = 50)

    assertEquals(listOf(Touch.Letter, Touch.Erase, Touch.Space, Touch.Enter), phone.phone.felt)
  }

  // --- Place and letters ---

  @Test
  fun `a raised keyboard keeps its keys and stands higher`() {
    phone.open(PLAIN)
    val bottom = phone.find("Space").getUnclippedBoundsInRoot().bottom
    val size = phone.find("Space").getUnclippedBoundsInRoot().run { bottom - top }
    val whole = height()

    phone.settings.change { it.copy(bottomOffsetDp = 60) }
    phone.settle()

    assertEquals(whole + 60, height(), 1f)
    assertEquals(size.value, phone.find("Space").getUnclippedBoundsInRoot().run { this.bottom - top }.value, 1f)
    assertEquals(bottom.value, phone.find("Space").getUnclippedBoundsInRoot().bottom.value, 1f)
  }

  @Test
  fun `the keys keep working with every font and every size`() {
    phone.open(PLAIN)

    for (font in KeyFont.entries) {
      phone.settings.change { it.copy(font = font, keyTextSize = 150, panelTextSize = 180) }
      phone.tap("a")
    }

    assertEquals("a".repeat(KeyFont.entries.size), phone.text)
  }

  @Test
  fun `the strip leads to the settings and to the other keyboards`() {
    phone.open(PLAIN)

    phone.tap("More tools", "Keyboard settings", "Other keyboards")

    assertEquals(listOf("settings", "keyboards"), phone.phone.opened)
  }

  // --- Size ---

  @Test
  fun `the keyboard is as tall as the user wants, and taller in the chosen browsers`() {
    phone.settings.change { it.copy(height = 300) }

    phone.open(PLAIN)
    assertEquals(300f, height(), 1f)

    phone.open(PLAIN, app = Browser.Brave.app)
    assertEquals(450f, height(), 1f)
  }

  @Test
  fun `every theme keeps the height that the user wants`() {
    for (theme in KeyboardTheme.entries) {
      phone.settings.change { it.copy(theme = theme, height = 300) }
      phone.open(PLAIN)

      assertEquals("$theme", 300f, height(), 1f)
    }
  }

  @Test
  fun `a thumb on the very edge of the screen hits the key beside it`() {
    for (theme in KeyboardTheme.entries) {
      phone.settings.change { it.copy(theme = theme) }
      phone.open(PLAIN)
      val letters = phone.find("q").getUnclippedBoundsInRoot()

      touch { Offset(1f, letters.top.toPx() + 20f) }
      touch { Offset(width - 1f, letters.top.toPx() + 20f) }
      touch { Offset(width / 2f, height - 1f) }

      assertEquals("$theme", "qp ", phone.text)
    }
  }

  @Test
  @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
  fun `on a phone held sideways the app keeps its share of the screen`() {
    phone.open(PLAIN)

    assertTrue("${height()} tall", height() < 240f)
  }

  @Test
  @Config(qualifiers = "w320dp-h568dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `every sign fits on its key, even with large system letters`() {
    phone.open(PLAIN)
    phone.fontScale = 2f

    for (page in listOf("Symbols", "More symbols", "Letters", "Emoji")) {
      checkLabels()
      phone.tap(page)
    }
    checkLabels()
    phone.open(InputType.TYPE_CLASS_NUMBER)
    checkLabels()
    phone.open(PLAIN, label = "Registrieren")
    checkLabels()
  }

  @Test
  fun `every key has a name for people who cannot see it`() {
    phone.open(PLAIN)

    for (page in listOf("Symbols", "More symbols", "Letters", "Emoji", "Letters")) {
      for (key in keys()) assertTrue("a key without a name at ${key.boundsInRoot}", key.name.isNotBlank())
      phone.tap(page)
    }
  }

  private fun touch(place: TouchInjectionScope.() -> Offset) {
    composeTestRule.onRoot().performTouchInput { click(place()) }
    phone.settle()
  }

  private fun swipeLeft() {
    composeTestRule.onRoot().performTouchInput {
      val start = Offset(width * 0.8f, height * 0.6f)
      down(start)
      repeat(5) { moveBy(Offset(-width * 0.1f, 0f), delayMillis = 20) }
      up()
    }
    phone.settle()
  }

  private fun height() = composeTestRule.onRoot().getUnclippedBoundsInRoot().height.value

  private fun keys(): List<SemanticsNode> =
    composeTestRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().also { assertTrue("${it.size} keys", it.size > 20) }

  private val SemanticsNode.name
    get() =
      (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty())
        .joinToString("")

  /** Every text stays inside its key. */
  private fun checkLabels() {
    composeTestRule.waitForIdle()
    val isText = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
    val labels = composeTestRule.onAllNodes(isText, useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("${labels.size} labels", labels.size > 12)
    for (label in labels) {
      val key = label.parent!!
      val name = label.config[SemanticsProperties.Text].joinToString()
      assertTrue("$name sticks out of its key", label.boundsInRoot.run { intersect(key.boundsInRoot) == this })
      val layout = mutableListOf<TextLayoutResult>().also { label.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
      assertFalse("$name is cut", layout.isLineEllipsized(0) || layout.getLineRight(0) > layout.size.width + 1)
    }
  }
}
