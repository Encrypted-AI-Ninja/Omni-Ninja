package com.example.avatar

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorTest {
  private val actor = Actor(Random(3))

  @Test
  fun `a throw ends by itself and leads on`() {
    actor.play(Move.Throw, next = Move.Spin)
    repeat(40) { actor.update(1 / 30f) }

    assertEquals(Move.Spin, actor.move)
  }

  @Test
  fun `a move that goes on already does not start over`() {
    actor.play(Move.Spin)
    repeat(30) { actor.update(1 / 30f) }
    actor.play(Move.Spin)

    assertTrue(actor.time > 0.9f)
  }

  @Test
  fun `he blinks every few seconds, and both eyes at once`() {
    var blinks = 0
    var wasShut = false
    repeat(60 * 30) {
      actor.update(1 / 30f)
      val eyes = actor.eyes()
      assertEquals(eyes.blinkLeft, eyes.blinkRight)
      val isShut = eyes.blinkLeft > 0.5f
      if (isShut && !wasShut) blinks++
      wasShut = isShut
    }
    assertTrue("$blinks in a minute", blinks in 10..35)
  }

  @Test
  fun `when he is up to something, he winks`() {
    actor.mood = Mood.Sly
    var winks = 0
    repeat(30 * 30) {
      actor.update(1 / 30f)
      val eyes = actor.eyes()
      assertEquals(0f, eyes.blinkRight)
      if (eyes.blinkLeft > 0.5f) winks++
    }
    assertTrue(winks > 0)
  }

  /** Where his head points to in every picture of a while. */
  private fun headsIn(seconds: Int, move: Move = Move.Idle): List<HeadTurn> {
    actor.play(move)
    repeat(60) { actor.update(1 / 30f) }
    return List(seconds * 30) { actor.update(1 / 30f).let { actor.head } }
  }

  @Test
  fun `his head hardly ever points the same way`() {
    val heads = headsIn(120)

    val directions = heads.chunked(30).map { second -> second.last().let { (it.aside * 9).roundToInt() to (it.up * 9).roundToInt() } }
    assertTrue("only ${directions.toSet().size} directions", directions.toSet().size >= 12)
    assertTrue("far to his left", heads.any { it.aside > 0.3f })
    assertTrue("far to his right", heads.any { it.aside < -0.3f })
    assertTrue("up", heads.any { it.up > 0.1f })
    assertTrue("down", heads.any { it.up < -0.1f })
    assertTrue("at a slant", heads.any { it.lean > 0.07f } && heads.any { it.lean < -0.07f })
  }

  @Test
  fun `his head swings over softly, and never too far`() {
    val heads = headsIn(120)

    for ((a, b) in heads.zipWithNext()) assertTrue("jumps from $a to $b", abs(a.aside - b.aside) < 0.11f && abs(a.up - b.up) < 0.06f)
    assertTrue(heads.all { abs(it.aside) < 0.52f && abs(it.up) < 0.25f && abs(it.lean) < 0.2f })
  }

  @Test
  fun `a long pause between two pictures does not throw his head around`() {
    repeat(50) {
      actor.update(3f)
      assertTrue("${actor.head}", abs(actor.head.aside) < 0.6f)
    }
  }

  @Test
  fun `he often keeps an eye on the user while his head is turned`() {
    actor.play(Move.Idle)
    val seen = List(120 * 30) { actor.update(1 / 30f).let { abs(actor.head.aside + actor.gaze.first) < 0.06f && abs(actor.head.aside) > 0.1f } }

    assertTrue(seen.count { it } > seen.size / 10)
  }

  @Test
  fun `a dizzy head goes round and round, and comes to rest again`() {
    val sway = headsIn(6, Move.Dizzy)
    assertTrue("sways", sway.any { it.lean > 0.1f } && sway.any { it.lean < -0.1f })
    assertTrue("and stays on his neck", sway.all { abs(it.lean) < 0.3f && abs(it.up) < 0.25f })
  }

  @Test
  fun `his brows go along with what he says, and rest again after it`() {
    fun brows() = List(90) { actor.update(1 / 30f).let { actor.eyes().browUp } }.max()
    assertEquals(0f, brows())
    actor.isSpeaking = true
    assertTrue(brows() > 0.2f)
    actor.isSpeaking = false
    repeat(60) { actor.update(1 / 30f) }

    assertTrue(brows() < 0.01f)
  }

  // --- The five bars ---

  private fun voice(viseme: Viseme, level: Float = 1f) = FloatArray(Viseme.entries.size).also { it[viseme.ordinal] = level }

  private fun VoiceBars.hear(mouth: FloatArray?, seconds: Float = 0.3f) = repeat((seconds * 60).toInt()) { update(1 / 60f, mouth) }

  @Test
  fun `each of the fifteen mouth shapes has a picture of its own`() {
    assertEquals(Viseme.entries.toSet(), VoiceBars.OF.keys)
    for (a in Viseme.entries) for (b in Viseme.entries) if (a < b) assertTrue("$a looks like $b", VoiceBars.OF.getValue(a).zip(VoiceBars.OF.getValue(b)).any { (x, y) -> abs(x - y) > 0.05f })
    for (levels in VoiceBars.OF.values) assertTrue(levels.size == VoiceBars.COUNT && levels.all { it in 0f..1f })
  }

  @Test
  fun `a loud vowel makes tall bars, shut lips press them together, and silence takes them away`() {
    val bars = VoiceBars()
    assertTrue(!bars.isVisible)
    bars.hear(voice(Viseme.aa))
    assertTrue(bars.levels[2] > 0.8f && bars.levels[0] < bars.levels[2])
    bars.hear(voice(Viseme.PP))
    assertTrue(bars.levels.all { it in 0.02f..0.2f })
    bars.hear(null, 0.25f)
    assertEquals(List(5) { 0f }, bars.levels)
  }

  @Test
  fun `the bars pulse with every syllable`() {
    val bars = VoiceBars()
    val tall = List(6) { i ->
      bars.hear(voice(if (i % 2 == 0) Viseme.aa else Viseme.PP), 0.12f)
      bars.levels[2]
    }

    for ((a, b) in tall.zipWithNext()) assertTrue("$tall", abs(a - b) > 0.4f)
  }
}
