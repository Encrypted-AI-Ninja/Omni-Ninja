package com.example.avatar

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamerTest {
  private var poofs = 0
  private var clips = 0
  private val roamer = Roamer(Random(7), { clips }) { poofs++ }
  private val screen = Ground(1_000, 2_000)
  private val keyboard = Ground(1_000, 1_200, isKeyboard = true)

  private fun run(seconds: Float, ground: Ground, mayRoam: Boolean = true, look: () -> Unit = {}) = repeat((seconds * 30).toInt()) {
    roamer.update(1 / 30f, ground, mayRoam)
    look()
  }

  private val Move.isStanding get() = this != Move.Crouch && this != Move.Throw && this != Move.Clip

  @Test
  fun `in ten minutes he does everything he can, and never leaves the screen`() {
    val seen = mutableSetOf<Move>()
    run(600f, screen) {
      seen += roamer.move
      assertTrue("${roamer.x}", roamer.x in 0f..1_000f)
      assertEquals(2_000f, roamer.feet, 0.1f)
    }

    assertEquals(setOf(Move.Idle, Move.Spin, Move.Crouch, Move.Throw), seen)
    assertTrue("$poofs", poofs > 20)
  }

  @Test
  fun `he only gets to another place, and into another drawing, through a cloud of smoke`() {
    var lastX = -1f
    var lastMove = roamer.move
    var lastPoofs = 0
    run(600f, screen) {
      if (lastX >= 0 && (abs(roamer.x - lastX) > 0.5f || roamer.move.isStanding != lastMove.isStanding)) assertTrue("no smoke", poofs > lastPoofs)
      lastX = roamer.x
      lastMove = roamer.move
      lastPoofs = poofs
    }
  }

  @Test
  fun `he is out of sight only inside the smoke`() {
    var gone = 0
    run(600f, screen) {
      gone = if (roamer.isThere) 0 else gone + 1
      assertTrue("gone for too long", gone < 15)
    }
  }

  @Test
  fun `in his low stance he looks to where there is room`() {
    run(600f, screen) { if (!roamer.move.isStanding) assertEquals(roamer.x < 450, roamer.isMirrored) }
  }

  @Test
  fun `when the keyboard opens he is on its rim in a puff, and falls down again when it closes`() {
    run(1f, screen)
    run(1f, keyboard)
    assertEquals(1_200f, roamer.feet, 1f)

    run(0.2f, screen)
    assertTrue("on his way down", roamer.feet > 1_201f && roamer.feet < 2_000f)
    run(1f, screen)
    assertEquals(2_000f, roamer.feet, 1f)
  }

  @Test
  fun `a ninja who may not roam stays where he is`() {
    run(0.1f, screen, mayRoam = false)
    val x = roamer.x
    run(120f, screen, mayRoam = false) {
      assertEquals(x, roamer.x, 0.01f)
      assertEquals(Move.Idle, roamer.move)
    }
  }

  @Test
  fun `he hangs on the finger, his scarf flies behind him, and he falls down when it lets go`() {
    run(1f, screen)
    roamer.grab()
    repeat(20) {
      roamer.drag(15f, -40f)
      run(1 / 30f, screen)
    }
    assertEquals(Move.Idle, roamer.move)
    assertEquals(1_200f, roamer.feet, 1f)
    assertTrue("${roamer.wind}", roamer.wind < -0.1f)

    roamer.letGo()
    run(2f, screen)
    assertEquals(2_000f, roamer.feet, 1f)
  }

  @Test
  fun `if he is to stay put, he stays wherever the finger lets go of him, until the keyboard needs the place`() {
    roamer.update(1 / 30f, screen, mayRoam = false, staysPut = true)
    roamer.grab()
    roamer.drag(-200f, -900f)
    roamer.letGo()
    repeat(300) { roamer.update(1 / 30f, screen, mayRoam = false, staysPut = true) }
    assertEquals(300f to 1_100f, roamer.x to roamer.feet)

    repeat(60) { roamer.update(1 / 30f, Ground(1_000, 1_000, isKeyboard = true), mayRoam = false, staysPut = true) }
    assertEquals(1_000f, roamer.feet, 1f)
    repeat(60) { roamer.update(1 / 30f, screen, mayRoam = false, staysPut = true) }
    assertEquals("the keyboard is gone, and nobody put him there", 2_000f, roamer.feet, 1f)
  }

  @Test
  fun `a stunned ninja sees stars, also in the hand, and comes round after a while`() {
    run(1f, screen)
    roamer.stun()
    run(0.2f, screen)
    assertEquals(Move.Dizzy, roamer.move)
    roamer.grab()
    roamer.drag(10f, -300f)
    run(0.5f, screen)
    assertEquals(Move.Dizzy, roamer.move)
    roamer.letGo()
    run(1f, screen)
    assertTrue(roamer.isStunned)

    run(Roamer.STUNNED + 1, screen)
    assertFalse(roamer.isStunned)
  }

  @Test
  fun `he stays where he is while he talks`() {
    run(1f, screen)
    roamer.isTalking = true
    run(1f, screen)
    val x = roamer.x
    run(60f, screen) { assertEquals(x, roamer.x, 0.01f) }
  }

  @Test
  fun `the user's own clips play now and then, and he comes back when one is over`() {
    clips = 3
    val seen = mutableSetOf<Int>()
    run(600f, screen) {
      if (roamer.move == Move.Clip) {
        seen += roamer.clip
        roamer.clipIsOver()
      }
    }

    assertEquals(setOf(0, 1, 2), seen)
  }

  @Test
  fun `a clip that never ends is stopped`() {
    clips = 1
    var longest = 0
    var now = 0
    run(900f, screen) {
      now = if (roamer.move == Move.Clip && roamer.isThere) now + 1 else 0
      longest = maxOf(longest, now)
    }

    assertTrue("$longest", longest in 30..((Roamer.CLIP + 1) * 30).toInt())
  }
}
