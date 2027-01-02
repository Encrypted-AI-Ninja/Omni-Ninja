package com.example.avatar

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws him for real and looks at the picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NinjaFigureTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val voice = FloatArray(Viseme.entries.size).also { it[Viseme.aa.ordinal] = 1f }

  private fun figure(style: NinjaStyle, shot: Shot, seed: Int = 1) = NinjaFigure(Actor(Random(seed))).also { it.art = runBlocking { NinjaArt.load(context, style, shot) } }

  private fun NinjaFigure.wait(seconds: Float, mouth: FloatArray? = null) = repeat((seconds * 30).toInt()) { update(1 / 30f, mouth) }

  private fun NinjaFigure.picture(wide: Int = 400, high: Int = 438): Bitmap {
    val picture = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(android.graphics.Canvas(picture)), Size(wide.toFloat(), high.toFloat())) { draw(this) }
    return picture
  }

  private fun Bitmap.count(x: IntRange = 0 until width, y: IntRange = 0 until height, isSo: (Int) -> Boolean) = y.sumOf { row -> x.count { isSo(getPixel(it, row)) } }

  /** As bright as the bars of his voice. The dull green light on the edge of his cheek comes from the city behind him. */
  private fun isGreen(color: Int) = Color.alpha(color) > 100 && Color.green(color) > 175 && Color.green(color) > Color.red(color) * 1.5f && Color.green(color) > Color.blue(color) * 1.15f

  /** The lower half of his mask. */
  private fun Bitmap.mask() = count(174..232, 165..215) { isGreen(it) }

  @Test
  fun `while he is silent, his mask is plain black`() {
    for (style in NinjaStyle.entries) {
      val him = figure(style, Shot.Bust)
      him.wait(3f)
      repeat(8) {
        him.wait(1f)
        assertEquals("$style", 0, him.picture().mask())
        assertFalse(him.bars.isVisible)
      }
    }
  }

  @Test
  fun `five bars with sharp edges stand on it while he speaks, and are gone right after`() {
    val him = figure(NinjaStyle.Spiky, Shot.Bust)
    him.wait(0.5f)
    him.wait(0.4f, voice)
    assertTrue(him.picture().mask() > 60)
    val speaking = him.picture(1_200, 1_314)
    // Along a line through their middle: one bar after the other.
    val line = (450..750).map { x -> (540..600).maxOf { y -> Color.green(speaking.getPixel(x, y)) - Color.red(speaking.getPixel(x, y)) } > 90 }
    assertEquals(5, line.zipWithNext().count { (a, b) -> !a && b })

    him.wait(0.2f)
    assertFalse("gone within a blink", him.bars.isVisible)
    assertEquals(0, him.picture().mask())
  }

  @Test
  fun `his voice has the color of who speaks`() {
    val him = figure(NinjaStyle.Hooded, Shot.Bust)
    him.light = MaskLight.Cyan.color!!
    him.wait(0.4f, voice)

    val cyan = him.picture().count { Color.blue(it) > 180 && Color.blue(it) > Color.red(it) * 1.4f && Color.green(it) > 150 }
    assertTrue("$cyan", cyan > 60)
  }

  @Test
  fun `both styles can be drawn in every move and every shot, and nothing is cut off at the sides`() {
    for (style in NinjaStyle.entries) for (move in Move.entries.minus(Move.Clip)) {
      val him = figure(style, Shot.Full)
      him.actor.play(move)
      him.wait(0.15f)
      val picture = him.picture(264, 400)
      assertTrue("$style $move", picture.count { Color.alpha(it) > 200 } > 264 * 400 / 20)
      assertEquals("$style $move touches the left edge", 0, picture.count(x = 0..1) { Color.alpha(it) > 60 })
      assertEquals("$style $move touches the right edge", 0, picture.count(x = 262..263) { Color.alpha(it) > 60 })
    }
  }

  @Test
  fun `the long end of his scarf can be taken off`() {
    for (style in NinjaStyle.entries) {
      val him = figure(style, Shot.Bust)
      him.wait(1f)
      fun red() = him.picture().count(x = 300..399) { Color.alpha(it) > 200 && Color.red(it) > 80 && Color.red(it) > Color.green(it) * 2 }
      val with = red()
      him.hasSash = false
      assertTrue("$style $with ${red()}", with > red() + 150)
    }
  }

  @Test
  fun `he stands on the floor`() {
    val floor = (400 * NinjaFigure.FEET).toInt()
    for (move in listOf(Move.Idle, Move.Crouch)) {
      val him = figure(NinjaStyle.Spiky, Shot.Full)
      him.actor.play(move)
      him.wait(1f)
      val picture = him.picture(264, 400)
      assertTrue("$move", picture.count(y = floor - 6..floor) { Color.alpha(it) > 120 } > 5)
      assertEquals("$move", 0, picture.count(y = floor + 3 until 400) { Color.alpha(it) > 60 })
    }
  }

  @Test
  fun `the hooded one ducks behind the edge instead of crouching`() {
    val him = figure(NinjaStyle.Hooded, Shot.Full)
    him.wait(1f)
    val up = him.picture(264, 400).count { Color.alpha(it) > 200 }
    him.actor.play(Move.Crouch)
    him.wait(1.5f)

    assertTrue(him.picture(264, 400).count { Color.alpha(it) > 200 } < up * 0.6f)
  }

  @Test
  fun `his head never looks the same way twice`() {
    val him = figure(NinjaStyle.Spiky, Shot.Bust)
    val pictures = List(6) {
      him.wait(4f)
      him.picture(200, 219)
    }

    for ((a, b) in pictures.zipWithNext()) assertTrue(a.count { true } > 0 && (0 until 219).sumOf { y -> (0 until 200).count { x -> a.getPixel(x, y) != b.getPixel(x, y) } } > 2_000)
  }

  private fun Bitmap.differs(other: Bitmap, y: IntRange) = y.sumOf { row -> (0 until width).count { getPixel(it, row) != other.getPixel(it, row) } }

  @Test
  fun `in his low stance his head turns too, and the rest of him stays as it is drawn`() {
    val him = figure(NinjaStyle.Spiky, Shot.Full)
    him.isCalm = true // No breath.
    him.actor.play(Move.Crouch)
    him.wait(1f)
    val before = him.picture(660, 1_000)
    him.actor.isCalm = false
    him.wait(6f)
    val after = him.picture(660, 1_000)

    assertTrue("his head", before.differs(after, 250..460) > 3_000)
    assertEquals("his legs", 0, before.differs(after, 560..999))
  }

  /** For people who get dizzy when things move. */
  @Test
  fun `in calm mode only his eyes and his voice go on`() {
    for (style in NinjaStyle.entries) {
      val him = figure(style, Shot.Bust)
      him.isCalm = true
      him.wait(0.5f)
      val before = him.picture()
      him.wait(1f) // He does not blink before the second one is over.
      assertEquals("$style", 0, before.differs(him.picture(), 0..437))
      him.wait(0.3f, voice)
      assertTrue("$style", him.picture().count { isGreen(it) } > 60)
    }
  }

  @Test
  fun `a turn to one side is the mirror of the other, and looking ahead changes nothing`() {
    val out = FloatArray(2)
    val straight = HeadWarp(HeadWarp.Spiky, HeadTurn())
    for (x in listOf(210f, 277f, 340f)) for (y in listOf(40f, 126f, 200f)) {
      straight.place(x, y, out)
      assertEquals(x, out[0], 4f)
      assertEquals(y, out[1], 7f)
    }
    val left = FloatArray(2).also { HeadWarp(HeadWarp.Spiky, HeadTurn(aside = 0.4f)).place(277f, 126f, it) }
    val right = FloatArray(2).also { HeadWarp(HeadWarp.Spiky, HeadTurn(aside = -0.4f)).place(277f, 126f, it) }
    assertEquals(left[0] - 277, 277 - right[0], 0.01f)
    assertTrue("his left is on the right of the paper", left[0] > 290)
    val up = FloatArray(2).also { HeadWarp(HeadWarp.Spiky, HeadTurn(up = 0.2f)).place(277f, 126f, it) }
    assertTrue("up", up[1] < 126)
  }

  @Test
  fun `the drawing never folds over itself, however far he turns`() {
    for (shape in listOf(HeadWarp.Spiky, HeadWarp.Hooded)) for (aside in listOf(-0.46f, 0f, 0.46f)) for (up in listOf(-0.25f, 0.25f)) {
      val warp = HeadWarp(shape, HeadTurn(aside, up, 0.15f), 1f)
      val a = FloatArray(2)
      val b = FloatArray(2)
      for (y in -9..9) for (x in -9..8) {
        val px = shape.middleX + x * shape.wide / 10
        val py = shape.middleY + y * shape.high / 10
        warp.place(px, py, a)
        warp.place(px + shape.wide / 10, py, b)
        assertTrue("$aside $up at $x $y", b[0] > a[0])
      }
    }
  }

  /** For the eyes of a human. Only when somebody asks for it. */
  @Test
  fun album() {
    val folder = File(System.getenv("NINJA_ALBUM") ?: return)
    folder.mkdirs()
    fun NinjaFigure.save(name: String, wide: Int, high: Int) {
      val back = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
      back.eraseColor(0xFF1B2A31.toInt())
      android.graphics.Canvas(back).drawBitmap(picture(wide, high), 0f, 0f, null)
      File(folder, "$name.png").outputStream().use { back.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    for (style in NinjaStyle.entries) {
      figure(style, Shot.Bust, 5).run {
        for ((i, mood) in Mood.entries.withIndex()) {
          actor.mood = mood
          light = listOf(MaskLight.Green, MaskLight.Cyan, MaskLight.Gold)[i % 3].color!!
          wait(2.3f)
          if (i % 2 == 1) wait(0.5f, voice)
          save("${style}_bust_$i", 900, 986)
          if (i % 2 == 1) wait(0.5f)
        }
      }
      figure(style, Shot.Full, 9).run {
        for (move in Move.entries.minus(Move.Clip)) {
          actor.play(move)
          wait(if (move == Move.Throw) 0.3f else 1.6f)
          save("${style}_full_$move", 660, 1_000)
        }
      }
    }
  }
}
