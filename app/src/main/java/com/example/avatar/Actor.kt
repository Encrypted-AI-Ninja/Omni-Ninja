package com.example.avatar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * What the ninja does. He is never bent into a pose that nobody has drawn: each of these shows one of the user's own drawings.
 *
 * @property headRoom how freely he may turn his head meanwhile, from 0 to 1
 */
enum class Move(val isLoop: Boolean = true, val headRoom: Float = 1f) {
    Idle,

    /** His low stance. */
    Crouch,

    /** The throwing star turns on his finger. */
    Spin(headRoom = 0.6f),

    /** Out of the low stance. */
    Throw(isLoop = false, headRoom = 0.3f),

    /** He sees stars. */
    Dizzy(headRoom = 0.4f),

    /** One of the user's own clips plays in his place. */
    Clip,
}

/** How he feels. It shows in his brows and his eyes, and in how he holds his head. */
enum class Mood(val face: Map<String, Float>) {
    Calm(emptyMap()),
    Happy(mapOf("browUp" to 0.55f, "eyeSquint" to 0.25f)),
    Sly(mapOf("browDown" to 0.5f, "eyeSquint" to 0.5f)),
    Thinking(mapOf("browInner" to 0.35f, "browUp" to 0.25f, "eyeSquint" to 0.1f)),
    Kind(mapOf("browInner" to 0.60f, "browUp" to 0.25f)),
    Startled(mapOf("browUp" to 1f, "browInner" to 0.3f, "eyeWide" to 1f)),
}

/** How his head is turned, in radians: to his left, up, and leaning to his right shoulder. */
data class HeadTurn(val aside: Float = 0f, val up: Float = 0f, val lean: Float = 0f)

/** Plays the ninja: what he does, where he looks, and what his face says. Knows nothing of how he is drawn. */
class Actor(private val random: Random = Random.Default) {
    var move = Move.Idle
        private set

    /** In seconds since the movement began. */
    var time = 0f
        private set

    var mood = Mood.Calm

    /** Where he looks within his head, in radians to his left and up. */
    var gaze = 0f to 0f
        private set

    /** What he does with his head on top of the movement. It is never the same twice. */
    var head = HeadTurn()
        private set

    /** True while a voice is sounding. */
    var isSpeaking = false

    /** He holds his head still, and no move of his goes on. */
    var isCalm = false

    private var then = Move.Idle

    /** How much his brows go along with his voice. */
    private var talk = 0f
    private val face = mutableMapOf<String, Float>()
    private var clock = 0f
    private var blinkAt = 2f
    private var blink = 0f
    private var lookAt = 1.5f
    private var held = HeadTurn()
    private var headGoal = HeadTurn()
    private var headSpeed = HeadTurn()

    /** What he looks at: the user, or whatever is where his head turns to. */
    private var sight = 0f to 0f

    /** @param next what he does after a movement that ends by itself */
    fun play(new: Move, next: Move = Move.Idle) {
        then = next
        if (new == move && new.isLoop) return
        move = new
        time = 0f
    }

    fun update(seconds: Float) {
        clock += seconds
        time += seconds
        if (!move.isLoop && time > THROW) play(then)
        talk += ((if (isSpeaking) 1f else 0f) - talk) * (seconds * 7).coerceAtMost(1f)
        blinkNow(seconds)
        lookAround(seconds)
        for (name in FACES) {
            val wanted = mood.face[name] ?: 0f
            face[name] = (face[name] ?: 0f).let { it + (wanted - it) * (seconds * 5).coerceAtMost(1f) }
        }
    }

    private fun blinkNow(seconds: Float) {
        if (clock >= blinkAt) {
            blink = BLINK
            // Who speaks, blinks more often. Sometimes it is a double.
            blinkAt = clock + if (random.nextInt(6) == 0) 0.32f else if (isSpeaking) between(1.6f, 4f) else between(2.2f, 6f)
        }
        blink = (blink - seconds).coerceAtLeast(0f)
    }

