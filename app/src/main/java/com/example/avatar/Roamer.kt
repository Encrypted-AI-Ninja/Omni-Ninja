package com.example.avatar

import kotlin.math.abs
import kotlin.random.Random

/** Where the floating ninja can be. In pixels. [floor] is what he stands on: the lower edge of the screen, or the rim of the keyboard. */
data class Ground(val width: Int, val floor: Int, val isKeyboard: Boolean = false)

/**
 * Decides what the floating ninja does, and where. Knows nothing of windows: it only moves [x], the middle of him, and [feet]. From one
 * place to another, and from one stance to another, he only gets through a cloud of smoke. That way he is always drawn cleanly.
 *
 * @param clips how many clips of his own the user has added. They play now and then.
 * @param onPoof a smoke bomb goes off where he is
 */
class Roamer(private val random: Random = Random.Default, private val clips: () -> Int = { 0 }, private val onPoof: () -> Unit = {}) {
    var x = -1f
        private set
    var feet = 0f
        private set
    var move = Move.Idle
        private set

    /** Which of the user's clips plays during [Move.Clip]. */
    var clip = 0
        private set

    /** True if he looks to the right edge of the screen. */
    var isMirrored = false
        private set

    /** False for a moment inside the smoke. */
    var isThere = true
        private set

    /** What the air does to his scarf. */
    var wind = 0f
        private set

    var isStunned = false
        private set

    /** True while he says something. He stays where he is then. */
    var isTalking = false

    private sealed interface Act {
        /** Stays for so many seconds. */
        class Stay(val move: Move, val seconds: Float) : Act

        /** Gone in smoke, and back somewhere else, or as somebody else. */
        class Vanish(val goal: Float, val then: Stay) : Act

        class Fall(val from: Float, val then: Stay) : Act

        object Held : Act
    }

    private var act: Act = Act.Stay(Move.Idle, 2.4f)
    private var time = 0f

    /** True while he hangs where the user has let go of him. */
    private var isParked = false

    /**
     * @param mayRoam false if he should not move around by himself
     * @param staysPut true if he stays wherever the user lets go of him, also in the middle of the screen
     */
    fun update(seconds: Float, ground: Ground, mayRoam: Boolean, staysPut: Boolean = false) {
        time += seconds
        if (x < 0) {
            x = ground.width * 0.5f
            feet = ground.floor.toFloat()
        }
        val now = act
        isParked = isParked && staysPut && feet <= ground.floor
        if (now is Act.Stay && !isParked && abs(feet - ground.floor) > 1f) {
            // The keyboard came or went. He is down at once, or up in smoke.
            if (feet < ground.floor) start(Act.Fall(feet, now)) else vanish(x, Act.Stay(Move.Idle, 2f))
        }
        var breeze = 0f
        when (val act = act) {
            is Act.Stay -> {
                move = act.move
                if (time > act.seconds && !isTalking) {
                    isStunned = false
                    if (mayRoam) next(ground) else start(Act.Stay(Move.Idle, 5f))
                }
            }
            is Act.Vanish -> {
                if (time < SMOKE) {
                    isThere = time < HIDDEN
                } else {
                    x = act.goal
                    feet = ground.floor.toFloat()
                    isThere = true
                    // He looks to where there is more room.
                    isMirrored = x < ground.width * 0.45f
                    move = act.then.move
                    onPoof()
                    start(act.then)
                }
            }
            is Act.Fall -> {
                move = if (isStunned) Move.Dizzy else Move.Idle
                val f = (time / FALL).coerceIn(0f, 1f)
                feet = act.from + (ground.floor - act.from) * f * f
                breeze = -0.5f * f
                if (f >= 1f) start(act.then)
            }
            Act.Held -> move = if (isStunned) Move.Dizzy else Move.Idle
        }
        x = x.coerceIn(0f, ground.width.toFloat())
        wind += (breeze + pulled - wind) * (seconds * 6).coerceAtMost(1f)
        pulled *= (1 - seconds * 5).coerceAtLeast(0f)
    }

    /** How hard the user pulls him to one side. */
    private var pulled = 0f

    private fun next(ground: Ground) {
        val edge = ground.width * 0.12f
        val goal = edge + random.nextFloat() * (ground.width - 2 * edge)
        when (random.nextInt(100)) {
            in 0..34 -> quietly(Act.Stay(Move.Idle, 4f + random.nextFloat() * 6))
            in 35..54 -> quietly(Act.Stay(Move.Spin, 3.5f + random.nextFloat() * 2))
            in 55..69 -> vanish(goal, Act.Stay(Move.Crouch, 3.5f + random.nextFloat() * 3))
            in 70..79 -> vanish(goal, Act.Stay(Move.Throw, 1f))
            in 80..89 -> if (clips() > 0) {
                clip = random.nextInt(clips())
                vanish(goal, Act.Stay(Move.Clip, CLIP))
            } else {
                vanish(goal, Act.Stay(Move.Spin, 3f))
            }
            else -> vanish(goal, Act.Stay(Move.Idle, 4f + random.nextFloat() * 4))
        }
    }

    /** Goes on with something else. If that is another drawing, he changes in the smoke. */
    private fun quietly(then: Act.Stay) = if (move.isStanding == then.move.isStanding) start(then) else vanish(x, then)

    private val Move.isStanding get() = this == Move.Idle || this == Move.Spin || this == Move.Dizzy

    private fun vanish(goal: Float, then: Act.Stay) {
        onPoof()
        start(Act.Vanish(goal, then))
    }

    private fun start(next: Act) {
        act = next
        time = 0f
        isThere = true
    }

    /** The clip has come to its end. */
    fun clipIsOver() {
        if ((act as? Act.Stay)?.move == Move.Clip) vanish(x, Act.Stay(Move.Idle, 3f))
    }

    // --- The user's hand ---

    fun grab() {
        if (!move.isStanding) onPoof()
        start(Act.Held)
    }

    fun drag(byX: Float, byY: Float) {
        x += byX
        feet += byY
        pulled = (pulled - byX / 60f).coerceIn(-1f, 1f)
    }

    /** Falls down from where he is, unless he is to stay there. */
    fun letGo() {
        isParked = true
        if (act == Act.Held) start(Act.Stay(if (isStunned) Move.Dizzy else Move.Idle, 2f))
    }

    /** Sees stars for a while, and can be carried off to his cage. */
    fun stun() {
        if (!move.isStanding) onPoof()
        isStunned = true
        start(Act.Stay(Move.Dizzy, STUNNED))
    }

    /** The user has tapped him. */
    fun greet() {
        if (act is Act.Stay) quietly(Act.Stay(Move.Spin, 2.4f))
    }

    companion object {
        /** In seconds. */
        const val STUNNED = 7f

        /** The longest that one of the user's clips may play. */
        const val CLIP = 12f
        private const val SMOKE = 0.45f
        private const val HIDDEN = 0.10f
        private const val FALL = 0.45f
    }
}
