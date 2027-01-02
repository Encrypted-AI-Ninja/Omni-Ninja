package com.example.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeysTest {

  private val plain = field(InputType.TYPE_CLASS_TEXT)

  @Test
  fun `every sign of a computer keyboard can be typed`() {
    val signs = signsOn(Page.Letters) + signsOn(Page.Symbols) + signsOn(Page.MoreSymbols)
    val capitals = signs.map { it.uppercase() }

    val missing = ('!'..'~').map { it.toString() } - signs.toSet() - capitals.toSet()

    assertEquals(emptyList<String>(), missing)
  }

  @Test
  fun `every page can delete, leave a space, press enter and go back to the letters`() {
    for (page in Page.entries) {
      val keys = keysOn(page)

      for (key in listOf(Key.Backspace, Key.Space, Key.Enter)) assertTrue("$key on $page", key in keys)
      if (page != Page.Letters) assertTrue("letters from $page", Key.Turn(Page.Letters) in keys)
    }
  }

  @Test
  fun `all pages can be reached`() {
    val reached = Page.entries.flatMap { keysOn(it) }.filterIsInstance<Key.Turn>().map { it.page }.toSet()

    assertEquals(Page.entries.toSet(), reached + openingPage(field(InputType.TYPE_CLASS_PHONE)))
  }

  @Test
  fun `all rows are equally wide, so that no key covers another one`() {
    for (page in Page.entries) for (row in rowsOf(page, plain)) {
      val width = row.indent * 2 + row.keys.sumOf { it.width.toDouble() }.toFloat()

      assertEquals("$page: ${row.keys.map { it.key }}", 10f, width, 0.001f)
    }
  }

  @Test
  fun `no key is on a page twice`() {
    for (page in Page.entries) {
      val keys = keysOn(page)
      assertEquals("$page", keys.distinct(), keys)
    }
  }

  @Test
  fun `the comma makes room for what an address needs`() {
    val email = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
    val web = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)

    assertTrue(Key.Sign(",") in keysOn(Page.Letters))
    assertTrue(Key.Sign("@") in keysOn(Page.Letters, email))
    assertTrue(Key.Sign("/") in keysOn(Page.Letters, web))
  }

  @Test
  fun `a field for numbers opens with number keys, every other field with letters`() {
    val numbers = listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)
    for (type in numbers) assertEquals(Page.Numbers, openingPage(field(type)))

    assertEquals(Page.Letters, openingPage(plain))
    assertEquals(Page.Letters, openingPage(field(InputType.TYPE_NULL)))
  }

  // --- Where the keys are ---

  @Test
  fun `every key is found at its own middle`() {
    for (page in Page.entries) {
      val map = KeyMap(rowsOf(page, plain), Rect(0f, 0f, 1080f, 800f))

      assertEquals(keysOn(page).size, map.keys.size)
      for (placed in map.keys) assertEquals(placed, map.at(placed.bounds.center))
    }
  }

  @Test
  fun `a touch beside the keys counts for the nearest one`() {
    val map = KeyMap(rowsOf(Page.Letters, plain), Rect(0f, 0f, 1000f, 500f))

    assertEquals("left of the a", Key.Sign("a"), map.at(Offset(3f, 250f))?.key)
    assertEquals("right of the l", Key.Sign("l"), map.at(Offset(997f, 250f))?.key)
    assertEquals("a little above", Key.Sign("1"), map.at(Offset(50f, -20f))?.key)
    assertEquals("a little below", Key.Space, map.at(Offset(500f, 520f))?.key)
  }

  @Test
  fun `a frame around the keys takes no touch away from them`() {
    val map = KeyMap(rowsOf(Page.Letters, plain), Rect(20f, 10f, 980f, 480f))

    assertEquals(20f, map.keys.minOf { it.bounds.left }, 0.01f)
    assertEquals(10f, map.keys.minOf { it.bounds.top }, 0.01f)
    assertEquals(980f, map.keys.maxOf { it.bounds.right }, 0.01f)
    assertEquals(480f, map.keys.maxOf { it.bounds.bottom }, 0.01f)
    assertEquals("on the left edge", Key.Sign("q"), map.at(Offset(1f, 150f))?.key)
    assertEquals("on the right edge", Key.Sign("p"), map.at(Offset(999f, 150f))?.key)
    assertEquals("on the lower edge", Key.Space, map.at(Offset(500f, 499f))?.key)
  }

  @Test
  fun `a touch far away from the keys counts for none`() {
    val map = KeyMap(rowsOf(Page.Letters, plain), Rect(0f, 0f, 1000f, 500f))

    assertNull(map.at(Offset(500f, -80f)))
    assertNull(map.at(Offset(500f, 580f)))
  }

  private fun field(type: Int) = Field(EditorInfo().apply { inputType = type })

  private fun keysOn(page: Page, field: Field = plain) = rowsOf(page, field).flatMap { row -> row.keys.map { it.key } }

  private fun signsOn(page: Page) = keysOn(page).filterIsInstance<Key.Sign>().map { it.text }
}
