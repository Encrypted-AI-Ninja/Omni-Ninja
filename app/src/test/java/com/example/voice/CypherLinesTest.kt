package com.example.voice

import android.app.Application
import android.media.AudioManager
import android.media.SoundPool
import androidx.test.core.app.ApplicationProvider
import com.example.data.Kennel
import com.example.data.SavedSwitch
import com.example.ime.SavedKeyboardSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CypherLinesTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val lines = CypherLines(app)
  private val audio = app.getSystemService(AudioManager::class.java)

  private val pool get() = shadowOf(ReflectionHelpers.getField<SoundPool>(lines, "pool"))

  @After fun end() = lines.close()

  @Test
  fun `each line is as long as it says, and can be played`() {
    val all = CypherLine.entries.flatMap { it.takes.toList() }
    assertEquals("nine different recordings", 9, all.map { app.resources.openRawResource(it.sound).readBytes().contentHashCode() }.toSet().size)
    for (line in all) {
      val sound = app.resources.openRawResource(line.sound).use(Sound::ofWav)
      assertNotNull("$line", sound)
      assertEquals("$line", line.length.toDouble(), sound!!.length.toDouble(), 60.0)
      assertTrue("$line is not silent", sound.samples.any { it > 8_000 })
    }
  }

  @Test
  fun `the first line waits until it is loaded, and no other one that is ready sooner takes its place`() {
    assertEquals(CypherLine.Spam.takes[0].length, lines.say(CypherLine.Spam))
    assertTrue(pool.getResourcePlaybacks(CypherLine.Spam.takes[0].sound).isEmpty())

    pool.notifyResourceLoaded(CypherLine.Online.takes[0].sound, true)
    pool.notifyResourceLoaded(CypherLine.Spam.takes[0].sound, true)
    assertEquals(1, pool.getResourcePlaybacks(CypherLine.Spam.takes[0].sound).size)
    assertTrue(pool.getResourcePlaybacks(CypherLine.Online.takes[0].sound).isEmpty())

    lines.say(CypherLine.Online)
    assertEquals(1, pool.getResourcePlaybacks(CypherLine.Online.takes[0].sound).size)
  }

  @Test
  fun `of several recordings each gets its turn`() {
    val lengths = List(60) { lines.say(CypherLine.Recording) }.toSet()
    assertEquals(CypherLine.Recording.takes.map { it.length }.toSet(), lengths)
  }

  @Test
  fun `while the phone rings or talks, only what belongs to it is said`() {
    OwnTakes.folder(app).mkdirs()
    for (line in listOf(CypherLine.Speaker, CypherLine.Spam)) java.io.File(OwnTakes.folder(app), "${line.name}_1_900_x.wav").writeBytes(app.resources.openRawResource(CypherLine.Online.takes[0].sound).readBytes())

    audio.mode = AudioManager.MODE_RINGTONE
    assertEquals(listOf(0L, 0L, 900L), listOf(CypherLine.Online, CypherLine.Speaker, CypherLine.Spam).map(lines::say))
    audio.mode = AudioManager.MODE_IN_CALL
    assertEquals(listOf(0L, 900L, 0L), listOf(CypherLine.Online, CypherLine.Speaker, CypherLine.Spam).map(lines::say))
    audio.mode = AudioManager.MODE_NORMAL
  }

  @Test
  fun `he is silent when he is switched off, muted or caged, on a call, and when the phone is silent`() {
    val settings = SavedKeyboardSettings(app)
    settings.change { it.copy(voiceLines = false) }
    assertEquals(0, lines.say(CypherLine.Online))
    settings.change { it.copy(voiceLines = true) }
    assertEquals(CypherLine.Online.takes[0].length, lines.say(CypherLine.Online))

    SavedSwitch.ninjaMuted(app).isOn = true
    assertEquals(0, lines.say(CypherLine.Online))
    SavedSwitch.ninjaMuted(app).isOn = false
    Kennel(app).isCaged = true
    assertEquals(0, lines.say(CypherLine.Online))
    Kennel(app).isCaged = false
    audio.mode = AudioManager.MODE_IN_COMMUNICATION
    assertEquals(0, lines.say(CypherLine.Online))
    audio.mode = AudioManager.MODE_NORMAL
    audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
    assertEquals(0, lines.say(CypherLine.Online))
    audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
    assertEquals(CypherLine.Online.takes[0].length, lines.say(CypherLine.Online))
  }
}
