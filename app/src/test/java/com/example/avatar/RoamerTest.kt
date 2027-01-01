package com.example.avatar

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamerTest {
  private var poofs = 0
  private val roamer = Roamer(step = 300f, reach = 400f, random = Random(7)) { poofs++ }
  private val screen = Ground(1_000, 2_000)
  private val keyboard = Ground(1_000, 1_200, isKeyboard = true)

  @Test
  fun `in ten minutes he does everything he can, and never leaves the screen`() {
    val seen = mutableSetOf<Move>()
    run(600f, screen) {
      seen += roamer.move
      assertTrue("${roamer.x}", roamer.x in 0f..1_000f)
      assertTrue("${roamer.feet}", roamer.feet in 1_500f..2_001f)
    }

    for (move in listOf(Move.Idle, Move.Run, Move.Jacks, Move.Pushups, Move.Spin, Move.Throw, Move.Flip, Move.Wave)) assertTrue(move.name, move in seen)
    assertTrue("$poofs", poofs > 1)
  }

  @Test
  fun `he glides and never jumps, unless it is in a cloud of smoke`() {
    var last = -1f
    run(300f, screen) {
      if (last >= 0 && roamer.isThere && abs(roamer.x - last) > 300f / 30 + 1) assertTrue("jumped without smoke", poofs > 0)
      last = roamer.x
    }
  }

  @Test
  fun `he looks where he runs, and his scarf flies behind him`() {
    run(600f, screen) {
      if (roamer.move == Move.Run && abs(roamer.turn) > 80) assertTrue(roamer.wind.x * roamer.turn <= 0.5f)
    }
  }

  @Test
  fun `when the keyboard opens he hops onto its rim, and down again when it closes`() {
    run(3f, screen)
    run(2f, keyboard)
    assertEquals(1_200f, roamer.feet, 1f)

    run(2f, screen)
    assertEquals(2_000f, roamer.feet, 1f)
  }

  @Test
  fun `a ninja who may not roam stays where he is`() {
    run(0.1f, screen, mayRoam = false)
    val x = roamer.x
    run(120f, screen, mayRoam = false) { assertEquals(x, roamer.x, 0.01f) }
  }

  @Test
  fun `he dangles from the finger and falls down when it lets go`() {
    run(1f, screen)
    roamer.grab()
    roamer.drag(100f, -900f)
    run(0.5f, screen)
    assertEquals(Move.Hang, roamer.move)
    assertEquals(600f, roamer.x, 1f)
    assertEquals(1_100f, roamer.feet, 1f)

    roamer.letGo()
    run(2f, screen)
    assertEquals(2_000f, roamer.feet, 1f)
  }

  @Test
  fun `a stunned ninja sees stars, also in the hand, and comes round after a while`() {
    run(1f, screen)
    roamer.stun()
    run(1f, screen)
    assertEquals(Move.Dizzy, roamer.move)
    roamer.grab()
    run(1f, screen)
    assertEquals(Move.Dizzy, roamer.move)
    assertTrue(roamer.isStunned)

    roamer.letGo()
    run(Roamer.STUNNED + 1, screen)
    assertFalse(roamer.isStunned)
  }

  @Test
  fun `he stands still while he talks`() {
    run(3f, screen)
    roamer.isTalking = true
    run(30f, screen)
    val x = roamer.x
    run(30f, screen)
    assertEquals(x, roamer.x, 0.01f)
  }

  private fun run(seconds: Float, ground: Ground, mayRoam: Boolean = true, each: () -> Unit = {}) {
    repeat((seconds * 30).toInt()) {
      roamer.update(1 / 30f, ground, mayRoam)
      each()
    }
  }
}
