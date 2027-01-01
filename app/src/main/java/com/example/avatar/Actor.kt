package com.example.avatar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * What the ninja can do. The names are those of the movements in his model.
 *
 * @property headRoom how freely he may turn his head meanwhile, from 0 to 1. Some movements need it where it is.
 */
enum class Move(val isLoop: Boolean = true, val showsStar: Boolean = false, val headRoom: Float = 1f) {
    Idle, Talk, Think,
    Wave(isLoop = false),
    Jacks(headRoom = 0.7f),
    Pushups(headRoom = 0.7f),
    Spin(showsStar = true, headRoom = 0.5f),
    Throw(isLoop = false, showsStar = true, headRoom = 0.2f),
    Run,
    Flip(isLoop = false, headRoom = 0f),
    Hang,
    Zen(headRoom = 0.45f),
    Dizzy(headRoom = 0.3f),
    Bars(headRoom = 0.6f),
    Land(isLoop = false),
}

/** How he feels. It shows in his brows, his eyes and his mouth. */
enum class Mood(val face: Map<String, Float>) {
    Calm(mapOf("smile" to 0.75f, "glow" to 0.5f)),
    Happy(mapOf("smile" to 1f, "browUp" to 0.45f, "eyeSquint" to 0.15f, "glow" to 0.6f)),
    Sly(mapOf("smile" to 0.45f, "smirk" to 0.9f, "browDown" to 0.4f, "eyeSquint" to 0.5f, "glow" to 0.7f)),
    Thinking(mapOf("browInner" to 0.35f, "browUp" to 0.2f, "frown" to 0.2f, "glow" to 0.4f)),
    Kind(mapOf("browInner" to 0.55f, "browUp" to 0.2f, "smile" to 0.6f, "glow" to 0.4f)),
    Startled(mapOf("browUp" to 1f, "browInner" to 0.3f, "eyeWide" to 1f, "glow" to 0.9f)),
}

/** How his head is turned, in radians: to his left, up, and leaning to his right shoulder. */
data class HeadTurn(val aside: Float = 0f, val up: Float = 0f, val lean: Float = 0f)

/** Plays the ninja: which movement runs, how it flows into the next one, and what his face does. Knows nothing of 3D. */
class Actor(private val random: Random = Random.Default, private val lengthOf: (Move) -> Float = { 2f }) {
    var move = Move.Idle
        private set

    /** In seconds since the movement began. */
    var time = 0f
        private set

    /** The movement before, as long as it still shows through. */
    var last: Move? = null
        private set
    var lastTime = 0f
        private set

    /** From 0 to 1: how far the new movement has taken over. */
    var blend = 1f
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

    private var then = Move.Idle
    private val face = mutableMapOf<String, Float>()
    private var clock = 0f
    private var blinkAt = 2f
    private var blink = 0f
    private var lookAt = 1.5f
    private var headGoal = HeadTurn()
    private var headSpeed = HeadTurn()

    /** What he looks at: the user, or whatever is where his head turns to. */
    private var sight = 0f to 0f

    /** @param next what he does after a movement that ends by itself */
    fun play(new: Move, next: Move = Move.Idle) {
        then = next
        if (new == move && new.isLoop) return
        last = move
        lastTime = time
        move = new
        time = 0f
        blend = 0f
    }

    fun update(seconds: Float) {
        clock += seconds
        time += seconds
        lastTime += seconds
        if (blend < 1f) blend = (blend + seconds / FADE).coerceAtMost(1f)
        if (blend == 1f) last = null
        if (!move.isLoop && time > lengthOf(move) - FADE) play(then)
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
        val (aside, asideSpeed) = swing(head.aside, headSpeed.aside, headGoal.aside)
        val (up, upSpeed) = swing(head.up, headSpeed.up, headGoal.up)
        val (lean, leanSpeed) = swing(head.lean, headSpeed.lean, headGoal.lean)
        head = HeadTurn(aside, up, lean)
        headSpeed = HeadTurn(asideSpeed, upSpeed, leanSpeed)
        // Eyes jump ahead, and come back to the middle while the head follows.
        val f = (seconds * 18).coerceAtMost(1f)
        val to = (sight.first * room - head.aside).coerceIn(-0.34f, 0.34f) to (sight.second * room - head.up).coerceIn(-0.20f, 0.20f)
        gaze = gaze.first + (to.first - gaze.first) * f to gaze.second + (to.second - gaze.second) * f
    }

    /** Somewhere else than now. */
    private fun newDirection(): HeadTurn {
        // Who speaks to somebody does not look away so far.
        val wide = if (isSpeaking) 0.5f else HEAD_ASIDE
        // Every now and then he looks straight at the user, but with his head at a slant.
        if (random.nextInt(5) == 0) return HeadTurn(between(-0.1f, 0.1f), between(-0.08f, 0.10f), between(0.10f, HEAD_LEAN) * if (random.nextBoolean()) 1 else -1)
        var aside: Float
        do aside = between(-wide, wide) while (abs(aside - headGoal.aside) < 0.25f)
        return HeadTurn(aside, between(-HEAD_UP, HEAD_UP), between(-HEAD_LEAN, HEAD_LEAN))
    }

    private val shut get() = sin(PI * (blink / BLINK)).toFloat().coerceIn(0f, 1f)

    private fun now(feature: String) = face[feature] ?: 0f

    /** @param mouth in the order of [Viseme], or null while he says nothing */
    fun eyes(mouth: FloatArray?): EyeLook {
        // The brows go along with what he says.
        val along = (mouth?.sum() ?: 0f).coerceAtMost(1f) * 0.28f * (0.5f + 0.5f * sin(clock * 2.1f))
        // He winks when he is up to something.
        val wink = if (mood == Mood.Sly && blink > 0f) 0f else shut
        return EyeLook(shut, wink, now("eyeWide"), now("eyeSquint"), (now("browUp") + along).coerceAtMost(1f), now("browDown"), now("browInner"), gaze.first, gaze.second, glow = (now("glow") + (mouth?.sum() ?: 0f).coerceAtMost(1f) * 0.4f).coerceAtMost(1f))
    }

    fun mouth(mouth: FloatArray?) = MouthLook.of(mouth, now("smile") - now("frown"), now("smirk"))

    private fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)

    private companion object {
        /** In seconds. */
        const val FADE = 0.22f
        const val BLINK = 0.19f

        /** How far he turns his head, in radians. */
        const val HEAD_ASIDE = 0.72f
        const val HEAD_UP = 0.30f
        const val HEAD_LEAN = 0.26f

        /** How quickly his head swings over. */
        const val STIFF = 60f
        val FACES = Mood.entries.flatMap { it.face.keys }.distinct()
    }
}
