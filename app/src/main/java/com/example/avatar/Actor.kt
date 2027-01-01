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
    Calm(mapOf("browDown" to 0.25f, "smile" to 0.18f)),
    Happy(mapOf("smile" to 0.85f, "browUp" to 0.35f, "eyeSquint" to 0.15f)),
    Sly(mapOf("smile" to 0.30f, "smirk" to 0.9f, "browDown" to 0.55f, "eyeSquint" to 0.55f)),
    Thinking(mapOf("browInner" to 0.35f, "frown" to 0.25f)),
    Kind(mapOf("browInner" to 0.50f, "smile" to 0.45f)),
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

    private val shut get() = sin(PI * (blink / BLINK)).toFloat().coerceIn(0f, 1f)

    private fun now(feature: String) = face[feature] ?: 0f

    /** @param mouth in the order of [Viseme], or null while he says nothing */
    fun eyes(mouth: FloatArray?): EyeLook {
        // The brows go along with what he says.
        val along = (mouth?.sum() ?: 0f).coerceAtMost(1f) * 0.28f * (0.5f + 0.5f * sin(clock * 2.1f))
        // He winks when he is up to something.
        val wink = if (mood == Mood.Sly && blink > 0f) 0f else shut
        return EyeLook(shut, wink, now("eyeWide"), now("eyeSquint"), (now("browUp") + along).coerceAtMost(1f), now("browDown"), now("browInner"), gaze.first, gaze.second)
    }

    fun mouth(mouth: FloatArray?) = MouthLook.of(mouth, now("smile") - now("frown"), now("smirk"))

    private fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)

    private companion object {
        /** In seconds. */
        const val FADE = 0.22f
        const val BLINK = 0.19f
        val FACES = Mood.entries.flatMap { it.face.keys }.distinct()
    }
}
