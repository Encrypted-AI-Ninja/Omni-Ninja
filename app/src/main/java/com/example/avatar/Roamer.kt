package com.example.avatar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Where the floating ninja can be. In pixels. [floor] is what he stands on: the lower edge of the screen, or the rim of the keyboard. */
data class Ground(val width: Int, val floor: Int, val isKeyboard: Boolean = false)

/**
 * Decides what the floating ninja does, and where. Knows nothing of windows: it only moves [x], the middle of him, and [feet].
 *
 * @param step how far he runs in a second, in pixels
 * @param onPoof a smoke bomb goes off where he is
 */
class Roamer(private val step: Float, private val reach: Float, private val random: Random = Random.Default, private val onPoof: () -> Unit = {}) {
    var x = -1f
        private set
    var feet = 0f
        private set

    /** In degrees. He looks where he runs. */
    var turn = 0f
        private set
    var move = Move.Idle
        private set

    /** False for a moment inside the smoke. */
    var isThere = true
        private set

    /** What the air does to his scarf. */
    var wind = Vec.Zero
        private set

    var isStunned = false
        private set

    /** True while he says something. He stays where he is then. */
    var isTalking = false

    private sealed interface Act {
        /** Stays for so many seconds. */
        class Stay(val move: Move, val seconds: Float) : Act

        class RunTo(val goal: Float) : Act

        /** Over to another floor, or down after a fall. */
        class Jump(val fromX: Float, val fromFeet: Float, val seconds: Float, val move: Move) : Act

        /** Gone in smoke, and back somewhere else. */
        class Vanish(val goal: Float) : Act

        object Held : Act
    }

    private var act: Act = Act.Stay(Move.Wave, 2.4f)
    private var time = 0f

    /** @param mayRoam false if he should stay where the user has put him */
    fun update(seconds: Float, ground: Ground, mayRoam: Boolean) {
        time += seconds
        if (x < 0) {
            x = ground.width * 0.5f
            feet = ground.floor.toFloat()
        }
        val now = act
        if (now != Act.Held && now !is Act.Jump && abs(feet - ground.floor) > 1f) {
            // The keyboard came or went, or he was let go in the air.
            val isFall = feet < ground.floor
            start(Act.Jump(x, feet, if (isFall) 0.55f else 0.9f, if (isFall) Move.Hang else Move.Flip))
        }
        when (val act = act) {
            is Act.Stay -> {
                face(0f, seconds)
                move = if (isTalking && act.move in CALM) Move.Talk else act.move
                if (time > act.seconds && !isTalking) {
                    isStunned = false
                    start(if (mayRoam) next(ground) else Act.Stay(Move.Idle, 5f))
                }
            }
            is Act.RunTo -> {
                val way = act.goal - x
                move = Move.Run
                face(90f * sign(way), seconds)
                x += sign(way) * minOf(abs(way), step * seconds)
                if (abs(act.goal - x) < 1f || !mayRoam) start(Act.Stay(Move.Idle, 1f + random.nextFloat() * 2))
            }
            is Act.Jump -> {
                val f = (time / act.seconds).coerceIn(0f, 1f)
                val high = if (act.move == Move.Flip) reach * 0.25f * sin(PI * f).toFloat() else 0f
                val fall = if (act.move == Move.Flip) f else f * f
                feet = act.fromFeet + (ground.floor - act.fromFeet) * fall - high
                move = act.move
                face(0f, seconds)
                if (f >= 1f) {
                    feet = ground.floor.toFloat()
                    start(if (isStunned) Act.Stay(Move.Dizzy, 4f) else Act.Stay(Move.Land, 0.9f))
                }
            }
            is Act.Vanish -> {
                move = Move.Idle
                if (isThere && time < SMOKE) isThere = false
                if (time > SMOKE) {
                    x = act.goal
                    isThere = true
                    onPoof()
                    start(Act.Stay(if (random.nextBoolean()) Move.Wave else Move.Spin, 2.4f))
                }
            }
            Act.Held -> {
                move = if (isStunned) Move.Dizzy else Move.Hang
                face(0f, seconds)
            }
        }
        x = x.coerceIn(0f, ground.width.toFloat())
        val blow = if (act is Act.RunTo) 1f else 0f
        wind = Vec(0f, 0f, 0f).let { w -> wind + (Vec(-sign(turn) * 6f * blow, 0f, 0f) - wind) * (seconds * 4).coerceAtMost(1f) }
    }

    private fun next(ground: Ground): Act {
        val exercise = 3f + random.nextInt(4)
        val edge = ground.width * 0.12f
        val goal = edge + random.nextFloat() * (ground.width - 2 * edge)
        return when (random.nextInt(100)) {
            in 0..39 -> Act.Stay(Move.Idle, 4f + random.nextFloat() * 6)
            in 40..59 -> if (abs(goal - x) > step * 0.4f) Act.RunTo(goal) else Act.Stay(Move.Idle, 3f)
            in 60..67 -> Act.Stay(Move.Jacks, exercise)
            // On the rim of the keyboard he likes push-ups even more.
            in 68..75 -> Act.Stay(Move.Pushups, exercise * 1.5f)
            in 76..80 -> Act.Stay(if (ground.isKeyboard) Move.Pushups else Move.Zen, exercise * 1.5f)
            in 81..88 -> Act.Stay(Move.Spin, 4f)
            in 89..92 -> Act.Stay(Move.Throw, 1.3f)
            in 93..95 -> Act.Stay(Move.Flip, 1.1f)
            else -> {
                onPoof()
                Act.Vanish(goal)
            }
        }
    }

    private fun start(next: Act) {
        act = next
        time = 0f
    }

    private fun face(goal: Float, seconds: Float) {
        turn += (goal - turn) * (seconds * 9).coerceAtMost(1f)
    }

    // --- The user's hand ---

    fun grab() = start(Act.Held)

    fun drag(byX: Float, byY: Float) {
        x += byX
        feet += byY
    }

    /** Falls down from where he is. */
    fun letGo() {
        if (act == Act.Held) start(Act.Stay(if (isStunned) Move.Dizzy else Move.Idle, 2f))
    }

    /** Sees stars for a while, and can be carried off to his cage. */
    fun stun() {
        isStunned = true
        start(Act.Stay(Move.Dizzy, STUNNED))
    }

    fun greet() {
        if (act is Act.Stay) start(Act.Stay(Move.Wave, 2.4f))
    }

    companion object {
        /** In seconds. */
        const val STUNNED = 7f
        private const val SMOKE = 0.45f
        private val CALM = setOf(Move.Idle, Move.Wave, Move.Spin, Move.Land)
    }
}
