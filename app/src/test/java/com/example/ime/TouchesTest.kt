package com.example.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.example.QuietMainThread
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fingers on the keys. Keys are 100 wide and 100 high here. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TouchesTest {

  @get:Rule val quietMainThread = QuietMainThread()

  private val field = Field(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
  private val map = KeyMap(rowsOf(Page.Letters, field), Rect(0f, 0f, 1000f, 500f))
  private val done = mutableListOf<String>()
  private var canPurge = true
  private var armed = true
  private val sparks = mutableListOf<Float?>()

  private val actions =
    object : KeyActions {
      override val isArmed = false

      override fun fuse(burned: Float?) = Unit

      override fun detonate() = Unit

      override fun touched(key: Key) = Unit

      override fun press(key: Key) {
        done += name(key)
      }

      override fun hold(key: Key): Boolean {
        if (key != Key.Backspace && key != Key.Sign("e")) return false
        done += "hold ${name(key)}"
        return true
      }

      override fun swipeLeft(): Boolean {
        if (canPurge) done += "purge"
        return canPurge
      }

      override val isArmed
        get() = armed

      override fun fuse(burned: Float?) {
        sparks += burned
      }

      override fun detonate() {
        done += "boom"
      }
    }

  @Test
  fun `a tap types when the finger leaves`() = fingers {
    down(1, "h")
    assertEquals(emptyList<String>(), done)
    assertTrue(pressed("h"))

    up(1)

    assertEquals(listOf("h"), done)
    assertFalse(pressed("h"))
  }

  /** Fast typing: the second thumb lands before the first one has left. */
  @Test
  fun `two quick thumbs type in the order in which they landed`() = fingers {
    down(1, "t")
    down(2, "h")
    up(2)
    down(3, "e")
    up(1)
    up(3)

    assertEquals(listOf("t", "h", "e"), done)
  }

  @Test
  fun `a third finger does not mix up the first two`() = fingers {
    down(1, "a")
    down(2, "b")
    down(3, "c")
    up(1)
    up(2)
    up(3)

    assertEquals(listOf("a", "b", "c"), done)
  }

  @Test
  fun `shift works at once, so that it can be held for the next letter`() = fingers {
    down(1, Key.Shift)
    assertEquals(listOf("Shift"), done)

    down(2, "k")
    up(2)
    up(1)

    assertEquals(listOf("Shift", "k"), done)
  }

  @Test
  fun `holding a key with a macro does not type its letter too`() = fingers {
    down(1, "e")
    pause(600)
    assertEquals(listOf("hold e"), done)

    up(1)

    assertEquals(listOf("hold e"), done)
  }

  @Test
  fun `holding any other key still types its letter`() = fingers {
    down(1, "h")
    pause(2_000)
    up(1)

    assertEquals(listOf("h"), done)
  }

  @Test
  fun `holding backspace goes on deleting, first letters and then words`() = fingers {
    down(1, Key.Backspace)
    assertEquals(listOf("Backspace"), done)
    pause(300)
    assertEquals("a slow tap deletes one letter", 1, done.size)

    pause(900)
    val letters = done.size
    assertTrue("$letters letters after 1.2 seconds", letters in 8..25)
    assertFalse("hold Backspace" in done)

    pause(1_500)
    assertTrue("hold Backspace" in done)

    up(1)
    val deleted = done.size
    pause(2_000)
    assertEquals("nothing more after the finger has left", deleted, done.size)
  }

  @Test
  fun `another finger ends the deleting`() = fingers {
    down(1, Key.Backspace)
    pause(600)
    down(2, "h")
    done.clear()

    pause(1_000)
    up(2)

    assertEquals(listOf("h"), done)
  }

  @Test
  fun `a finger that slides to another letter types that letter`() = fingers {
    down(1, "f")
    pause(200)
    move(1, middleOf("g"))
    assertTrue(pressed("g"))
    assertFalse(pressed("f"))
    up(1)

    assertEquals(listOf("g"), done)
  }

  /** A thumb rolls over the glass a little. That must not change the letter. */
  @Test
  fun `a finger that only trembles types the letter it landed on`() = fingers {
    down(1, "f")
    move(1, middleOf("f") + Offset(62f, 10f))
    up(1)

    assertEquals(listOf("f"), done)
  }

  @Test
  fun `a finger that slides off the keys types nothing, unless it comes back`() = fingers {
    down(1, "f")
    pause(700)
    move(1, Offset(450f, -90f))
    assertFalse(pressed("f"))
    up(1)
    assertEquals(emptyList<String>(), done)

    down(1, "f")
    pause(700)
    move(1, Offset(450f, -90f))
    move(1, middleOf("h"))
    up(1)
    assertEquals(listOf("h"), done)
  }

  @Test
  fun `sliding from a letter to another kind of key types nothing`() = fingers {
    down(1, "z")
    pause(200)
    move(1, map.keys.first { it.key == Key.Shift }.bounds.center)
    up(1)

    assertEquals(emptyList<String>(), done)
  }

  @Test
  fun `a quick swipe to the left is the panic purge and types nothing`() = fingers {
    down(1, "k")
    swipe(1, from = middleOf("k"), to = middleOf("s") + Offset(0f, 30f), millis = 150)
    up(1)

    assertEquals(listOf("purge"), done)
  }

  @Test
  fun `a slow, short, upward or switched off swipe is no purge`() = fingers {
    down(1, "k")
    swipe(1, from = middleOf("k"), to = middleOf("s"), millis = 1_500)
    up(1)
    assertEquals("slow", listOf("s"), done)

    done.clear()
    down(1, "k")
    swipe(1, from = middleOf("k"), to = middleOf("h"), millis = 100)
    up(1)
    assertEquals("short", listOf("h"), done)

    done.clear()
    down(1, Key.Space)
    swipe(1, from = Offset(450f, 450f), to = Offset(150f, 50f), millis = 150)
    up(1)
    assertEquals("upward", emptyList<String>(), done)

    canPurge = false
    down(1, "k")
    swipe(1, from = middleOf("k"), to = middleOf("s"), millis = 150)
    up(1)
    assertEquals("switched off", listOf("s"), done)
  }

  @Test
  fun `a touch that Android takes back types nothing`() = fingers {
    down(1, "h")
    cancel()
    pause(1_000)
    up(1)
    assertEquals(emptyList<String>(), done)
    assertFalse(pressed("h"))

    down(1, Key.Backspace)
    cancel()
    done.clear()
    pause(1_000)
    assertEquals(emptyList<String>(), done)
  }

  // --- The detonator ---

  @Test
  fun `holding the space bar for two and a half seconds blows the text up, and types no space`() = fingers {
    down(1, Key.Space)
    pause(2_400)
    assertEquals("not yet", emptyList<String>(), done)
    pause(200)
    assertEquals(listOf("boom"), done)
    up(1)

    assertEquals(listOf("boom"), done)
    assertEquals("the fuse is out", null, sparks.last())
    assertEquals("it burned down evenly", sparks.filterNotNull().sorted(), sparks.filterNotNull())
  }

  @Test
  fun `lifting the finger before the end puts the fuse out`() = fingers {
    down(1, Key.Space)
    pause(2_300)
    assertTrue("it burns", sparks.last()!! > 0.8f)
    up(1)
    pause(3_000)

    assertEquals("only a space", listOf("Space"), done)
    assertEquals(null, sparks.last())
  }

  @Test
  fun `an ordinary tap on the space bar shows no fuse at all`() = fingers {
    down(1, Key.Space)
    pause(300)
    up(1)

    assertEquals(emptyList<Float?>(), sparks)
    assertEquals(listOf("Space"), done)
  }

  @Test
  fun `the next finger and a touch that Android takes back put the fuse out`() = fingers {
    down(1, Key.Space)
    pause(1_500)
    down(2, "h")
    pause(2_000)
    up(2)
    assertEquals(listOf("Space", "h"), done)

    done.clear()
    down(1, Key.Space)
    pause(1_500)
    cancel()
    pause(2_000)
    assertEquals(emptyList<String>(), done)
    assertEquals(null, sparks.last())
  }

  @Test
  fun `while the detonator is switched off, the space bar stays a space bar`() = fingers {
    armed = false
    down(1, Key.Space)
    pause(4_000)
    up(1)

    assertEquals(listOf("Space"), done)
    assertEquals(emptyList<Float?>(), sparks)
  }

  // --- Helpers ---

  private fun fingers(test: Fingers.() -> Unit) = runTest { Fingers(this, Touches(backgroundScope, map::at, 250f, actions)).test() }

  private inner class Fingers(private val scope: TestScope, private val touches: Touches) {
    fun down(finger: Long, letter: String) = touches.down(finger, middleOf(letter), scope.currentTime)

    fun down(finger: Long, key: Key) = touches.down(finger, map.keys.first { it.key == key }.bounds.center, scope.currentTime)

    fun move(finger: Long, to: Offset) = touches.move(finger, to, scope.currentTime)

    fun swipe(finger: Long, from: Offset, to: Offset, millis: Long) {
      for (step in 1..10) {
        pause(millis / 10)
        move(finger, from + (to - from) * (step / 10f))
      }
    }

    fun up(finger: Long) = touches.up(finger)

    fun cancel() = touches.cancel()

    fun pause(millis: Long) = scope.advanceTimeBy(millis)
  }

  private fun pressed(letter: String) = map.keys.first { it.key == Key.Sign(letter) }.isPressed

  private fun middleOf(letter: String) = map.keys.first { it.key == Key.Sign(letter) }.bounds.center

  private fun name(key: Key) = if (key is Key.Sign) key.text else key.toString()
}
