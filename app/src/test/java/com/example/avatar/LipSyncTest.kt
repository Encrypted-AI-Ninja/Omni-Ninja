package com.example.avatar

import android.app.ActivityManager
import android.app.Application
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.data.Saved
import com.example.voice.Sound
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LipSyncTest {
  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val hello = Sound.ofWav(context.resources.openRawResource(R.raw.quip_hello))!!

  /** Made by the package's own code. */
  private val reference = JSONObject(javaClass.getResource("/avatar/hello.json")!!.readText())

  @Test
  fun `the network hears the same as the original`() {
    val model = VisemeModel(context.assets.open("ninja/visemes.bin").readBytes())
    val events = mutableListOf<MouthEvent>()
    val detector = VisemeDetector(model, hello.rate, events::add)
    // In pieces, as they come from a server.
    for (piece in hello.floats().toList().chunked(2_400)) detector.push(piece.toFloatArray())
    detector.flush()

    val wanted = reference.getJSONArray("events").let { list -> List(list.length()) { i -> list.getJSONArray(i).let { it.getInt(0) to it.getDouble(1) } } }
    assertEquals(wanted.map { it.first }, events.map { it.id })
    for ((mine, theirs) in events.zip(wanted)) assertEquals(theirs.second, mine.millis, 0.01)

    val mouth = Mouth(events)
    val times = reference.getJSONObject("mouth")
    for (time in times.keys()) {
      val shapes = times.getJSONObject(time)
      val weights = mouth.at(time.toDouble())
      for (viseme in Viseme.entries) assertEquals("$viseme at $time", shapes.optDouble(viseme.name, 0.0), weights[viseme.ordinal].toDouble(), 1e-4)
    }
  }

  @Test
  fun `the light ear opens the mouth for a vowel and shuts it for silence`() {
    val track = EightShapes.hear(tone(600.0, 400) + silence(300) + tone(600.0, 400))

    assertTrue(track.at(200.0)[Viseme.aa.ordinal] > 0.5f)
    assertEquals(0f, track.at(550.0).sum(), 0.001f)
    assertTrue(track.at(900.0)[Viseme.aa.ordinal] > 0.5f)
    assertEquals(0f, track.at(2_000.0).sum(), 0.001f)
  }

  @Test
  fun `the light ear shuts the lips in the middle of mama`() {
    val track = EightShapes.hear(tone(600.0, 300) + silence(60) + tone(600.0, 300))

    assertTrue(track.at(330.0)[Viseme.PP.ordinal] > 0.5f)
  }

  @Test
  fun `the light ear moves the mouth through the whole quip`() {
    val track = EightShapes.hear(hello)
    val open = (0 until hello.length step 20).count { track.at(it.toDouble()).sum() > 0.2f }

    assertTrue("$open", open * 20 > hello.length * 0.55)
  }

  @Test
  fun `the shapes glide and never jump`() {
    for (track in listOf(EightShapes.hear(hello), LipSync.readyMade(context, "hello")!!)) {
      var last = track.at(0.0)
      for (t in 0L..hello.length step 8) {
        val now = track.at(t.toDouble())
        for (i in now.indices) assertTrue("$t", abs(now[i] - last[i]) < 0.25f)
        last = now
      }
    }
  }

  @Test
  fun `every quip has its ready-made timeline`() {
    for (quip in Quip.entries) {
      assertNotNull(quip.name, LipSync.readyMade(context, quip.name))
      assertTrue(quip.name, Sound.ofWav(context.resources.openRawResource(quip.sound))!!.length in 1_000..4_000)
    }
  }

  // --- Which ear ---

  @Test
  fun `a phone with 8 GB or an empty battery gets the light ear, unless the user picks the other one`() {
    setMemory(12)
    assertEquals(LipGear.Neural, LipSync(context).gear)
    setMemory(8)
    assertEquals(LipGear.Light, LipSync(context).gear)
    setMemory(12)
    shadowOf(context.getSystemService(PowerManager::class.java)).setIsPowerSaveMode(true)
    assertEquals(LipGear.Light, LipSync(context).gear)

    Saved.choice(context, "lip_gear", LipGear.Auto).value = LipGear.Neural
    assertEquals(LipGear.Neural, LipSync(context).gear)
    assertTrue(runBlocking { LipSync(context).hear(hello) } is Mouth)
  }

  private fun setMemory(gigabytes: Int) =
    shadowOf(context.getSystemService(ActivityManager::class.java)).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = gigabytes * 1_000_000_000L })

  private fun tone(height: Double, millis: Int) = Sound(ShortArray(24 * millis) { (12_000 * kotlin.math.sin(2 * Math.PI * height * it / 24_000)).toInt().toShort() }, 24_000)

  private fun silence(millis: Int) = Sound(ShortArray(24 * millis), 24_000)

  private operator fun Sound.plus(other: Sound) = Sound(samples + other.samples, rate)
}
