package com.example.voice

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.example.onPhone
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [VoiceEngine::class])
class PhoneVoiceTest {
  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val voice = PhoneVoice(context)

  /** Android first lists all voices of the phone, which can be hundreds. The whole app stood still for as long. */
  @Test
  fun `the app does not wait for the phone's voices`() {
    val sound = onPhone { voice.read("Hello.", Tone(0.8f, 1.1f)) }!!

    assertEquals(480, sound.samples.size)
    assertEquals(Locale.US, VoiceEngine.language)
    assertNotEquals("the app stood still", Looper.getMainLooper().thread, VoiceEngine.askedFrom)
    assertEquals(0.8f to 1.1f, VoiceEngine.tone)
  }

  @Test
  fun `nothing of what was said stays on the phone`() {
    onPhone { voice.read("My claim number is 12-345-678.", Tone()) }

    assertTrue(VoiceEngine.file!!.name.endsWith(".wav"))
    assertEquals(emptyList<String>(), context.cacheDir.walk().filter { it.isFile && it.extension == "wav" }.map { it.name }.toList())
  }

  @Test
  fun `a phone without a voice, or one that gives up, says so with silence`() {
    VoiceEngine.works = false
    assertNull(onPhone { voice.read("Hello.", Tone()) })
    VoiceEngine.works = true
  }

  /** The Play Store updates it every few weeks, and the keyboard runs for days. */
  @Test
  fun `when the speech service was replaced, the next word comes from the new one`() {
    onPhone { voice.read("Hello.", Tone()) }
    val before = VoiceEngine.made
    VoiceEngine.isGone = true

    assertNotNull(onPhone { voice.read("Hello again.", Tone()) })
    assertEquals(before + 1, VoiceEngine.made)
  }
}

/** Android's voice, as far as this app uses it. */
@Implements(TextToSpeech::class)
class VoiceEngine : ShadowTextToSpeech() {
  private var listener: TextToSpeech.OnInitListener? = null

  @Implementation
  override fun __constructor__(context: android.content.Context?, listener: TextToSpeech.OnInitListener?, engine: String?, packageName: String?, fallback: Boolean) {
    super.__constructor__(context, listener, engine, packageName, fallback)
    made++
    isGone = false
    android.os.Handler(Looper.getMainLooper()).post { listener?.onInit(TextToSpeech.SUCCESS) }
  }

  @Implementation
  override fun setLanguage(language: Locale): Int {
    askedFrom = Thread.currentThread()
    VoiceEngine.language = language
    return TextToSpeech.SUCCESS
  }

  @Implementation
  fun setPitch(pitch: Float): Int {
    tone = pitch to tone.second
    return TextToSpeech.SUCCESS
  }

  @Implementation
  fun setSpeechRate(speed: Float): Int {
    tone = tone.first to speed
    return TextToSpeech.SUCCESS
  }

  @Implementation
  override fun synthesizeToFile(text: CharSequence?, params: Bundle?, file: File?, id: String?): Int {
    if (isGone) return TextToSpeech.ERROR
    VoiceEngine.file = file
    if (works) file!!.writeBytes(Sound(ShortArray(480), 24_000).toWav())
    utteranceProgressListener.run { if (works) onDone(id) else @Suppress("DEPRECATION") onError(id) }
    return TextToSpeech.SUCCESS
  }

  companion object {
    var works = true
    var isGone = false
    var made = 0
    var language: Locale? = null
    var tone = 1f to 1f
    var file: File? = null

    @Volatile var askedFrom: Thread? = null
  }
}
