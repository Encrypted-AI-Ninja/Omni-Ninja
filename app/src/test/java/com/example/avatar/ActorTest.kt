package com.example.avatar

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorTest {
  private val actor = Actor(Random(3)) { if (it == Move.Flip) 1.1f else 4f }

  @Test
  fun `one movement flows into the next`() {
    actor.play(Move.Talk)
    assertEquals(Move.Idle, actor.last)
    actor.update(0.1f)
    assertTrue(actor.blend in 0.1f..0.9f)
    actor.update(0.2f)
    assertEquals(1f, actor.blend)
    assertNull(actor.last)
  }

  @Test
  fun `a flip ends by itself and leads on`() {
    actor.play(Move.Flip, next = Move.Spin)
    repeat(40) { actor.update(1 / 30f) }

    assertEquals(Move.Spin, actor.move)
  }

  @Test
  fun `a movement that runs already does not start over`() {
    actor.play(Move.Talk)
    repeat(30) { actor.update(1 / 30f) }
    actor.play(Move.Talk)

    assertTrue(actor.time > 0.9f)
  }

  @Test
  fun `he blinks every few seconds, and both eyes at once`() {
    var blinks = 0
    var wasShut = false
    repeat(60 * 30) {
      actor.update(1 / 30f)
      val eyes = actor.eyes(null)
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
      val eyes = actor.eyes(null)
      assertEquals(0f, eyes.blinkRight)
      if (eyes.blinkLeft > 0.5f) winks++
    }
    assertTrue(winks > 0)
    assertTrue("a smirk goes up on one side", actor.mouth(null).smirk > 0.5f)
  }

  @Test
  fun `the voice opens his mouth, and his smile makes room for it`() {
    actor.mood = Mood.Happy
    repeat(60) { actor.update(1 / 30f) }
    val silent = actor.mouth(null)
    val speaking = actor.mouth(FloatArray(Viseme.entries.size).also { it[Viseme.aa.ordinal] = 0.8f })

    assertEquals(0f, silent.open)
    assertEquals(0f, silent.loud)
    assertEquals(0.8f, speaking.open, 0.01f)
    assertTrue(speaking.smile < silent.smile && speaking.loud > 0.5f)
  }

  @Test
  fun `his brows go along with what he says`() {
    val loud = FloatArray(Viseme.entries.size).also { it[Viseme.aa.ordinal] = 1f }
    repeat(20) { actor.update(1 / 30f) }

    assertTrue(actor.eyes(loud).browUp > actor.eyes(null).browUp)
  }

  @Test
  fun `the scarf hangs down, follows him and never tears`() {
    val chain = SpringChain(List(5) { Vec(0f, -0.1f, 0f) }, 0.05f, 0f)
    repeat(200) { chain.move(1 / 30f, Vec(0f, 1f, 0f), Turn.None, Vec.Zero, Vec(0f, 0f, 1f), 0.1f) }
    assertTrue("${chain.end}", chain.end.y < 0.68f)

    repeat(5) { chain.move(1 / 30f, Vec(0.05f * it, 1f, 0f), Turn.None, Vec.Zero, Vec(0f, 0f, 1f), 0.1f) }
    val root = Vec(0.2f, 1f, 0f)
    assertTrue("lags behind", chain.end.x < root.x)
    assertTrue("as long as before", (chain.end - root).length <= 0.401f)
    assertTrue(chain.turns.all { it.w * it.w + it.x * it.x + it.y * it.y + it.z * it.z in 0.99f..1.01f })
  }

  @Test
  fun `a turn and its matrix say the same`() {
    val turn = Turn.around(Vec(0.3f, 1f, -0.2f), 1.1f)
    val again = Turn.of(turn.matrix(Vec.Zero))

    val v = Vec(0.2f, 0.5f, 0.9f)
    assertTrue((turn * v - again * v).length < 1e-4f)
    assertTrue((Turn.between(v, turn * v) * v - turn * v).length < 1e-4f)
  }
}
