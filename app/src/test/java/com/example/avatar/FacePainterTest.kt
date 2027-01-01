package com.example.avatar

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FacePainterTest {
  private val painter = FacePainter()
  private val green = MaskLight.Green.color!!

  private fun lights(mouth: MouthLook, color: Int = green, seconds: Float = 0f) =
    Bitmap.createBitmap(FacePainter.LIGHTS_X, FacePainter.LIGHTS_Y, Bitmap.Config.ARGB_8888).also { painter.paintLights(it, mouth, color, seconds) }

  private fun face(eyes: EyeLook) = Bitmap.createBitmap(FacePainter.SIZE, FacePainter.SIZE, Bitmap.Config.ARGB_8888).also { painter.paint(it, eyes) }

  private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

  /** How many dots shine brightly. */
  private fun Bitmap.brightness() = pixels().count { Color.alpha(it) > 200 }

  private fun Bitmap.at(x: Float, y: Float) = getPixel(((x / FacePainter.WIDE + 0.5f) * width).toInt(), ((1 - (y - FacePainter.LOW) / FacePainter.HIGH) * height).toInt())

  @Test
  fun `each of the fifteen mouth shapes lights up other lamps`() {
    val pictures = Viseme.entries.associateWith { viseme -> lights(MouthLook.of(FloatArray(Viseme.entries.size).also { it[viseme.ordinal] = 1f }, 0f, 0f)).pixels().toList() }

    assertEquals(15, pictures.size)
    for (a in Viseme.entries) for (b in Viseme.entries) if (a < b) assertFalse("$a looks like $b", pictures[a] == pictures[b])
  }

  @Test
  fun `shut lips are a line, and a shout is a big ring`() {
    val shut = painter.lightAt(0f, 0f, MouthLook.OF.getValue(Viseme.PP), 0f)
    val shout = MouthLook.OF.getValue(Viseme.aa)

    assertEquals(1f, shut)
    assertTrue("the middle of a wide open mouth is dark", painter.lightAt(0f, 0f, shout, 0f) < 0.3f)
    assertTrue((-16..14).any { painter.lightAt(0f, it.toFloat(), shout, 0f) == 1f })
    assertTrue(lights(shout).brightness() > lights(MouthLook.OF.getValue(Viseme.PP)).brightness() * 2)
  }

  @Test
  fun `a wave runs out to both sides only while he speaks`() {
    val at = { mouth: MouthLook -> (36..40).maxOf { maxOf(painter.lightAt(it.toFloat(), 0f, mouth, 1f), painter.lightAt(-it.toFloat(), 0f, mouth, 1f)) } }

    assertEquals(0f, at(MouthLook(open = 0.4f)))
    assertTrue(at(MouthLook(open = 0.4f, loud = 1f)) > 0.05f)
  }

  @Test
  fun `the lights have the color that was chosen`() {
    for (light in listOf(MaskLight.Green, MaskLight.Cyan, MaskLight.Gold)) {
      val color = light.color!!
      val brightest = lights(MouthLook.OF.getValue(Viseme.aa), color).pixels().filter { Color.alpha(it) == 255 }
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

  @Test
  fun `a shut eye hides the pupil, and a glance moves it`() {
    val pupil = face(EyeLook()).at(33f, 1642.5f)
    val shut = face(EyeLook(blinkLeft = 1f)).at(33f, 1642.5f)
    val aside = face(EyeLook(gazeX = 0.3f)).at(33f, 1642.5f)

    assertTrue("the pupil is dark", Color.luminance(pupil) < 0.05f)
    assertTrue("skin", Color.red(shut) > 200)
    assertFalse(pupil == aside)
    assertTrue("the other eye stays open", Color.luminance(face(EyeLook(blinkLeft = 1f)).at(-33f, 1642.5f)) < 0.05f)
  }

  @Test
  fun `the mask never comes off`() {
    for (eyes in listOf(EyeLook(), EyeLook(1f, 1f), EyeLook(wide = 1f, browUp = 1f), EyeLook(squint = 1f, browDown = 1f))) {
      val picture = face(eyes)
      for (y in 1530..1600 step 10) for (x in -50..50 step 10) assertTrue("skin at $x $y", Color.luminance(picture.at(x.toFloat(), y.toFloat())) < 0.08f)
    }
  }
}
