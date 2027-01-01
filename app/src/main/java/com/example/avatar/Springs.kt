package com.example.avatar

import kotlin.math.min
import kotlin.math.sin

/**
 * One end of the scarf or of the headband: a row of joints that swings behind the ninja, falls down and flies in the wind.
 *
 * @param rest where each joint is in the frame of the one before it. The last one is only the end of the cloth.
 */
class SpringChain(private val rest: List<Vec>, private val stiffness: Float, private val phase: Float) {
    private val points = Array(rest.size) { Vec.Zero }
    private val before = Array(rest.size) { Vec.Zero }
    private var isNew = true
    private var clock = 0f

    /** The turn of every joint in the frame of the one before it. */
    val turns = Array(rest.size - 1) { Turn.None }

    /**
     * @param root where the joint hangs, and how the body is turned there
     * @param wind what pulls at the cloth besides its weight, in metres per second squared
     * @param ball the cloth stays outside of this place: his back
     */
    fun move(seconds: Float, root: Vec, body: Turn, wind: Vec, ball: Vec, radius: Float) {
        val dt = min(seconds, 1 / 20f)
        clock += dt
        if (isNew) {
            isNew = false
            points[0] = root
            for (i in 1 until points.size) points[i] = points[i - 1] + body * rest[i]
            points.copyInto(before)
        }
        points[0] = root
        val gust = Vec(sin(clock * 1.7f + phase) * 0.9f, 0f, -0.9f + sin(clock * 2.3f + phase * 2) * 0.9f)
        val pull = (Vec(0f, -9.8f, 0f) + wind + gust) * (dt * dt)
        var goal = root
        var turn = body
        for (i in 1 until points.size) {
            val speed = (points[i] - before[i]) * DRAG
            before[i] = points[i]
            points[i] = points[i] + speed + pull
            // The cloth wants to keep its shape a little.
            goal = goal + turn * rest[i]
            points[i] = points[i] + (goal - points[i]) * (stiffness * (1 - i.toFloat() / points.size) * min(1f, dt * 60))
        }
        repeat(3) {
            for (i in 1 until points.size) {
                val out = points[i] - ball
                if (out.length < radius) points[i] = ball + (if (out.length < 1e-3f) Vec(0f, 0f, -1f) else out.unit()) * radius
                points[i] = points[i - 1] + (points[i] - points[i - 1]).unit() * rest[i].length
            }
        }
        for (i in turns.indices) {
            val world = Turn.between(turn * rest[i + 1], points[i + 1] - points[i]) * turn
            turns[i] = turn.back() * world
            turn = world
        }
    }

    /** Where the cloth ends. */
    val end get() = points.last()

    private companion object {
        /** How much of its speed the cloth keeps from picture to picture. */
        const val DRAG = 0.965f
    }
}
