package com.example.avatar

import android.graphics.Matrix
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** What is round about a head that was drawn from the front: where its middle is, how far it reaches to each side, and how deep it is. */
class HeadShape(val middleX: Float, val middleY: Float, val wide: Float, val high: Float, val deep: Float, val neckX: Float, val neckY: Float, val chinY: Float)

/**
 * Turns the flat drawing of a head as if it was round. Every place of it gets a depth, is turned in space, and comes back to the paper.
 * Everything on the head asks here where it belongs, so that eyes, brows and the lines of his voice stay exactly where they are drawn.
 *
 * @param jaw from 0 to 1: how far his chin moves the cloth of the mask
 */
class HeadWarp(private val shape: HeadShape, turn: HeadTurn, private val jaw: Float = 0f) {
    private val sinAside = sin(turn.aside)
    private val cosAside = cos(turn.aside)
    private val sinUp = sin(turn.up)
    private val cosUp = cos(turn.up)
    private val sinLean = sin(turn.lean)
    private val cosLean = cos(turn.lean)

    /**
     * Where a place of the drawing is now.
     *
     * @param out takes x at [at] and y behind it
     * @param depth how far in front of his neck it is. Without it, it lies on his head.
     */
    fun place(x: Float, y: Float, out: FloatArray, at: Int = 0, depth: Float = Float.NaN) {
        val across = (x - shape.middleX) / shape.wide
        val down = (y - shape.middleY) / shape.high
        val z = if (depth.isNaN()) shape.deep * max(-0.15f, 1 - across * across - down * down) else depth
        val sunk = y + jaw * CHIN * smooth((y - shape.chinY) / 26)
        // To the side, and then up.
        val x0 = x - shape.neckX
        val y0 = sunk - shape.neckY
        val x1 = x0 * cosAside + z * sinAside
        val z1 = z * cosAside - x0 * sinAside
        val y1 = y0 * cosUp - z1 * sinUp
        val z2 = z1 * cosUp + y0 * sinUp
        val near = EYE / (EYE - z2)
        // His head leans to his right, which is on the left of the paper.
        out[at] = shape.neckX + (x1 * cosLean + y1 * sinLean) * near
        out[at + 1] = shape.neckY + (y1 * cosLean - x1 * sinLean) * near
    }

    private val from = FloatArray(6)
    private val to = FloatArray(6)

    /** How a small piece around this place is moved, turned and squeezed. */
    fun near(x: Float, y: Float, size: Float, out: Matrix): Matrix {
        from[0] = x; from[1] = y; from[2] = x + size; from[3] = y; from[4] = x; from[5] = y + size
        for (i in 0..4 step 2) place(from[i], from[i + 1], to, i)
        out.setPolyToPoly(from, 0, to, 0, 3)
        return out
    }

    private fun smooth(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    companion object {
        /** How far the chin sinks, and how far the user's eye is away. In dots of the sheet. */
        private const val CHIN = 3.2f
        private const val EYE = 1_500f

        val Spiky = HeadShape(277f, 126f, 92f, 122f, 58f, 277f, 204f, 176f)
        val Hooded = HeadShape(203f, 130f, 80f, 108f, 54f, 203f, 222f, 188f)
    }
}
