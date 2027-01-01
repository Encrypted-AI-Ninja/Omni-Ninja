package com.example.ime

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyLookTest {

  @Test
  fun `on Ninja Glass, white letters shine green and colored ones in their own color`() {
    assertEquals(KeyboardTheme.NinjaGlass.accent, lightOf(LetterColor.White))
    assertEquals(KeyboardTheme.NinjaGlass.accent, lightOf(LetterColor.OfTheme))
    assertEquals(LetterColor.Red.color, lightOf(LetterColor.Red))
    assertEquals(LetterColor.Yellow.color, lightOf(LetterColor.Yellow))
  }

  @Test
  fun `the letters of the other themes give off no light`() {
    for (theme in KeyboardTheme.entries - KeyboardTheme.NinjaGlass) {
      val look = KeyLook(KeyboardSettings(theme = theme), isHidden = false)
      assertNull(theme.label, look.glow(look.letters))
    }
  }

  private fun lightOf(color: LetterColor): Color? {
    val look = KeyLook(KeyboardSettings(theme = KeyboardTheme.NinjaGlass, letterColor = color), isHidden = false)
    return look.glow(look.letters)?.copy(alpha = 1f)
  }
}
