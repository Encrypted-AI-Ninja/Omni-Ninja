package com.example.ime

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.TextView
import android.widget.inline.InlineContentView
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.UiVersions.INLINE_UI_VERSION_1
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.ime.OpenKeyboard.Companion.PASSWORD
import com.example.ime.OpenKeyboard.Companion.PLAIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Logins from a password manager such as Proton Pass, above the keys. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class LoginsTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val phone by lazy { OpenKeyboard(composeTestRule) }
  private val look = KeyLook(KeyboardSettings(), isHidden = false)

  @Test
  fun `Android is told how the chips should look and that they fit into the strip`() {
    val request = Logins(context).request(abilities(), look)!!

    val chip = request.inlinePresentationSpecs.single()
    assertEquals(listOf(INLINE_UI_VERSION_1), UiVersions.getVersions(chip.style))
    assertEquals("as tall as the strip's buttons", 80, chip.maxSize.height)
    assertTrue("no room for a mail address", chip.maxSize.width >= 400)
    assertTrue("no room for an icon alone", chip.minSize.width <= 80)
  }

  @Test
  fun `a phone that draws chips in an unknown way gets no request`() {
    assertNull(Logins(context).request(Bundle(), look))
    assertNotNull(Logins(context).request(abilities(), look))
  }

  @Test
  fun `logins take the place of the tools until they are used up`() {
    phone.open(PASSWORD)

    offer("me@proton.me", "Open Proton Pass")
    assertEquals(listOf("me@proton.me", "Open Proton Pass"), shown())
    phone.find("Voice typing").assertDoesNotExist()
    phone.find("q").assertExists()

    offer()
    assertEquals(emptyList<String>(), shown())
    phone.find("Voice typing").assertExists()
  }

  @Test
  fun `the tools are one tap away`() {
    phone.open(PASSWORD)
    offer("me@proton.me")

    phone.tap("Tools")
    phone.find("Voice typing").assertExists()

    offer("me@proton.me")
    assertEquals("new logins stay hidden", listOf("me@proton.me"), shown())
  }

  /** The password manager draws each of them on its own, in whatever order it likes. */
  @Test
  fun `logins stand in their order, also when one comes late or not at all`() {
    phone.open(PASSWORD)
    val answers = mutableListOf<(View?) -> Unit>()
    composeTestRule.runOnIdle { phone.keyboard.logins.show(List(3) { { done: (View?) -> Unit -> answers += done } }) }

    answer { answers[2](login("third")) }
    answer { answers[1](null) }
    answer { answers[0](login("first")) }

    assertEquals(listOf("first", "third"), shown())
  }

  @Test
  fun `a login for the last field does not show up in the next one`() {
    phone.open(PASSWORD)
    lateinit var late: (View?) -> Unit
    composeTestRule.runOnIdle { phone.keyboard.logins.show(listOf({ done -> late = done })) }

    answer { phone.keyboard.logins.clear() }
    answer { late(login("me@proton.me")) }

    assertEquals(emptyList<String>(), shown())
  }

  @Test
  fun `a hidden keyboard and an open panel show no logins`() {
    phone.open(PLAIN)
    offer("me@proton.me")

    phone.tap("Tools", "Clipboard")
    offer("me@proton.me")
    assertEquals(emptyList<String>(), shown())
    phone.tap("Clipboard")
    assertEquals(listOf("me@proton.me"), shown())

    phone.hold("1")
    assertEquals(emptyList<String>(), shown())
  }

  @Test
  fun `chips that do not fit can be scrolled, and never reach over the button beside them`() {
    val row = LoginRow(context)
    val chips = List(3) { login("$it").apply { minimumWidth = 200; minimumHeight = 80 } }
    row.show(chips)
    row.measure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(80, MeasureSpec.EXACTLY))
    row.layout(0, 0, 300, 80)

    assertEquals(200, chips[0].clipBounds.width())
    assertTrue("reaches over the edge", chips[1].left + chips[1].clipBounds.right <= 300)
    assertTrue(chips[2].clipBounds.isEmpty)

    row.scrollTo(150, 0)
    assertEquals(150, chips[0].clipBounds.left)
    assertEquals(200, chips[1].clipBounds.width())
  }

  /** Android's own view for a chip has no size of its own. Android only writes it into the layout parameters. */
  @Test
  fun `a chip gets the size that Android has drawn it in`() {
    val chip = ReflectionHelpers.callConstructor(InlineContentView::class.java, ClassParameter.from(Context::class.java, context))
    chip.layoutParams = ViewGroup.LayoutParams(220, 80)
    val row = LoginRow(context)
    row.show(listOf(chip))
    row.measure(MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(80, MeasureSpec.EXACTLY))
    row.layout(0, 0, 600, 80)

    assertEquals("220 x 80", "${chip.width} x ${chip.height}")
  }

  private fun abilities(): Bundle = UiVersions.newStylesBuilder().let {
    it.addStyle(androidx.autofill.inline.v1.InlineSuggestionUi.newStyleBuilder().build())
    it.build()
  }

  private fun login(name: String) = TextView(context).apply { text = name }

  private fun offer(vararg names: String) =
    answer { phone.keyboard.logins.show(names.map { name -> { done: (View?) -> Unit -> done(login(name)) } }) }

  private fun answer(what: () -> Unit) {
    composeTestRule.runOnIdle(what)
    composeTestRule.waitForIdle()
  }

  /** What really hangs in the keyboard. */
  private fun shown(): List<String> = phone.window.all().filterIsInstance<LoginRow>().flatMap { it.all() }.filterIsInstance<TextView>().map { "${it.text}" }.toList()

  private fun View.all(): Sequence<View> =
    sequenceOf(this) + if (this is ViewGroup) (0 until childCount).asSequence().flatMap { getChildAt(it).all() } else emptySequence()
}
