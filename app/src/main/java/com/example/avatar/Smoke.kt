package com.example.avatar

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** A cloud of smoke that swells, rises and thins out, with a few sparks in it. Draws nothing while there is none. */
class Smoke(private val random: Random = Random.Default) {
    private class Puff(val x: Float, val y: Float, val speedX: Float, val speedY: Float, val size: Float, val grey: Int, val life: Float, val isSpark: Boolean)

    private val puffs = mutableListOf<Puff>()
    private var time = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val isVisible get() = puffs.isNotEmpty()

    fun poof() {
        time = 0f
        puffs.clear()
        repeat(26) {
            val angle = random.nextFloat() * 6.283f
            val force = 0.15f + random.nextFloat() * 0.55f
            puffs += Puff(0.5f + cos(angle) * 0.06f, 0.62f + sin(angle) * 0.10f, cos(angle) * force, sin(angle) * force * 0.9f - 0.10f, 0.16f + random.nextFloat() * 0.20f, 120 + random.nextInt(95), 0.55f + random.nextFloat() * 0.55f, false)
        }
        repeat(14) {
            val angle = random.nextFloat() * 6.283f
            val force = 0.6f + random.nextFloat() * 0.9f
            puffs += Puff(0.5f, 0.62f, cos(angle) * force, sin(angle) * force, 0.012f + random.nextFloat() * 0.014f, 0, 0.25f + random.nextFloat() * 0.35f, true)
        }
    }

    fun update(seconds: Float) {
        time += seconds
        puffs.removeAll { time > it.life }
    }

    /** In a picture that is [width] wide. */
    fun draw(canvas: Canvas, width: Float, height: Float) {
        for (puff in puffs) {
            val age = (time / puff.life).coerceIn(0f, 1f)
            val slow = 1 - (1 - age) * (1 - age)
            val x = (puff.x + puff.speedX * slow * 0.55f) * width
            val y = puff.y * height + puff.speedY * slow * 0.55f * width
            if (puff.isSpark) {
                paint.shader = null
                paint.color = ColorUtils.setAlphaComponent(SPARK, ((1 - age) * 255).toInt())
                canvas.drawCircle(x, y, puff.size * width, paint)
                continue
            }
            val size = puff.size * width * (0.45f + 1.0f * slow)
            val color = Color.rgb(puff.grey, puff.grey, (puff.grey * 1.04f).toInt().coerceAtMost(255))
            val alpha = ((1 - age) * (if (age < 0.12f) age / 0.12f else 1f) * 200).toInt()
            paint.shader = RadialGradient(x, y, size, ColorUtils.setAlphaComponent(color, alpha), ColorUtils.setAlphaComponent(color, 0), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, size, paint)
        }
    }

    private companion object {
        const val SPARK = 0xFF7CFFB2.toInt()
    }
}

/** Shows [Smoke] on top of the floating ninja. */
class SmokeView(context: Context) : View(context) {
    private val smoke = Smoke()

    fun poof() {
        smoke.poof()
        invalidate()
    }

    fun update(seconds: Float) {
        if (!smoke.isVisible) return
        smoke.update(seconds)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = smoke.draw(canvas, width.toFloat(), height.toFloat())
}

/** The glowing bars of Cage #13. Drawn in front of whoever sits in it. */
class CageView(context: Context) : View(context) {
    /** Brighter while the ninja is right above it. */
    var isOpenWide = false
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) = draw(canvas, paint, width.toFloat(), height.toFloat(), resources.displayMetrics.density, if (isOpenWide) 1.6f else 1f)

    companion object {
        private const val NEON = 0xFF2BFF88.toInt()

        fun draw(canvas: Canvas, paint: Paint, width: Float, height: Float, dp: Float, glow: Float) {
            val edge = 5 * dp
            val left = edge
            val right = width - edge
            val top = edge
            val bottom = height - edge
            paint.style = Paint.Style.FILL
            paint.color = 0x5507100C
            canvas.drawRoundRect(left, top, right, bottom, 6 * dp, 6 * dp, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            fun lit(draw: (Paint) -> Unit, width: Float) {
                for ((wide, alpha) in listOf(4.5f to 34, 2.6f to 70, 1f to 255)) {
                    paint.strokeWidth = width * wide
                    paint.color = ColorUtils.setAlphaComponent(if (wide == 1f) ColorUtils.blendARGB(NEON, Color.WHITE, 0.45f) else NEON, (alpha * glow).toInt().coerceAtMost(255))
                    draw(paint)
                }
            }
            val bars = (width / (13 * dp)).toInt().coerceIn(4, 12)
            for (i in 1 until bars) {
                val x = left + (right - left) * i / bars
                lit({ canvas.drawLine(x, top, x, bottom, it) }, 1.5f * dp)
            }
            lit({ canvas.drawRoundRect(left, top, right, bottom, 6 * dp, 6 * dp, it) }, 2f * dp)
            paint.style = Paint.Style.FILL
            paint.color = 0xF0101815.toInt()
            val w = 30 * dp
            val h = 14 * dp
            canvas.drawRoundRect(width / 2 - w / 2, top - 4 * dp, width / 2 + w / 2, top - 4 * dp + h, 3 * dp, 3 * dp, paint)
            paint.color = ColorUtils.blendARGB(NEON, Color.WHITE, 0.3f)
            paint.textSize = 10.5f * dp
            paint.textAlign = Paint.Align.CENTER
            paint.isFakeBoldText = true
            canvas.drawText("№13", width / 2, top - 4 * dp + h * 0.78f, paint)
        }
    }
}
