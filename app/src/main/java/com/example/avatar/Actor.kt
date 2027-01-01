package com.example.avatar

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** What the ninja can do. The names are those of the movements in his model. */
enum class Move(val isLoop: Boolean = true, val showsStar: Boolean = false) {
    Idle, Talk, Think,
    Wave(isLoop = false),
    Jacks, Pushups,
    Spin(showsStar = true),
    Throw(isLoop = false, showsStar = true),
    Run,
    Flip(isLoop = false),
    Hang, Zen, Dizzy, Bars,
    Land(isLoop = false),
}

/** How he feels. It shows in his brows, his eyes and his mouth. */
enum class Mood(val face: Map<String, Float>) {
    Calm(mapOf("browInnerUp" to 0.08f)),
    Happy(mapOf("mouthSmile" to 0.55f, "browUp" to 0.25f, "eyeSquint" to 0.15f)),
    Sly(mapOf("mouthSmile" to 0.35f, "browDown" to 0.35f, "eyeSquint" to 0.45f)),
    Thinking(mapOf("browInnerUp" to 0.5f, "mouthFrown" to 0.15f)),
    Kind(mapOf("browInnerUp" to 0.55f, "mouthSmile" to 0.18f)),
    Startled(mapOf("browUp" to 1f, "eyeWide" to 1f)),
}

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

    /** Where he looks, in radians to his left and up. */
    var gaze = 0f to 0f
        private set

    /** True while a voice is sounding. */
    var isSpeaking = false

    private var then = Move.Idle
    private val face = mutableMapOf<String, Float>()
    private var clock = 0f
    private var blinkAt = 2f
    private var blink = 0f
    private var lookAt = 1.5f
    private var goal = 0f to 0f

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
            lookAt = clock + between(0.8f, 3.2f)
            // Mostly at the user.
            goal = if (random.nextInt(3) > 0) 0f to 0f else between(-0.30f, 0.30f) to between(-0.14f, 0.12f)
        }
        // Eyes jump.
        val f = (seconds * 18).coerceAtMost(1f)
        gaze = gaze.first + (goal.first - gaze.first) * f to gaze.second + (goal.second - gaze.second) * f
    }

    /** How much of every shape his face makes, with this mouth. */
    fun shapes(mouth: FloatArray?): Map<String, Float> {
        val out = face.toMutableMap()
        val shut = sin(PI * (blink / BLINK)).toFloat().coerceIn(0f, 1f)
        out["eyeBlinkLeft"] = shut
        out["eyeBlinkRight"] = shut
        if (mouth == null) return out
        val open = mouth.sum().coerceAtMost(1f)
        // A wide smile and a round mouth do not go together.
        for (name in listOf("mouthSmile", "mouthFrown")) out[name] = (out[name] ?: 0f) * (1 - 0.7f * open)
        for (viseme in Viseme.entries) out[viseme.morph] = mouth[viseme.ordinal]
        // The brows go along with what he says.
        out["browUp"] = ((out["browUp"] ?: 0f) + 0.28f * open * (0.5f + 0.5f * sin(clock * 2.1f))).coerceAtMost(1f)
        return out
    }

    private fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)

    private companion object {
        /** In seconds. */
        const val FADE = 0.22f
        const val BLINK = 0.19f
        val FACES = Mood.entries.flatMap { it.face.keys }.distinct()
    }
}
