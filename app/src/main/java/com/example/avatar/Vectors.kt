package com.example.avatar

import kotlin.math.abs
import kotlin.math.sqrt

/** A place or a direction. */
data class Vec(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y, z - o.z)

    operator fun times(f: Float) = Vec(x * f, y * f, z * f)

    infix fun dot(o: Vec) = x * o.x + y * o.y + z * o.z

    infix fun cross(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    val length get() = sqrt(this dot this)

    fun unit() = length.let { if (it < 1e-6f) Vec(0f, -1f, 0f) else this * (1 / it) }

    companion object {
        val Zero = Vec(0f, 0f, 0f)
    }
}

/** A turn in space. */
data class Turn(val x: Float, val y: Float, val z: Float, val w: Float) {
    /** First [o], then this one. */
    operator fun times(o: Turn) = Turn(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    fun back() = Turn(-x, -y, -z, w)

    operator fun times(v: Vec): Vec {
        val q = Vec(x, y, z)
        val t = (q cross v) * 2f
        return v + t * w + (q cross t)
    }

    /** As a matrix, column by column, the way the 3D engine wants it. */
    fun matrix(at: Vec, out: FloatArray = FloatArray(16)): FloatArray {
        out[0] = 1 - 2 * (y * y + z * z); out[1] = 2 * (x * y + z * w); out[2] = 2 * (x * z - y * w); out[3] = 0f
        out[4] = 2 * (x * y - z * w); out[5] = 1 - 2 * (x * x + z * z); out[6] = 2 * (y * z + x * w); out[7] = 0f
        out[8] = 2 * (x * z + y * w); out[9] = 2 * (y * z - x * w); out[10] = 1 - 2 * (x * x + y * y); out[11] = 0f
        out[12] = at.x; out[13] = at.y; out[14] = at.z; out[15] = 1f
        return out
    }

    companion object {
        val None = Turn(0f, 0f, 0f, 1f)

        fun around(axis: Vec, radians: Float): Turn {
            val s = kotlin.math.sin(radians / 2)
            val a = axis.unit()
            return Turn(a.x * s, a.y * s, a.z * s, kotlin.math.cos(radians / 2))
        }

        /** The shortest turn from one direction to another. */
        fun between(from: Vec, to: Vec): Turn {
            val a = from.unit()
            val b = to.unit()
            val d = a dot b
            if (d < -0.9999f) return around(a cross (if (abs(a.x) < 0.9f) Vec(1f, 0f, 0f) else Vec(0f, 1f, 0f)), Math.PI.toFloat())
            val c = a cross b
            val length = sqrt((c dot c) + (1 + d) * (1 + d))
            return Turn(c.x / length, c.y / length, c.z / length, (1 + d) / length)
        }

        /** The turn in a matrix without any stretching. */
        fun of(m: FloatArray): Turn {
            val trace = m[0] + m[5] + m[10]
            return when {
                trace > 0 -> sqrt(trace + 1f).let { s -> Turn((m[6] - m[9]) / (2 * s), (m[8] - m[2]) / (2 * s), (m[1] - m[4]) / (2 * s), s / 2) }
                m[0] > m[5] && m[0] > m[10] -> sqrt(1f + m[0] - m[5] - m[10]).let { s -> Turn(s / 2, (m[1] + m[4]) / (2 * s), (m[8] + m[2]) / (2 * s), (m[6] - m[9]) / (2 * s)) }
                m[5] > m[10] -> sqrt(1f + m[5] - m[0] - m[10]).let { s -> Turn((m[1] + m[4]) / (2 * s), s / 2, (m[6] + m[9]) / (2 * s), (m[8] - m[2]) / (2 * s)) }
                else -> sqrt(1f + m[10] - m[0] - m[5]).let { s -> Turn((m[8] + m[2]) / (2 * s), (m[6] + m[9]) / (2 * s), s / 2, (m[1] - m[4]) / (2 * s)) }
            }
        }
    }
}
