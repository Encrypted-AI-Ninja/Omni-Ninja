package com.example.ime

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeyboardSettingsTest {

  private val context = ApplicationProvider.getApplicationContext<Application>()

  private val changed =
    KeyboardSettings(
      theme = KeyboardTheme.CyberNeon,
      letterColor = LetterColor.Green,
      solidity = 40,
      height = 410,
      tallIn = setOf(Browser.Chrome),
      autoCapitals = false,
      autoCorrect = true,
      doubleSpacePeriod = true,
      suggestions = false,
      swipePurge = false,
      bottomOffsetDp = 70,
      font = KeyFont.Rajdhani,
      keyTextSize = 130,
      panelTextSize = 160,
      haptics = Haptics.HeavyForgeThud,
      keySounds = false,
      steelSounds = false,
      cueSounds = false,
      volume = 90,
      keepsClips = false,
      voiceLines = false,
      comms = setOf(Comm.Mail, Comm.Texts),
      commColors = mapOf(Comm.Mail to LetterColor.Pink),
      commSolidity = 40,
      ownStrip = listOf(Tool.Camera, Tool.Undo),
    )

  @Test
  fun `every setting survives a restart`() {
    SavedKeyboardSettings(context).change { changed }

    assertEquals(changed, SavedKeyboardSettings(context).now)
  }

  @Test
  fun `a fresh keyboard has the normal settings, and reset brings them back`() {
    val settings = SavedKeyboardSettings(context)
    assertEquals(KeyboardSettings(), settings.now)

    settings.change { changed }
    settings.change { KeyboardSettings() }

    assertEquals(KeyboardSettings(), settings.now)
  }

  @Test
  fun `the open keyboard hears about a change made in the app`() = runTest(UnconfinedTestDispatcher()) {
    val heard = mutableListOf<KeyboardSettings>()
    backgroundScope.launch { SavedKeyboardSettings(context).changes.toList(heard) }

    SavedKeyboardSettings(context).change { it.copy(height = 400) }

    assertEquals(listOf(350, 400), heard.map { it.height })
  }

  /** What an older or newer version of the app may have left behind. */
  @Test
  fun `settings that make no sense are replaced by the normal ones`() {
    context.getSharedPreferences("keyboard", Context.MODE_PRIVATE).edit {
      putString("theme", "Lava")
      putString("letterColor", "")
      putStringSet("tallIn", setOf("Brave", "Netscape"))
      putInt("height", 20_000)
      putInt("solidity", -5)
      putInt("bottomOffsetDp", -40)
      putInt("keyTextSize", 900)
      putString("font", "Comic")
    }

    val settings = SavedKeyboardSettings(context).now

    assertEquals(KeyboardTheme.NinjaGlass, settings.theme)
    assertEquals(LetterColor.OfTheme, settings.letterColor)
    assertEquals(setOf(Browser.Brave), settings.tallIn)
    assertEquals(450, settings.height)
    assertEquals(10, settings.solidity)
    assertEquals(0, settings.bottomOffsetDp)
    assertEquals(150, settings.keyTextSize)
    assertEquals(KeyFont.OfTheme, settings.font)
  }

  @Test
  fun `the last row never sinks under Android's bar, and the keyboard never fills the screen`() {
    for (offset in listOf(-500, -1, 0, 1, 80, 5_000)) for (screen in listOf(320, 480, 891, 1_200)) for (app in listOf("com.brave.browser", "com.example.notes")) {
      val settings = KeyboardSettings(height = 450, bottomOffsetDp = offset)
      val lift = settings.liftOn(screen, app)

      assertTrue("$offset on $screen sinks", lift >= 0)
      assertTrue("$offset on $screen covers the text", settings.heightOn(screen, app) + lift <= screen * 0.75)
    }
    assertEquals(80, KeyboardSettings(bottomOffsetDp = 80).liftOn(891, "com.example.notes"))
  }

  @Test
  fun `who had switched the vibration off gets no haptics`() {
    context.getSharedPreferences("keyboard", Context.MODE_PRIVATE).edit { putBoolean("vibration", false) }

    assertEquals(Haptics.SilentStealth, SavedKeyboardSettings(context).now.haptics)
  }

  @Test
  fun `in browsers the keyboard may be as tall as it gets`() {
    assertEquals(450, KeyboardSettings().heightIn("com.brave.browser"))
  }

  @Test
  fun `the keyboard is tall only in the chosen browsers`() {
    val settings = KeyboardSettings(tallIn = setOf(Browser.Brave))

    assertTrue(settings.heightIn("com.brave.browser") > settings.height)
    assertEquals(settings.height, settings.heightIn("org.mozilla.firefox"))
    assertEquals(settings.height, settings.heightIn("com.example.notes"))
  }

  @Test
  fun `letters can be read on every theme, whatever color is chosen for them`() {
    for (theme in KeyboardTheme.entries) for (color in LetterColor.entries) {
      val letters = KeyboardSettings(theme = theme, letterColor = color).letters
      val key = theme.key.compositeOver(theme.bottom)

      assertTrue("$color letters on $theme", contrast(letters, key) >= 3f)
    }
  }

  @Test
  fun `the icons can be made out on every theme`() {
    for (theme in KeyboardTheme.entries) {
      val settings = KeyboardSettings(theme = theme)

      assertTrue("icons on $theme", contrast(settings.icons, theme.bottom) >= 3f)
    }
    assertEquals(KeyboardTheme.CyberNeon.accent, KeyboardSettings(theme = KeyboardTheme.CyberNeon).icons)
  }

  @Test
  fun `each of the three buttons has its own color, unless nobody could see it`() {
    val settings = KeyboardSettings(commColors = mapOf(Comm.Texts to LetterColor.Red, Comm.Mail to LetterColor.White))

    assertEquals(LetterColor.Red.color, settings.colorOf(Comm.Texts))
    assertEquals(settings.icons, settings.colorOf(Comm.Phone))
    val light = settings.copy(theme = KeyboardTheme.GhostLight)
    assertEquals("white on white", light.icons, light.colorOf(Comm.Mail))
  }

  @Test
  fun `a chosen letter color is used where it can be read`() {
    assertEquals(LetterColor.Pink.color, KeyboardSettings(letterColor = LetterColor.Pink).letters)
  }

  private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
  }
}
