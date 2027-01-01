/*
 * The rules by which mouth shapes flow into each other come from "talking-avatar" (https://github.com/interviewflowai/talking-avatar),
 * which follows JALI (Edwards et al., SIGGRAPH 2016). Copyright (c) 2026 InterviewFlowAI, MIT License.
 */
package com.example.avatar

import kotlin.math.max

/** The fifteen mouth shapes that Oculus defined. The lights on the ninja's mask have a picture for each of them: see [MouthLook]. */
enum class Viseme {
    sil, PP, FF, TH, DD, kk, CH, SS, nn, RR, aa, E, I, O, U
}

/** What the mouth does during a whole sound. Ask it again for every picture. */
class Mouth(private val events: List<MouthEvent>) : LipTrack {
    private class Segment(val viseme: Viseme, val start: Double, var end: Double, var isLipHeavy: Boolean, val level: Double)

    private class Item(var viseme: Viseme, val millis: Double, val isTongueOnly: Boolean, var isLipHeavy: Boolean, var level: Double = 1.0)

    private val segments = build()

    private fun build(): List<Segment> {
        val items = events.map { Item(SHAPES.getOrElse(it.id) { Viseme.sil }, it.millis, it.id in TONGUE_ONLY, it.id in LIP_HEAVY) }
        fun blocks(i: Int) = items[i].viseme == Viseme.sil || items[i].viseme in CLOSURES
        // A sound of the tongue alone wears the lips of its neighbour, with the jaw almost shut.
        items.forEachIndexed { i, item ->
            if (!item.isTongueOnly) return@forEachIndexed
            val after = (i + 1 until items.size).takeWhile { items[it].millis - item.millis <= LOOK && !blocks(it) }.firstOrNull { !items[it].isTongueOnly }
            val source = after ?: (i - 1 downTo 0).takeWhile { item.millis - items[it].millis <= LOOK && !blocks(it) }.firstOrNull { !items[it].isTongueOnly }
            if (source != null) {
                item.viseme = items[source].viseme
                item.isLipHeavy = items[source].isLipHeavy
                item.level = NARROW_JAW
            }
        }
        val out = mutableListOf<Segment>()
        items.forEachIndexed { i, item ->
            val end = items.getOrNull(i + 1)?.millis ?: Double.POSITIVE_INFINITY
            val last = out.lastOrNull()
            if (last != null && last.viseme == item.viseme && last.level == item.level) {
                last.end = end
                last.isLipHeavy = last.isLipHeavy || item.isLipHeavy
            } else {
                out += Segment(item.viseme, item.millis, end, item.isLipHeavy, item.level)
            }
        }
        return out
    }

    private fun strength(segment: Segment, t: Double): Double {
        val ramp = if (segment.isLipHeavy) SLOW_ONSET else ONSET
        val holdEnd = segment.start + HOLD * (segment.end - segment.start)
        return when {
            t < segment.start -> smooth((t - (segment.start - ramp)) / ramp)
            t <= holdEnd -> 1.0
            else -> smooth(1 - (t - holdEnd) / ramp)
        }
    }

    /** In the order of [Viseme]. */
    override fun at(millis: Double): FloatArray {
        val t = millis
        val out = DoubleArray(Viseme.entries.size)
        val open = mutableListOf<Pair<Segment, Double>>()
        var total = 0.0
        var closure = 0.0
        for (segment in segments) {
            if (segment.start - SLOW_ONSET > t) break
            val a = strength(segment, t)
            if (a <= 0) continue
            if (segment.viseme in CLOSURES) {
                val i = segment.viseme.ordinal
                out[i] = max(out[i], a * CLOSURE_LEVEL)
                closure = max(closure, a)
            } else {
                open += segment to a
                total += a
            }
        }
        // Shapes that overlap are mixed, and shut lips win over all of them.
        val scale = (1 - closure) / max(1.0, total)
        for ((segment, a) in open) {
            if (segment.viseme != Viseme.sil) out[segment.viseme.ordinal] += a * segment.level * LEVEL * scale
        }
        return FloatArray(out.size) { out[it].toFloat() }
    }

    companion object {
        /** By the model's own numbers. */
        private val SHAPES = listOf(Viseme.sil, Viseme.aa, Viseme.aa, Viseme.O, Viseme.E, Viseme.E, Viseme.I, Viseme.U, Viseme.O, Viseme.aa, Viseme.O, Viseme.aa, Viseme.kk, Viseme.RR, Viseme.nn, Viseme.SS, Viseme.CH, Viseme.TH, Viseme.FF, Viseme.DD, Viseme.kk, Viseme.PP)
        private val TONGUE_ONLY = setOf(12, 14, 19, 20)
        private val LIP_HEAVY = setOf(7, 8, 10, 16)
        private val CLOSURES = setOf(Viseme.PP, Viseme.FF)

        // In milliseconds.
        private const val ONSET = 80.0
        private const val SLOW_ONSET = 95.0
        private const val LOOK = 250.0

        private const val HOLD = 0.7
        private const val NARROW_JAW = 0.25
        private const val LEVEL = 0.78
        private const val CLOSURE_LEVEL = 0.9

        private fun smooth(x: Double) = if (x <= 0) 0.0 else if (x >= 1) 1.0 else x * x * (3 - 2 * x)
    }
}
