package com.example.voice

import android.app.Application
import android.media.AudioManager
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
import org.robolectric.Shadows.shadowOf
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

  // --- Long texts and conversations ---

  @Test
  fun `a conversation is read line by line, each with the voice of the one who says it`() {
    val lines = listOf(Line(Talker.Cypher, "Good morning."), Line(Talker.Sugartaint, "Is it? Look at this letter. " + "It goes on and on. ".repeat(20)), Line(Talker.Cypher, "Oh."))
    val begun = mutableListOf<Int>()

    assertTrue(onPhone { voices.say(lines) { begun += it } })

    assertEquals("each line is announced once", listOf(0, 1, 2), begun)
    assertEquals(listOf(Talker.Cypher.tone, Talker.Sugartaint.tone, Talker.Cypher.tone), phone.tones.fold(emptyList<Tone>()) { all, tone -> if (all.lastOrNull() == tone) all else all + tone })
    assertEquals(lines.sumOf { Voices.split(it.words).size }, players.size)
    assertFalse(voices.isBusy)
  }

  @Test
  fun `a text of a hundred thousand letters is read to its end`() {
    val page = "This is sentence number %d of a very long letter. "
    val words = (1..2_000).joinToString("") { page.format(it) }
    assertTrue(words.length > 100_000)

    assertTrue(say(words, Talker.Reader))

    assertEquals(words.trim(), phone.read.joinToString(" "))
    assertTrue(phone.read.all { it.length <= 281 })
  }

  @Test
  fun `a voice that gives up in the middle does not pass for one that is done`() {
    phone.givesUpAfter = 1

    assertFalse(say("One short sentence, and then quite a bit more of it. " + "And another sentence that is a bit longer than the first. ".repeat(8)))

    assertEquals(1, players.size)
  }

  @Test
  fun `once Google says no, the phone reads the rest, so that the voice does not change back and forth`() {
    saveKey()
    voices.source.value = VoiceSource.Gemini
    var calls = 0
    google.respond = { if (++calls == 2) 429 to "{}" else 200 to voiceAnswer(Sound(ShortArray(2_400), 24_000).toWav()) }
    val words = "And another sentence that is a bit longer than the first one was. ".repeat(20)

    assertTrue(say(words, Talker.Reader))

    assertEquals(2, google.requests.size)
    assertEquals(Voices.split(words).drop(1), phone.read)
    say("A new text gets a new chance.")
    assertEquals(3, google.requests.size)
  }

  @Test
  fun `stop cuts off a long text in the middle of a word, and nothing more of it is heard`() {
    FakePlayer.holds = true
    try {
      onPhone {
        val reading = launch(start = CoroutineStart.UNDISPATCHED) { voices.say("And another sentence that is a bit longer than the first. ".repeat(50), Talker.Reader) }
        withTimeout(5_000) { while (players.isEmpty() || players[0].starts == 0) delay(5) }
        assertTrue(voices.isBusy)

        voices.stop()
        delay(1)

        assertEquals(1, players.single().stops)
        assertFalse(voices.isBusy)
        reading.join()
      }
    } finally {
      FakePlayer.holds = false
    }
    assertEquals(1, players.size)
  }

  /** A phone call, for example. */
  @Test
  fun `another app that needs the sound ends the reading`() {
    FakePlayer.holds = true
    try {
      onPhone {
        val reading = launch(start = CoroutineStart.UNDISPATCHED) { voices.say("And another sentence that is a bit longer than the first. ".repeat(50), Talker.Reader) }
        withTimeout(5_000) { while (players.isEmpty() || players[0].starts == 0) delay(5) }

        shadowOf(context.getSystemService(AudioManager::class.java)).lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        withTimeout(5_000) { reading.join() }
      }
    } finally {
      FakePlayer.holds = false
    }
    assertEquals(1, players.single().stops)
    assertFalse(voices.isBusy)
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

  /** Whoever is on the other end would hear it. */
  @Test
  fun `during a phone call nothing is said`() {
    shadowOf(context.getSystemService(AudioManager::class.java)).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
    say("Your results are here. Please call the clinic.")

    assertEquals(0, players.sumOf { it.starts })
    assertEquals("the sound was left open", players.size, players.sumOf { it.stops })
    assertFalse(speaker.isSpeaking.value)
  }

  /** Some speech services hand over an empty file for words that they don't know. Android's sound can't play that. */
  @Test
  fun `an empty sound is skipped, and a broken one is only silence`() {
    assertTrue(onPhone { speaker.play(Sound(ShortArray(0), 24_000)) })
    assertEquals(0, players.size)

    val broken = Speaker(context, LipSync(context)) { FakePlayer(it) { throw IllegalStateException("no sound server") } }
    assertFalse(onPhone { broken.play(Sound(ShortArray(480), 24_000)) })
    assertFalse(broken.isSpeaking.value)
  }

  @Test
  fun `words that stay here are never sent to Google`() {
    saveKey()
    voices.source.value = VoiceSource.Gemini

    assertTrue(onPhone { voices.say("Uncle Bob says: call me back.", Talker.Reader, staysHere = true) })

    assertEquals(0, google.requests.size)
    assertEquals(listOf("Uncle Bob says: call me back."), phone.read)
  }

  /** Piece by piece, the number would be torn from the word that gives it away. */
  @Test
  fun `with the privacy switch on, one private detail keeps the whole text here`() {
    saveKey()
    voices.source.value = VoiceSource.Gemini
    SavedSwitch.privacy(context).isOn = true

    assertTrue(say("Hello, this is about my benefits and the account no. 8833-1290. Please call me."))

    assertEquals(0, google.requests.size)
    assertTrue(phone.read.size > 1)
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
  val tones = mutableListOf<Tone>()
  var sound: Sound? = Sound(ShortArray(1_200), 24_000)

  /** After so many pieces it has no more to say. */
  var givesUpAfter = Int.MAX_VALUE

  override suspend fun read(words: String, tone: Tone): Sound? {
    if (read.size >= givesUpAfter) return null
    read += words
    tones += tone
    return sound
  }
}

class FakeVoices : FakeCloud(voiceAnswer(Sound(ShortArray(2_400), 24_000).toWav())) {
  val http = GeminiVoice.client.faked()
}

fun voiceAnswer(wav: ByteArray) =
  """{"steps":[{"type":"user_input"},{"type":"model_output","content":[{"type":"audio","mime_type":"audio/wav","data":"${Base64.encodeToString(wav, Base64.NO_WRAP)}"}]}]}"""
