package com.example.avatar

import com.example.voice.Sound
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** What the mouth does while a sound plays. */
interface LipTrack {
    /** How much of each [Viseme] the mouth makes [millis] into the sound. */
    fun at(millis: Double): FloatArray
}

/**
 * The eight mouths that cartoons have used for a hundred years, and X for a mouth at rest. Rhubarb Lip Sync names them the same way.
 * Much coarser than [Mouth], and almost free.
 */
enum class MouthShape(private vararg val mix: Pair<Viseme, Float>) {
    A(Viseme.PP to 0.9f),
    B(Viseme.SS to 0.45f, Viseme.DD to 0.25f),
    C(Viseme.E to 0.65f),
    D(Viseme.aa to 0.75f),
    E(Viseme.O to 0.6f),
    F(Viseme.U to 0.8f),
    G(Viseme.FF to 0.85f),
    H(Viseme.nn to 0.6f),
    X(Viseme.sil to 0f),
    ;

    val weights = FloatArray(Viseme.entries.size).also { for ((viseme, share) in mix) it[viseme.ordinal] = share }
}

/** From this moment on the mouth has this shape. */
data class MouthCue(val millis: Int, val shape: MouthShape)

/** A ready list of shapes, such as the one that Rhubarb made for each quip while the app was built. */
class CueTrack(private val cues: List<MouthCue>) : LipTrack {
    /** The average of the moments around it, so that even very short shapes glide into each other. */
    override fun at(millis: Double): FloatArray {
        val out = FloatArray(Viseme.entries.size)
        for (i in BELL.indices) {
            val moment = millis + (i - BELL.size / 2) * STEP
            val weights = (cues.lastOrNull { it.millis <= moment }?.shape ?: MouthShape.X).weights
            for (v in out.indices) out[v] += BELL[i] * weights[v]
        }
        return out
    }

    private companion object {
        /** In milliseconds. */
        const val STEP = 9.0
        val BELL = FloatArray(11) { sin(PI * (it + 1) / 12).toFloat() }.let { all -> val sum = all.sum(); FloatArray(all.size) { all[it] / sum } }
    }
}

/**
 * Finds the eight shapes in a sound with a little arithmetic: how loud it is, how often it crosses zero, and where its energy lies.
 * For phones with less memory, and for the last hours of a battery.
 */
object EightShapes {
    private const val FRAME = 20

    fun hear(sound: Sound): CueTrack {
        val size = sound.rate * FRAME / 1000
        val frames = sound.samples.size / size
        val loud = FloatArray(frames) { rms(sound.samples, it * size, size) }
        val peak = max(loud.maxOrNull() ?: 0f, 0.02f)
        val shapes = (0 until frames).map { i -> shapeOf(sound, i * size, size, loud[i] / peak, isDip(loud, i, peak)) }.toMutableList()
        // A single odd frame makes the mouth twitch.
        for (i in 1 until shapes.size - 1) if (shapes[i - 1] == shapes[i + 1] && shapes[i] != MouthShape.A) shapes[i] = shapes[i - 1]
        val cues = mutableListOf<MouthCue>()
        shapes.forEachIndexed { i, shape -> if (cues.lastOrNull()?.shape != shape) cues += MouthCue(i * FRAME, shape) }
        cues += MouthCue(frames * FRAME, MouthShape.X)
        return CueTrack(cues)
    }

    /** Lips shut between two vowels: quiet for a moment, and loud on both sides. */
    private fun isDip(loud: FloatArray, i: Int, peak: Float): Boolean {
        val before = (1..4).maxOf { loud.getOrElse(i - it) { 0f } }
        val after = (1..4).maxOf { loud.getOrElse(i + it) { 0f } }
        return loud[i] < 0.16f * peak && before > 0.35f * peak && after > 0.35f * peak
    }

    private fun shapeOf(sound: Sound, from: Int, size: Int, level: Float, isDip: Boolean): MouthShape {
        if (isDip) return MouthShape.A
        if (level < 0.05f) return MouthShape.X
        val crossings = (from + 1 until from + size).count { (sound.samples[it] >= 0) != (sound.samples[it - 1] >= 0) }.toFloat() / size * sound.rate / 2
        // A hiss has no tone.
        if (crossings > 3_000) return if (level < 0.22f) MouthShape.G else MouthShape.B
        val low = energy(sound, from, size, 200, 450)
        val middle = energy(sound, from, size, 550, 1_100)
        val high = energy(sound, from, size, 1_600, 2_800)
        val all = low + middle + high + 1e-9f
        return when {
            middle / all > 0.50f && level > 0.35f -> MouthShape.D
            middle / all > 0.50f -> MouthShape.E
            high / all > 0.28f -> if (level > 0.45f) MouthShape.C else MouthShape.B
            middle / all > 0.28f -> if (level > 0.5f) MouthShape.C else MouthShape.H
            else -> if (level > 0.5f) MouthShape.E else MouthShape.F
        }
    }

    private fun rms(samples: ShortArray, from: Int, size: Int): Float {
        var sum = 0.0
        for (i in from until from + size) sum += (samples[i] / 32768.0).let { it * it }
        return sqrt(sum / size).toFloat()
    }

    /** How strong the tones between two heights are: a few probes instead of a whole transform. */
    private fun energy(sound: Sound, from: Int, size: Int, lowest: Int, highest: Int): Float {
        var total = 0.0
        val probes = 5
        for (p in 0 until probes) {
            val step = 2 * PI * (lowest + (highest - lowest) * p / (probes - 1.0)) / sound.rate
            val twice = 2 * cos(step)
            var s1 = 0.0
            var s2 = 0.0
            for (i in 0 until size) {
                val bell = sin(PI * i / size)
                val s = sound.samples[from + i] / 32768.0 * bell + twice * s1 - s2
                s2 = s1
                s1 = s
            }
            total += s1 * s1 + s2 * s2 - twice * s1 * s2
        }
        return (total / probes).toFloat()
    }
}
