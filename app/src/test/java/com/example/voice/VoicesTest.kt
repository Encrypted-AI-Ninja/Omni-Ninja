package com.example.voice

import android.app.Application
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.FakeCloud
import com.example.PhoneKeyStore
import com.example.avatar.CueTrack
import com.example.avatar.LipSync
import com.example.avatar.MouthCue
import com.example.avatar.MouthShape
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.SavedSwitch
import com.example.onPhone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoicesTest {
  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val google = FakeVoices()
  private val phone = FakePhoneVoice()
  private val players = mutableListOf<FakePlayer>()
  private val speaker = Speaker(context, LipSync(context)) { sound -> FakePlayer(sound).also { players += it } }
  private val voices = Voices(context, speaker, phone, GeminiVoice(context, google.http))

  @Test
  fun `at first everything is read by the phone itself, even with a key`() {
    saveKey()
    assertTrue(say("Hello there."))

    assertEquals(listOf("Hello there."), phone.read)
    assertEquals(0, google.requests.size)
    assertEquals(1, players.single().starts)
    assertEquals(1, players.single().stops)
  }

  @Test
  fun `a neural voice gets the words, the voice and the style, and Google keeps nothing`() {
    saveKey()
    voices.source.value = VoiceSource.Gemini
    Voices.profile(context, Talker.Cypher).value = "voice_cypher_studio"

    assertTrue(say("Hello there.", Talker.Cypher))

    val request = google.requests.single()
    assertEquals("https://generativelanguage.googleapis.com/v1beta/interactions", request.url.toString())
    assertEquals("AIza-test-key", request.header("x-goog-api-key"))
    val body = JSONObject(google.sent().substringAfterLast("\n"))
    assertEquals("gemini-3.8-flash-tts", body["model"])
    assertEquals(false, body["store"])
    assertEquals("voice_cypher_studio", body.getJSONObject("generation_config").getJSONArray("speech_config").getJSONObject(0)["voice"])
    val text = body.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(0)
    assertEquals("Hello there.", text["text"])
    assertEquals(Talker.Cypher.style, text.getJSONArray("annotations").getJSONObject(0)["style"])
    assertEquals(2_400, players.single().sound.samples.size)
    assertEquals(emptyList<String>(), phone.read)
  }

  @Test
  fun `the phone takes over when Google can't, may not, or should not know`() {
    voices.source.value = VoiceSource.Gemini
    say("No key.")
    saveKey()
    google.respond = { 429 to "{}" }
    say("Limit reached.")
    google.respond = { 200 to "<html>" }
    say("Nonsense.")
    assertEquals(2, google.requests.size)

    SavedSwitch.privacy(context).isOn = true
    say("My SSN is 123-45-6789.")
    SavedSwitch.offlineMode(context).isOn = true
    say("Offline.")

    assertEquals(2, google.requests.size)
    assertEquals(listOf("No key.", "Limit reached.", "Nonsense.", "My SSN is 123-45-6789.", "Offline."), phone.read)
  }

  @Test
  fun `long texts are read sentence by sentence, without what is only for the eyes`() {
    val parts = Voices.split("**Good news!** 🎉 The claim is open.\n\n- Call them.\n- See https://example.com/a?b=c\n" + "word ".repeat(200))

    assertTrue(parts.toString(), parts.first().startsWith("Good news!"))
    assertTrue(parts.all { it.length <= 281 })
    for (noise in listOf("*", "🎉", "http")) assertFalse(noise, parts.any { noise in it })
    assertEquals(200, parts.sumOf { part -> Regex("word").findAll(part).count() })
    assertEquals(emptyList<String>(), Voices.split(" \n ** 🎉"))
  }

  @Test
  fun `the mouth moves while he speaks, and is still before and after`() {
    assertNull(speaker.mouth())
    val lips = CueTrack(listOf(MouthCue(0, MouthShape.D)))
    onPhone {
      val playing = async(start = CoroutineStart.UNDISPATCHED) { speaker.play(Sound(ShortArray(24_000), 24_000), lips) }
      withTimeout(5_000) { while (speaker.mouth() == null) delay(5) }
      assertTrue(speaker.isSpeaking.value)
      players.single().position = 500.0
      assertTrue(speaker.mouth()!!.sum() > 0.5f)
      players.single().position = 1_000.0
      playing.await()
    }
    assertNull(speaker.mouth())
    assertFalse(speaker.isSpeaking.value)
  }

  @Test
  fun `a new sentence cuts off the old one, and stop cuts off everything`() {
    onPhone {
      val first = launch { speaker.play(Sound(ShortArray(240_000), 24_000)) }
      withTimeout(5_000) { while (players.size < 1 || players[0].starts == 0) delay(5) }
      players[0].isEndless = true
      val second = launch { speaker.play(Sound(ShortArray(240_000), 24_000)) }
      withTimeout(5_000) { while (players.size < 2 || players[1].starts == 0) delay(5) }
      assertEquals(1, players[0].stops)
      first.join()

      voices.stop()
      second.join()
      assertEquals(1, players[1].stops)
      assertNull(speaker.mouth())
    }
  }

  @Test
  fun `a sound file can be read and written`() {
    val sound = Sound(ShortArray(100) { (it * 300 - 15_000).toShort() }, 24_000)

    val again = Sound.ofWav(sound.toWav())!!

    assertEquals(24_000, again.rate)
    assertTrue(sound.samples.contentEquals(again.samples))
    assertNull(Sound.ofWav("RIFF nonsense".toByteArray()))
    assertNotNull(Sound.ofWav(sound.toWav().copyOf(120)))
  }

  /** Or else Android runs out of sounds after a while. */
  @Test
  fun `a voice that is stopped in the moment it is opened never sounds, and is closed again`() {
    val isOpening = CountDownLatch(1)
    val mayGoOn = CountDownLatch(1)
    val late = FakePlayer(Sound(ShortArray(240_000), 24_000))
    val speaker = Speaker(context, LipSync(context)) {
      isOpening.countDown()
      mayGoOn.await(5, TimeUnit.SECONDS)
      late
    }
    onPhone {
      val talk = launch { speaker.play(late.sound) }
      withTimeout(5_000) { while (isOpening.count > 0) delay(5) }
      speaker.stop()
      mayGoOn.countDown()
      talk.join()
      withTimeout(5_000) { while (late.stops == 0) delay(5) }
    }

    assertEquals(0, late.starts)
    assertEquals(1, late.stops)
    assertFalse(speaker.isSpeaking.value)
  }

  private fun say(words: String, by: Talker = Talker.Ninja) = onPhone { voices.say(words, by) }

  private fun saveKey() = assertNull(runBlocking { BrainKey(context, Brain.Gemini).save("AIza-test-key") })
}

/** Plays nothing, and is done at once unless the test holds it. */
class FakePlayer(val sound: Sound, private val onStart: (FakePlayer) -> Unit = {}) : Speaker.Player {
  var starts = 0
  var stops = 0
  var isEndless = false
  override var position = if (holds || sound.length == 1_000L || sound.length == 10_000L) 0.0 else sound.length.toDouble()

  override fun start() {
    starts++
    onStart(this)
  }

  override fun stop() {
    stops++
  }

  companion object {
    /** True while new sounds should go on until they are stopped. */
    var holds = false
  }
}

class FakePhoneVoice : Voice {
  val read = mutableListOf<String>()
  var sound: Sound? = Sound(ShortArray(1_200), 24_000)

  override suspend fun read(words: String, tone: Tone): Sound? {
    read += words
    return sound
  }
}

class FakeVoices : FakeCloud(voiceAnswer(Sound(ShortArray(2_400), 24_000).toWav())) {
  val http = GeminiVoice.client.faked()
}

fun voiceAnswer(wav: ByteArray) =
  """{"steps":[{"type":"user_input"},{"type":"model_output","content":[{"type":"audio","mime_type":"audio/wav","data":"${Base64.encodeToString(wav, Base64.NO_WRAP)}"}]}]}"""
