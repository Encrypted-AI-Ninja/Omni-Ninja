package com.example.ime

import android.app.Application
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.data.Kennel
import com.example.data.Quiet
import com.example.data.SavedSwitch
import java.io.DataInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowVibrator
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class KeyFeelTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val feel = KeyFeel(app)
  private val vibrator =
    if (android.os.Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java).defaultVibrator else app.getSystemService(android.os.Vibrator::class.java)

  @After
  fun close() {
    feel.close()
    Quiet.isListening.value = false
  }

  private fun wasHeard(sound: Int) = feel.pool?.let { shadowOf(it).wasResourcePlayed(sound) } ?: false

  private fun isVibrating() = shadowOf(vibrator).run { isVibrating.also { vibrator.cancel() } }

  @Test
  fun `letters click, enter is a hammer, and the star flies`() {
    feel.feel(Touch.Letter, KeyboardSettings())
    feel.feel(Touch.Enter, KeyboardSettings())
    feel.feel(Touch.Star, KeyboardSettings())

    assertTrue(wasHeard(R.raw.key_tick_1) && wasHeard(R.raw.key_enter) && wasHeard(R.raw.cue_star))
    assertFalse(wasHeard(R.raw.key_space))
  }

  @Test
  fun `each kind of sound has its own switch`() {
    val settings = KeyboardSettings(keySounds = false, cueSounds = false)
    for (touch in Touch.entries) feel.feel(touch, settings)

    assertTrue(wasHeard(R.raw.key_space) && wasHeard(R.raw.key_enter))
    assertFalse(wasHeard(R.raw.key_tick_1) || wasHeard(R.raw.key_erase) || wasHeard(R.raw.cue_star) || wasHeard(R.raw.cue_boom))
  }

  @Test
  fun `nothing sounds and nothing moves while the ninja is muted, caged, or a microphone listens`() {
    val reasons =
      listOf<(Boolean) -> Unit>({ SavedSwitch.ninjaMuted(app).isOn = it }, { Kennel(app).isCaged = it }, { Quiet.isListening.value = it })
    for (reason in reasons) {
      reason(true)
      for (touch in Touch.entries) feel.feel(touch, KeyboardSettings())
      assertFalse(isVibrating())
      reason(false)
    }

    assertFalse(wasHeard(R.raw.key_tick_1) || wasHeard(R.raw.key_enter) || wasHeard(R.raw.cue_boom))
  }

  @Test
  fun `silent stealth does not move, the others do`() {
    for (profile in Haptics.entries) {
      feel.feel(Touch.Letter, KeyboardSettings(haptics = profile))
      assertEquals(profile.label, profile != Haptics.SilentStealth, isVibrating())
    }
  }

  @Test
  @Config(sdk = [36])
  fun `a heavy thud feels different from a crisp click`() {
    fun of(profile: Haptics): Any {
      feel.feel(Touch.Enter, KeyboardSettings(haptics = profile))
      return ReflectionHelpers.getStaticField<List<Any>>(ShadowVibrator::class.java, "vibrationEffectSegments").toString().also { vibrator.cancel() }
    }

    assertTrue(of(Haptics.CrispMechanical) != of(Haptics.HeavyForgeThud))
  }

  @Test
  fun `the sounds are uncompressed, with 24,000 values in a second`() {
    for (sound in listOf(R.raw.key_tick_1, R.raw.key_tick_2, R.raw.key_tick_3, R.raw.key_erase, R.raw.key_space, R.raw.key_enter, R.raw.cue_star, R.raw.cue_fuse, R.raw.cue_boom)) {
      val header = ByteArray(44)
      DataInputStream(app.resources.openRawResource(sound)).use { it.readFully(header) }
      assertEquals("RIFF", String(header, 0, 4))
      assertEquals("PCM", 1, header[20].toInt())
      assertEquals(24_000, (header[24].toInt() and 255) or ((header[25].toInt() and 255) shl 8))
    }
  }
}
