package com.example.avatar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.exp
import kotlin.math.sin

/**
 * The five bars in front of his mouth. They only exist while he speaks: each of the fifteen mouth shapes has a picture of its own, they
 * flow into each other, and as soon as he is silent the mask is black again.
 */
class VoiceBars {
    private val now = FloatArray(COUNT)
    private var clock = 0f

    /** How tall each of them is, from 0 to 1, from left to right. */
    val levels: List<Float> get() = now.toList()

    val isVisible get() = now.any { it > GONE }

    /** @param mouth in the order of [Viseme], or null while he says nothing */
    fun update(seconds: Float, mouth: FloatArray?) {
        clock += seconds
        val goal = goalOf(mouth)
        for (i in now.indices) {
            val wanted = if (mouth == null) 0f else goal[i] * (0.9f + 0.1f * sin(clock * (17 + i * 3.1f) + i * 1.9f))
            // Quick up, and a little slower down. Gone within a blink once the voice has stopped.
            val speed = if (wanted > now[i]) 46f else if (mouth == null) 26f else 30f
            now[i] += (wanted - now[i]) * (1 - exp(-speed * seconds))
            if (wanted == 0f && now[i] < GONE) now[i] = 0f
        }
    }

    /**
     * Draws them where the mask is right now.
     *
     * @param scope in the places of the sheet
     */
    fun draw(scope: DrawScope, place: Place, warp: HeadWarp, color: Color) = with(scope) {
        if (!isVisible) return@with
        val corners = FloatArray(8)
        val bar = Path()
        for (i in now.indices) {
            val level = now[i]
            if (level <= GONE) continue
            val middle = place.x + (i - COUNT / 2) * place.step
            val half = place.high / 2 * level
            fun shape(wider: Float): Path {
                val w = place.wide / 2 + wider
                val h = half + wider
                warp.place(middle - w, place.y - h, corners, 0)
                warp.place(middle + w, place.y - h, corners, 2)
                warp.place(middle + w, place.y + h, corners, 4)
                warp.place(middle - w, place.y + h, corners, 6)
                bar.rewind()
                bar.moveTo(corners[0], corners[1])
                for (k in 2..6 step 2) bar.lineTo(corners[k], corners[k + 1])
                bar.close()
                return bar
            }
            // A thin shine on the cloth, and then the bar itself with hard edges.
            val clear = (level / 0.12f).coerceAtMost(1f)
            drawPath(shape(place.wide * 0.55f), color.copy(alpha = 0.13f * clear))
            drawPath(shape(place.wide * 0.22f), color.copy(alpha = 0.26f * clear))
            drawPath(shape(0f), lerp(color, Color.White, 0.35f * level).copy(alpha = clear))
        }
    }

    /** Where the bars are on a drawing, in dots of its sheet. */
    class Place(val x: Float, val y: Float, val wide: Float, val step: Float, val high: Float)

    companion object {
        const val COUNT = 5
        private const val GONE = 0.012f

        val Spiky = Place(x = 277.6f, y = 189f, wide = 2.9f, step = 5.6f, high = 21f)
        val Hooded = Place(x = 203.3f, y = 203f, wide = 3.1f, step = 6f, high = 22f)

        /** What the bars show for each mouth shape. Lips that close press them together, hissing lifts the outer ones, and vowels the middle. */
        val OF: Map<Viseme, FloatArray> = mapOf(
            Viseme.sil to floatArrayOf(0f, 0f, 0f, 0f, 0f),
            Viseme.PP to floatArrayOf(0.07f, 0.09f, 0.10f, 0.09f, 0.07f),
            Viseme.FF to floatArrayOf(0.34f, 0.18f, 0.12f, 0.18f, 0.34f),
            Viseme.TH to floatArrayOf(0.26f, 0.34f, 0.18f, 0.34f, 0.26f),
            Viseme.DD to floatArrayOf(0.22f, 0.42f, 0.30f, 0.42f, 0.22f),
            Viseme.kk to floatArrayOf(0.18f, 0.30f, 0.46f, 0.30f, 0.18f),
            Viseme.CH to floatArrayOf(0.46f, 0.38f, 0.28f, 0.38f, 0.46f),
            Viseme.SS to floatArrayOf(0.52f, 0.28f, 0.16f, 0.28f, 0.52f),
            Viseme.nn to floatArrayOf(0.14f, 0.22f, 0.34f, 0.22f, 0.14f),
            Viseme.RR to floatArrayOf(0.20f, 0.46f, 0.40f, 0.46f, 0.20f),
            Viseme.aa to floatArrayOf(0.52f, 0.86f, 1.00f, 0.86f, 0.52f),
            Viseme.E to floatArrayOf(0.48f, 0.72f, 0.66f, 0.72f, 0.48f),
            Viseme.I to floatArrayOf(0.60f, 0.50f, 0.40f, 0.50f, 0.60f),
            Viseme.O to floatArrayOf(0.28f, 0.74f, 0.92f, 0.74f, 0.28f),
            Viseme.U to floatArrayOf(0.12f, 0.44f, 0.74f, 0.44f, 0.12f),
        )

        /** The mixed picture for a mixed mouth. */
        internal fun goalOf(mouth: FloatArray?): FloatArray {
            val out = FloatArray(COUNT)
            if (mouth == null) return out
            val scale = 1 / maxOf(1f, mouth.sum())
            for (viseme in Viseme.entries) {
                val share = mouth[viseme.ordinal] * scale
                if (share > 0f) OF.getValue(viseme).forEachIndexed { i, level -> out[i] += level * share }
            }
            return out
        }
    }
}