    private fun lookAround(seconds: Float) {
        if (isCalm) {
            held = HeadTurn()
            head = held
            gaze = 0f to 0f
            time = 0f
            return
        }
        if (clock >= lookAt) {
            lookAt = clock + if (isSpeaking) between(0.8f, 2.4f) else between(1.2f, 4f)
            headGoal = newDirection()
            // Half of the time he keeps an eye on the user, out of the corner of it if need be.
            sight = if (random.nextBoolean()) 0f to 0f else headGoal.aside * 1.25f to headGoal.up * 1.25f
        }
        // His head swings over softly.
        val room = move.headRoom
        fun swing(at: Float, speed: Float, to: Float): Pair<Float, Float> {
            val new = (speed + (to * room - at) * STIFF * seconds) / (1 + 2 * sqrt(STIFF) * seconds + STIFF * seconds * seconds)
            return at + new * seconds to new
        }
        val (aside, asideSpeed) = swing(held.aside, headSpeed.aside, headGoal.aside)
        val (up, upSpeed) = swing(held.up, headSpeed.up, headGoal.up)
        val (lean, leanSpeed) = swing(held.lean, headSpeed.lean, headGoal.lean)
        held = HeadTurn(aside, up, lean)
        head = if (move == Move.Dizzy) HeadTurn(aside, up + 0.05f * cos(clock * 2.4f), lean + 0.13f * sin(clock * 2.4f)) else held
        headSpeed = HeadTurn(asideSpeed, upSpeed, leanSpeed)
        // Eyes jump ahead, and come back to the middle while the head follows.
        val f = (seconds * 18).coerceAtMost(1f)
        val to = (sight.first * room - head.aside).coerceIn(-0.34f, 0.34f) to (sight.second * room - head.up).coerceIn(-0.20f, 0.20f)
        gaze = gaze.first + (to.first - gaze.first) * f to gaze.second + (to.second - gaze.second) * f
    }

    /** Somewhere else than now. */
    private fun newDirection(): HeadTurn {
        // Who speaks to somebody does not look away so far.
        val wide = if (isSpeaking) 0.34f else HEAD_ASIDE
        // Every now and then he looks straight at the user, but with his head at a slant.
        if (random.nextInt(5) == 0) return HeadTurn(between(-0.1f, 0.1f), between(-0.08f, 0.10f), between(0.07f, HEAD_LEAN) * if (random.nextBoolean()) 1 else -1)
        var aside: Float
        do aside = between(-wide, wide) while (abs(aside - headGoal.aside) < 0.16f)
        return HeadTurn(aside, between(-HEAD_UP, HEAD_UP), between(-HEAD_LEAN, HEAD_LEAN))
    }

    private val shut get() = sin(PI * (blink / BLINK)).toFloat().coerceIn(0f, 1f)

    private fun now(feature: String) = face[feature] ?: 0f

    fun eyes(): EyeLook {
        // His brows go along with what he says.
        val along = talk * 0.32f * (0.5f + 0.5f * sin(clock * 2.1f))
        // He winks when he is up to something.
        val wink = if (mood == Mood.Sly && blink > 0f) 0f else shut
        val isDizzy = move == Move.Dizzy
        return EyeLook(
            shut, wink, now("eyeWide"), if (isDizzy) 0.9f else now("eyeSquint"), (now("browUp") + along).coerceAtMost(1f), now("browDown"), if (isDizzy) 0.9f else now("browInner"),
            if (isDizzy) 0.2f * sin(clock * 5f) else gaze.first, if (isDizzy) 0.1f * cos(clock * 5f) else gaze.second,
        )
    }

    private fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)

    private companion object {
        /** In seconds. */
        const val THROW = 1.1f
        const val BLINK = 0.19f

        /** How far he turns his head, in radians. */
        const val HEAD_ASIDE = 0.46f
        const val HEAD_UP = 0.20f
        const val HEAD_LEAN = 0.15f

        /** How quickly his head swings over. */
        const val STIFF = 60f
        val FACES = Mood.entries.flatMap { it.face.keys }.distinct()
    }
}
