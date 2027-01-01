package com.example.avatar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The eyes and brows of the spiky-haired ninja. The head itself is drawn with empty lids, and this puts the rest in front of them: the
 * white, the iris in the color of the light, his lashes and his brows, all from the same drawing. Places are those of the close-up of his
 * face, 640 in each direction. What is on the left there is on his right.
 */
internal class Eyes(private val art: NinjaArt) {
    private class Eye(
        val side: Float, val innerX: Float, val innerY: Float, val outerX: Float, val outerY: Float, val top: FloatArray, val low: FloatArray, val irisX: Float, val irisY: Float,
        val brow: String, val browX: Float, val browY: Float, val lash: String, val lashX: Float, val lashY: Float,
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 5f
        color = INK
    }
    private val path = Path()
    private val matrix = Matrix()
    private val piece = Matrix()
    private var iris: Bitmap? = null
    private var irisColor = 0

    /** Nothing of his eyes and brows may cover his hair or the headband. */
    private val skin = Path().apply {
        moveTo(SKIN[0], SKIN[1])
        for (i in 2 until SKIN.size step 2) lineTo(SKIN[i], SKIN[i + 1])
        close()
    }

    /** @param canvas in the places of the sheet */
    fun draw(canvas: Canvas, warp: HeadWarp, look: EyeLook, light: Int) {
        for (eye in EYES) {
            canvas.save()
            canvas.concat(warp.near(LEFT + eye.irisX * DOT, TOP + eye.irisY * DOT, 6f, piece))
            canvas.translate(LEFT, TOP)
            canvas.scale(DOT, DOT)
            canvas.clipPath(skin)
            draw(canvas, eye, if (eye.side < 0) look.blinkRight else look.blinkLeft, look, light)
            canvas.restore()
        }
    }

    private fun draw(canvas: Canvas, eye: Eye, blink: Float, look: EyeLook, light: Int) {
        // 0 is open, 1 is shut, and below 0 he opens it wide.
        val lid = min(1f, blink + look.squint * 0.34f - look.wide * 0.16f)
        val low = look.squint * 9
        fun falls(y: Float) = mix(y, 172f, lid)
        if (lid < 0.93f) {
            canvas.save()
            path.rewind()
            path.moveTo(eye.innerX, eye.innerY)
            path.cubicTo(eye.top[2], falls(eye.top[3]), eye.top[0], falls(eye.top[1]), eye.outerX, mix(eye.outerY, 148f, lid * 0.75f))
            path.quadTo(eye.low[4], eye.low[5] - low, eye.low[2], eye.low[3] - low)
            path.quadTo(eye.low[0], eye.low[1] - low, eye.innerX, eye.innerY)
            canvas.clipPath(path)
            shade.shader = LinearGradient(0f, eye.irisY - 28, 0f, eye.irisY + 46, intArrayOf(0xFF7D878D.toInt(), 0xFFB7C3C5.toInt(), 0xFFDDE7E3.toInt()), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(eye.irisX - 100, 60f, eye.irisX + 100, 200f, shade)
            val x = eye.irisX + look.gazeX * 95
            val y = eye.irisY + lid * 6 - look.gazeY * 70
            val ball = tinted(light)
            canvas.drawBitmap(ball, x - ball.width / 2f, y - ball.height / 2f, paint)
            shade.shader = RadialGradient(x, y + 8, 62f, light and 0xFFFFFF or (20 shl 24), light and 0xFFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRect(x - 62, y - 54, x + 62, y + 70, shade)
            canvas.restore()
        }

        // The lashes ride on the lid: they sink, and turn flat.
        val lash = art[eye.lash].picture
        matrix.setTranslate(eye.lashX, eye.lashY)
        matrix.postScale(1f, mix(1f, -0.16f, max(0f, lid)) * if (lid < 0f) 1 - lid * 0.25f else 1f, 0f, eye.innerY)
        canvas.drawBitmap(lash, matrix, paint)
        if (lid > 0.5f) {
            path.rewind()
            path.moveTo(eye.innerX, eye.innerY + 2)
            path.quadTo(eye.irisX, mix(150f, 186f, lid), eye.outerX + eye.side * 8, mix(eye.outerY, 152f, lid * 0.8f))
            canvas.drawPath(path, line)
        }

        val brow = art[eye.brow].picture
        matrix.setTranslate(eye.browX, eye.browY)
        // On the left of the picture, a turn to the left lifts the end at his nose.
        matrix.postRotate(eye.side * (17f * look.browInner + 6f * look.browUp - 3f * look.browDown), eye.browX + brow.width / 2f, eye.browY + brow.height / 2f)
        matrix.postTranslate(0f, 6 * look.browDown - 20 * look.browUp)
        canvas.drawBitmap(brow, matrix, paint)
    }

    /** His iris in a color. In the picture of it, red says how bright it is, and green how much of that is white. */
    private fun tinted(color: Int): Bitmap {
        iris?.let { if (irisColor == color) return it }
        val from = art["iris"].picture
        val pixels = IntArray(from.width * from.height).also { from.getPixels(it, 0, from.width, 0, 0, from.width, from.height) }
        for (i in pixels.indices) {
            val light = Color.red(pixels[i]) / 255f
            val white = Color.green(pixels[i]) / 255f
            fun part(of: Int) = mix(of * light, 255f * light, white).roundToInt()
            pixels[i] = Color.argb(Color.alpha(pixels[i]), part(Color.red(color)), part(Color.green(color)), part(Color.blue(color)))
        }
        irisColor = color
        return Bitmap.createBitmap(pixels, from.width, from.height, Bitmap.Config.ARGB_8888).also { iris = it }
    }

    private fun mix(a: Float, b: Float, share: Float) = a + (b - a) * share

    private companion object {
        /** Where the close-up of his face lies on the sheet, and how large one of its dots is there. */
        const val LEFT = 233f
        const val TOP = 124f
        const val DOT = 90f / 640
        const val INK = 0xFF15100F.toInt()

        val EYES = listOf(
            Eye(-1f, 222f, 162f, 84f, 120f, floatArrayOf(126f, 114f, 178f, 112f), floatArrayOf(190f, 178f, 128f, 182f, 98f, 150f), 163f, 131f, "brow_l", 38f, 40f, "lash_l", 48f, 96f),
            Eye(1f, 400f, 164f, 547f, 111f, floatArrayOf(500f, 106f, 446f, 104f), floatArrayOf(440f, 176f, 505f, 174f, 536f, 140f), 468f, 122f, "brow_r", 335f, 32f, "lash_r", 384f, 87f),
        )
        val SKIN = floatArrayOf(43f, 42f, 100f, 47f, 200f, 57f, 290f, 60f, 380f, 57f, 480f, 48f, 559f, 39f, 563f, 60f, 572f, 120f, 577f, 178f, 604f, 190f, 604f, 230f, 36f, 230f, 42f, 196f)
    }
}
