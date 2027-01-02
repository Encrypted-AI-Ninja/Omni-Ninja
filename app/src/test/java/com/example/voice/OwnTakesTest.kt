package com.example.voice

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnTakesTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val own = OwnTakes(app)
  private val lines = CypherLines(app)

  @After fun end() = lines.close()

  private fun bytes(line: CypherLine) = app.resources.openRawResource(line.sound!!).readBytes()

  private fun file(name: String, bytes: ByteArray) = Uri.fromFile(File(app.cacheDir, name).apply { writeBytes(bytes) })

  private fun add(line: CypherLine, name: String, bytes: ByteArray, now: Long = 1) = runBlocking { own.add(line, file(name, bytes), now) }

  @Test
  fun `a moment without a sound is silent until the user gives it one`() {
    assertEquals(0, lines.say(CypherLine.Stranger))
    assertFalse(lines.has(CypherLine.Stranger))

    assertNull(add(CypherLine.Stranger, "cypher_jerrySpringer-reject_lol.wav", bytes(CypherLine.Online)))

    assertTrue(lines.has(CypherLine.Stranger))
    assertEquals(CypherLine.Online.length.toDouble(), lines.say(CypherLine.Stranger).toDouble(), 60.0)
    assertEquals("cypher jerrySpringer-reject lol", own.all().single().name)
    assertEquals("the draft is gone", listOf("cypher_takes"), app.filesDir.list().orEmpty().filter { it.startsWith("cypher") })
  }

  @Test
  fun `the same recording under another name is taken, and the user is told`() {
    add(CypherLine.Recording, "cypher_recording-live.wav", bytes(CypherLine.Recording))
    val news = add(CypherLine.Spam, "cypher_spam-call.wav", bytes(CypherLine.Recording), now = 2)

    assertTrue(news!!, "very same recording as \"cypher recording-live\"" in news)
    assertEquals(2, own.all().size)
  }

  @Test
  fun `what is no sound or too long stays out`() {
    assertEquals(OwnTakes.UNREADABLE, add(CypherLine.Spam, "letter.wav", "Dear Sir".toByteArray()))
    val long = Sound(ShortArray(8_000 * 6) { (it % 90).toShort() }, 8_000)
    assertEquals(OwnTakes.TOO_LONG, add(CypherLine.Spam, "long.wav", long.toWav()))
    assertEquals(OwnTakes.TOO_LONG, add(CypherLine.Spam, "song.wav", ByteArray(2_000_000)))
    assertEquals(emptyList<OwnTake>(), own.all())
  }

  @Test
  fun `taking them out brings the ready-made one back`() {
    add(CypherLine.Online, "mine.wav", bytes(CypherLine.Recording))
    assertEquals(CypherLine.Recording.length.toDouble(), lines.say(CypherLine.Online).toDouble(), 60.0)

    runBlocking { own.clear(CypherLine.Online) }
    assertEquals(CypherLine.Online.length, lines.say(CypherLine.Online))
  }
}
