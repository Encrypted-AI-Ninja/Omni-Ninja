package com.example.grab

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.example.debug.forgetSharedFolders
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SnipTest {
  @get:Rule val rule = createComposeRule()

  private val catches = Catches(ApplicationProvider.getApplicationContext())

  /** Half of it is red, and half of it is blue. */
  private val screen = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888).also { for (y in 0 until 400) for (x in 0 until 200) it.setPixel(x, y, if (y < 200) Color.RED else Color.BLUE) }

  @Before fun begin() = forgetSharedFolders()

  @After
  fun end() {
    catches.dropAll()
    TextReader.use(null)
  }

  @Test
  fun `the picture stands in the middle, as large as it can`() {
    assertEquals(Rect(0f, 0f, 400f, 800f), fit(IntSize(200, 400), IntSize(400, 800)))
    assertEquals(Rect(100f, 0f, 300f, 400f), fit(IntSize(200, 400), IntSize(400, 400)))
    assertEquals(Rect.Zero, fit(IntSize.Zero, IntSize(400, 400)))
  }

  @Test
  fun `what is inside the frame is cut out in the picture's own size`() {
    val piece = cut(screen, Rect(100f, 420f, 300f, 780f), IntSize(400, 800))

    assertEquals(100 to 180, piece.width to piece.height)
    assertEquals(Color.BLUE, piece.getPixel(50, 0))
  }

  @Test
  fun `a frame that hangs over the edge is cut off there, and one beside the picture or a tiny one means everything`() {
    val room = IntSize(400, 800)
    val piece = cut(screen, Rect(-50f, -80f, 100f, 100f), room)
    assertEquals(50 to 50, piece.width to piece.height)

    assertSame(screen, cut(screen, null, room))
    assertSame(screen, cut(screen, Rect(10f, 10f, 15f, 15f), room))
    assertSame("in the black border", screen, cut(screen, Rect(0f, 0f, 90f, 90f), IntSize(400, 400)))
  }

  private fun show(wantsText: Boolean): () -> Boolean {
    var isDone = false
    rule.setContent { MyApplicationTheme { SnipPage(screen, wantsText) { isDone = true } } }
    rule.onNodeWithTag("snip_picture").performTouchInput {
      down(androidx.compose.ui.geometry.Offset(40f, 40f))
      moveTo(androidx.compose.ui.geometry.Offset(150f, 150f))
      moveTo(androidx.compose.ui.geometry.Offset(240f, 240f))
      up()
    }
    return { isDone }
  }

  @Test
  fun `a frame drawn with the finger becomes a picture above the keys`() {
    val isDone = show(wantsText = false)
    rule.onNodeWithTag("snip_as_picture").performClick()
    rule.waitUntil(5_000) { isDone() }

    val one = catches.all.value.single()
    assertEquals("image/png", one.type)
    assertTrue(one.name, one.name.startsWith("Snip_"))
    val piece = one.preview(1_000)!!
    assertTrue("${piece.width}", piece.width in 80..110)
    assertEquals(Color.RED, piece.getPixel(10, 10))
  }

  @Test
  fun `the words in it can be taken instead`() {
    TextReader.use { "Total due: 42 dollars" }
    val isDone = show(wantsText = true)
    rule.onNodeWithTag("snip_as_text").performClick()
    rule.waitUntil(5_000) { isDone() }

    assertEquals("Total due: 42 dollars", catches.words.value)
    assertEquals(0, catches.all.value.size)
  }

  @Test
  fun `no words and a phone that can't read leave nothing behind`() {
    TextReader.use { null }
    val isDone = show(wantsText = true)
    rule.onNodeWithTag("snip_as_text").performClick()
    rule.waitUntil(5_000) { isDone() }

    assertNull(catches.words.value)
  }

  // --- Words that were read ---

  @Test
  fun `lines of a paragraph are joined, and words that were cut at the end of a line too`() {
    val page = "Your claim has been received and is now under re-\nview. We will write to you within ten business days.\n\nThank you for your patience."

    assertEquals("Your claim has been received and is now under review. We will write to you within ten business days.\n\nThank you for your patience.", tidy(page))
  }

  @Test
  fun `an address stays an address`() {
    assertEquals("Example Insurance\n12 Main Street\nSpringfield", tidy("  Example Insurance \n12 Main Street\nSpringfield\n\n \n"))
    assertEquals("", tidy(" \n\n "))
    assertEquals("a name with a dash is not a cut word", "He spoke to Anna-\nMaria", tidy("He spoke to Anna-\nMaria"))
  }
}
