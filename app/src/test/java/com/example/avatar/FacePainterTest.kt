package com.example.avatar

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Places in the face are those of the picture: 640 in each direction. What is on the left there is on his right. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FacePainterTest {
  private val painter = FacePainter(FacePictures.from(ApplicationProvider.getApplicationContext<android.content.Context>().assets))
  private val green = MaskLight.Green.color!!

  private fun lights(mouth: MouthLook, color: Int = green, seconds: Float = 0f) =
    Bitmap.createBitmap(FacePainter.LIGHTS_X, FacePainter.LIGHTS_Y, Bitmap.Config.ARGB_8888).also { painter.paintLights(it, mouth, color, seconds) }

  private fun face(eyes: EyeLook, color: Int = green) = Bitmap.createBitmap(FacePainter.SIZE, FacePainter.SIZE, Bitmap.Config.ARGB_8888).also { painter.paint(it, eyes, color) }

  private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

  /** How many dots shine brightly. */
  private fun Bitmap.brightness() = pixels().count { Color.alpha(it) > 200 }

  @Test
  fun `each of the fifteen mouth shapes lights up other lamps`() {
    val pictures = Viseme.entries.associateWith { viseme -> lights(MouthLook.of(FloatArray(Viseme.entries.size).also { it[viseme.ordinal] = 1f }, 0f, 0f)).pixels().toList() }

    assertEquals(15, pictures.size)
    for (a in Viseme.entries) for (b in Viseme.entries) if (a < b) assertFalse("$a looks like $b", pictures[a] == pictures[b])
  }

  @Test
  fun `shut lips are a line, and a shout is a big ring`() {
    val shut = MouthLook.OF.getValue(Viseme.PP)
    val shout = MouthLook.OF.getValue(Viseme.aa)

    assertEquals(1f, painter.lightAt(0f, 0f, shut, 0f))
    assertEquals(0f, painter.lightAt(0f, 30f, shut, 0f))
    assertTrue("the middle of a wide open mouth is dark", painter.lightAt(0f, 0f, shout, 0f) < 0.3f)
    assertTrue((-90..90).any { painter.lightAt(0f, it.toFloat(), shout, 0f) == 1f })
    assertTrue(lights(shout).brightness() > lights(shut).brightness() * 2)
  }

  @Test
  fun `a silent smile is the broad grin of his model sheet`() {
    val grin = MouthLook(smile = 0.8f)

    assertEquals("the corners are high", 1f, (40..70).maxOf { painter.lightAt(160f, it.toFloat(), grin, 0f) })
    assertEquals(0f, painter.lightAt(0f, 40f, grin, 0f))
    assertEquals("full of light in the middle", 1f, painter.lightAt(0f, -25f, grin, 0f))
    assertTrue("down at the corners when he is not amused", painter.lightAt(95f, -40f, MouthLook(smile = -0.8f), 0f) > 0f)
  }

  @Test
  fun `a smirk goes up on one side only`() {
    val smirk = MouthLook(smirk = 1f)
    val height = { x: Float -> (-90..90).filter { painter.lightAt(x, it.toFloat(), smirk, 0f) > 0f }.average() }

    assertTrue(height(100f) > height(-100f) + 20)
  }

  @Test
  fun `a wave runs out to both sides only while he speaks`() {
    val at = { mouth: MouthLook -> (180..200).maxOf { maxOf(painter.lightAt(it.toFloat(), 0f, mouth, 1f), painter.lightAt(-it.toFloat(), 0f, mouth, 1f)) } }

    assertEquals(0f, at(MouthLook(open = 0.4f)))
    assertTrue(at(MouthLook(open = 0.4f, loud = 1f)) > 0.05f)
  }

  @Test
  fun `code rains down the mask, and falls on`() {
    val quiet = lights(MouthLook(code = 0.8f), seconds = 1f)
    val later = lights(MouthLook(code = 0.8f), seconds = 1.5f)

    assertFalse("nothing falls", quiet.pixels().toList() == later.pixels().toList())
    assertTrue(quiet.pixels().count { Color.alpha(it) > 40 } > lights(MouthLook(), seconds = 1f).pixels().count { Color.alpha(it) > 40 } * 2)
  }

  @Test
  fun `the code never leaves the mask`() {
    for (second in 0..20) {
      val picture = lights(MouthLook(code = 1f), seconds = second * 0.7f)
      // The two lower corners of the picture are beside his chin, and the upper edge is skin.
      for (x in listOf(3, 20, 40, 470, 490, 508)) for (y in listOf(340, 360, 388)) assertEquals("code at $x $y", 0, Color.alpha(picture.getPixel(x, y)))
      for (x in listOf(100, 130, 380)) assertEquals("code at $x", 0, Color.alpha(picture.getPixel(x, 40)))
    }
  }

  @Test
  fun `his eyes have the color of the mask`() {
    for (light in listOf(MaskLight.Green, MaskLight.Cyan, MaskLight.Gold)) {
      val color = light.color!!
      val wanted = FloatArray(3).also { Color.colorToHSV(color, it) }[0]
      for (glow in listOf(0f, 0.5f)) {
        val picture = face(EyeLook(glow = glow), color)
        for ((x, y) in listOf(145 to 144, 452 to 140)) {
          val hsv = FloatArray(3).also { Color.colorToHSV(picture.getPixel(x, y), it) }
          assertEquals("$light at $x", wanted, hsv[0], 12f)
          assertTrue("$light is pale", hsv[1] > 0.45f)
        }
      }
    }
  }

  @Test
  fun `the lights have the color that was chosen`() {
    for (light in listOf(MaskLight.Green, MaskLight.Cyan, MaskLight.Gold)) {
      val color = light.color!!
      val brightest = lights(MouthLook.OF.getValue(Viseme.aa), color).pixels().filter { Color.alpha(it) == 255 && Color.luminance(it) < 0.95f }
      assertTrue(brightest.isNotEmpty())
      val hsv = FloatArray(3)
      val wanted = FloatArray(3).also { Color.colorToHSV(color, it) }[0]
      for (pixel in brightest) Color.colorToHSV(pixel, hsv).also { assertEquals("$light", wanted, hsv[0], 6f) }
    }
  }

  @Test
  fun `the color follows who speaks, unless the user has chosen one`() {
    assertEquals(MaskLight.Cyan.color, MaskLight.Auto.or(MaskLight.Cyan))
    assertEquals(MaskLight.Gold.color, MaskLight.Gold.or(MaskLight.Cyan))
    assertEquals(MaskLight.entries.toList(), generateSequence(MaskLight.Auto) { it.next }.take(4).toList())
  }

  private fun isSkin(color: Int) = Color.red(color) > 120 && Color.red(color) > Color.green(color) && Color.green(color) > Color.blue(color)

  @Test
  fun `a shut eye is skin with a line, and the other one stays open`() {
    val wink = face(EyeLook(blinkLeft = 1f))

    assertFalse("open", isSkin(face(EyeLook()).getPixel(468, 140)))
    assertTrue("his left eye is shut", isSkin(wink.getPixel(468, 135)))
    assertFalse("his right eye is open", isSkin(wink.getPixel(163, 145)))
    assertTrue("the lashes lie below", (165..182).any { Color.luminance(wink.getPixel(468, it)) < 0.05f })
  }

  @Test
  fun `a glance moves the iris`() {
    // Left in the picture is to his right.
    assertFalse(face(EyeLook(gazeX = 0.3f)).getPixel(135, 145) == face(EyeLook()).getPixel(135, 145))
    assertFalse(face(EyeLook(gazeX = -0.3f)).getPixel(195, 145) == face(EyeLook()).getPixel(195, 145))
  }

  @Test
  fun `his brows say what he feels`() {
    /** Where the brow is, at its end beside his nose. */
    fun brow(eyes: EyeLook) = face(eyes).let { picture -> (70..150).first { Color.luminance(picture.getPixel(235, it)) < 0.03f } }

    assertTrue("up", brow(EyeLook(browUp = 1f)) < brow(EyeLook()) - 8)
    assertTrue("down", brow(EyeLook(browDown = 1f)) > brow(EyeLook()))
    assertTrue("worried", brow(EyeLook(browInner = 1f)) < brow(EyeLook()) - 8)
  }

  @Test
  fun `the mask never comes off`() {
    for (eyes in listOf(EyeLook(), EyeLook(1f, 1f), EyeLook(wide = 1f, browUp = 1f), EyeLook(squint = 1f, browDown = 1f))) {
      val picture = face(eyes)
      for (y in 280..590 step 10) for (x in 240..400 step 10) assertFalse("skin at $x $y", isSkin(picture.getPixel(x, y)))
    }
  }

  @Test
  fun `nothing of his face runs over its edge`() {
    val picture = face(EyeLook(wide = 1f, browUp = 1f, browInner = 1f, glow = 1f))

    for ((x, y) in listOf(5 to 5, 5 to 100, 300 to 20, 620 to 60, 635 to 635, 10 to 600, 60 to 560, 590 to 560)) assertEquals("at $x $y", 0, Color.alpha(picture.getPixel(x, y)))
  }
}
