package com.example.avatar

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The pieces of his face, cut out of his model sheet: the skin with the mask, and apart from that his brows, his lashes and an iris without its color. */
class FacePictures(val face: Bitmap, val brows: List<Bitmap>, val lashes: List<Bitmap>, val iris: Bitmap) {
    companion object {
        fun from(assets: AssetManager): FacePictures {
            fun load(name: String) = assets.open("ninja/face/$name.webp").use { BitmapFactory.decodeStream(it)!! }
            return FacePictures(load("face"), listOf(load("brow_l"), load("brow_r")), listOf(load("lash_l"), load("lash_r")), load("iris"))
        }
    }
}

/**
 * Draws his face anew whenever something in it moves: his eyes, his brows and the mask, and apart from that the lights on the mask.
 * The pictures lie on the front of his head. All places are those of [FacePictures.face]: [SIZE] in each direction, and y down. What is
 * on the left there is on his right. See tools/ninja_model/README.md.
 */
class FacePainter(private val pictures: FacePictures) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    /** For everything that must not run over the edge of the face. */
    private val onFace = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val signs = ("0123456789AZXKMRYHV:+=*" + "ｱｳｴｶｷｹｺｻｼｽｾﾀﾁﾂﾃﾄﾅﾆﾇﾈﾊﾋﾎﾏﾐﾑﾒﾓﾔﾕﾗﾘﾜ").map { it.toString() }.filter { it[0].code < 128 || letters.hasGlyph(it) }
    private val path = Path()
    private val matrix = Matrix()
    private var iris: Bitmap? = null
    private var irisColor = 0
    private val halo: Bitmap by lazy {
        val size = 48
        Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8).also {
            Canvas(it).drawCircle(size / 2f, size / 2f, size * 0.17f, Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(size * 0.27f, BlurMaskFilter.Blur.NORMAL) })
        }
    }

    // --- The face ---

    /** One eye as it is drawn: its corners at the nose and outside, the curves of both lids, and where its iris rests. */
    private class Eye(val brow: Int, val side: Float, val inner: Vec, val outer: Vec, val top1: Vec, val top2: Vec, val low1: Vec, val low2: Vec, val low3: Vec, val iris: Vec, val browAt: Vec, val lashAt: Vec)

    /** @param light the color that the mask throws on his skin and that his eyes glow in */
    fun paint(picture: Bitmap, eyes: EyeLook, light: Int = MaskLight.Green.color!!) {
        picture.eraseColor(0)
        val canvas = Canvas(picture)
        canvas.scale(picture.width / SIZE.toFloat(), picture.height / SIZE.toFloat())
        canvas.drawBitmap(pictures.face, 0f, 0f, fill.apply { alpha = 255 })
        eye(canvas, RIGHT, eyes.blinkRight, eyes, light)
        eye(canvas, LEFT, eyes.blinkLeft, eyes, light)
        if (eyes.glow > 0f) {
            // The mask shines on his cheeks.
            shine.shader = LinearGradient(0f, 268f, 0f, 120f, light.faded(0.09f * eyes.glow), light.faded(0f), Shader.TileMode.CLAMP)
            path.rewind()
            path.moveTo(30f, 110f)
            path.lineTo(610f, 110f)
            path.lineTo(604f, 194f)
            path.edge()
            path.close()
            canvas.drawPath(path, shine)
        }
    }

    private fun eye(canvas: Canvas, eye: Eye, blink: Float, look: EyeLook, light: Int) {
        // 0 is open, 1 is shut, and below 0 he opens it wide.
        val lid = min(1f, blink + look.squint * 0.34f - look.wide * 0.16f)
        val low = look.squint * 9
        fun falls(y: Float) = mix(y, 172f, lid)
        if (lid < 0.93f) {
            canvas.save()
            path.rewind()
            path.moveTo(eye.inner.x, eye.inner.y)
            path.cubicTo(eye.top2.x, falls(eye.top2.y), eye.top1.x, falls(eye.top1.y), eye.outer.x, mix(eye.outer.y, 148f, lid * 0.75f))
            path.quadTo(eye.low3.x, eye.low3.y - low, eye.low2.x, eye.low2.y - low)
            path.quadTo(eye.low1.x, eye.low1.y - low, eye.inner.x, eye.inner.y)
            canvas.clipPath(path)
            onFace.shader = LinearGradient(0f, eye.iris.y - 28, 0f, eye.iris.y + 46, intArrayOf(0xFF7D878D.toInt(), 0xFFB7C3C5.toInt(), 0xFFDDE7E3.toInt()), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(eye.iris.x - 100, 60f, eye.iris.x + 100, 200f, onFace)
            onFace.shader = null
            val x = eye.iris.x + look.gazeX * 95
            val y = eye.iris.y + lid * 6 - look.gazeY * 70
            val ball = tinted(light)
            canvas.drawBitmap(ball, x - ball.width / 2f, y - ball.height / 2f, onFace)
            if (look.glow > 0f) {
                shine.shader = RadialGradient(x, y + 8, 62f, light.faded(0.16f * look.glow), light.faded(0f), Shader.TileMode.CLAMP)
                canvas.drawRect(x - 62, y - 54, x + 62, y + 70, shine)
            }
            canvas.restore()
        }

        // The lashes ride on the lid: they sink, and turn flat.
        val lash = pictures.lashes[eye.brow]
        matrix.setTranslate(eye.lashAt.x, eye.lashAt.y)
        matrix.postScale(1f, mix(1f, -0.16f, max(0f, lid)) * if (lid < 0f) 1 - lid * 0.25f else 1f, 0f, eye.inner.y)
        canvas.drawBitmap(lash, matrix, onFace)
        if (lid > 0.5f) {
            line.color = INK
            line.strokeWidth = 5f
            path.rewind()
            path.moveTo(eye.inner.x, eye.inner.y + 2)
            path.quadTo(eye.iris.x, mix(150f, 186f, lid), eye.outer.x + eye.side * 8, mix(eye.outer.y, 152f, lid * 0.8f))
            canvas.drawPath(path, line)
        }

        val brow = pictures.brows[eye.brow]
        val middleX = eye.browAt.x + brow.width / 2f
        val middleY = eye.browAt.y + brow.height / 2f
        matrix.setTranslate(eye.browAt.x, eye.browAt.y)
        // At the left of the picture a turn to the left lifts the end at his nose.
        matrix.postRotate(eye.side * (17f * look.browInner + 6f * look.browUp - 3f * look.browDown), middleX, middleY)
        matrix.postTranslate(0f, 6 * look.browDown - 20 * look.browUp)
        canvas.drawBitmap(brow, matrix, onFace)
    }

    /** His iris in a color. In the picture of it, red says how bright it is, and green how much of that is white. */
    private fun tinted(color: Int): Bitmap {
        iris?.let { if (irisColor == color) return it }
        val from = pictures.iris
        val pixels = IntArray(from.width * from.height).also { from.getPixels(it, 0, from.width, 0, 0, from.width, from.height) }
        for (i in pixels.indices) {
            val light = Color.red(pixels[i]) / 255f
            val white = Color.green(pixels[i]) / 255f
            fun part(of: Int) = (mix(of * light, 255f * light, white)).roundToInt()
            pixels[i] = Color.argb(Color.alpha(pixels[i]), part(Color.red(color)), part(Color.green(color)), part(Color.blue(color)))
        }
        irisColor = color
        return Bitmap.createBitmap(pixels, from.width, from.height, Bitmap.Config.ARGB_8888).also { iris = it }
    }

    // --- The lights ---

    /** @param isFar true if he is so small that single lamps could not be seen */
    fun paintLights(picture: Bitmap, mouth: MouthLook, color: Int, seconds: Float, isFar: Boolean = false) {
        picture.eraseColor(0)
        val canvas = Canvas(picture)
        canvas.scale(picture.width / LIGHTS_WIDE, picture.height / LIGHTS_HIGH)
        canvas.translate(-LIGHTS_LEFT, -LIGHTS_TOP)
        if (mouth.code > 0f) rain(canvas, mouth.code, color, seconds, isFar)
        for (row in -ROWS..ROWS) for (column in -COLUMNS..COLUMNS) {
            val light = lightAt(column * STEP, row * STEP, mouth, seconds)
            if (light > 0f) lamp(canvas, MIDDLE_X + column * STEP, MIDDLE_Y - row * STEP, light, color, isFar)
        }
    }

    /** Code that rains down the mask, as on old monitors. Every column falls with a speed of its own, and it is thin where his mouth is. */
    private fun rain(canvas: Canvas, code: Float, color: Int, seconds: Float, isFar: Boolean) {
        val bright = Color.rgb((Color.red(color) + 255) / 2, (Color.green(color) + 255) / 2, (Color.blue(color) + 255) / 2)
        canvas.save()
        path.rewind()
        path.moveTo(600f, 206f)
        path.edge()
        for ((x, y) in JAW) path.lineTo(x, y)
        path.close()
        canvas.clipPath(path)
        for (column in 0 until STREAMS) {
            val x = 52 + column * 29 + (column * 37 % 5 - 2) * 3.4f
            val big = 13f + column * 29 % 4 * 2
            val gap = big * 1.12f
            val fall = 34 + column * 7_919 % 97 / 97f * 60
            val long = 150f + column * 53 % 7 * 34
            val way = 420 + long
            val head = 200 + (seconds * fall + column * 6_151 % 89 / 89f * way) % way
            letters.textSize = if (isFar) big * 1.25f else big
            var k = 0
            while (k * gap < long) {
                val y = head - k * gap
                if (y in 190f..612f) {
                    val inMouth = exp(-((x - MIDDLE_X) / 150).pow(2) - ((y - MIDDLE_Y) / 62).pow(2))
                    val light = code * 2.1f * (if (k == 0) 1f else (1 - k * gap / long).pow(0.8f) * 0.72f) * (1 - 0.86f * inMouth) * (0.55f + column * 13 % 5 * 0.11f)
                    if (light > 0.03f) {
                        letters.color = (if (k == 0) bright else color).faded(light)
                        // They change while they fall.
                        canvas.drawText(signs[((y / gap).toInt() * 31 + column * 17 + (seconds * 2 + column).toInt()) % signs.size], x, y + big * 0.35f, letters)
                    }
                }
                k++
            }
        }
        canvas.restore()
    }

    /** How bright a lamp is, this far from the middle of his mouth. y goes up. */
    internal fun lightAt(x: Float, y: Float, mouth: MouthLook, seconds: Float): Float {
        // As long as he says nothing, a smile is a broad grin full of light, as on his model sheet.
        val calm = 1 - min(1f, mouth.open * 2.2f)
        val grin = max(0f, mouth.smile) * calm
        val half = mix(mix(56f, 176f, mouth.wide), 180f, grin) * (1 - 0.5f * mouth.round)
        val u = abs(x) / half
        if (u < 1.02f) {
            val arch = sqrt(max(0f, 1 - u * u))
            val curve = mouth.smile * mix(92 * u * u - 34, 62 * u * u + 6, calm) + mouth.smirk * if (x > 0) 62 * u * u - 8 else -10 * u
            val thick = 68 * grin * max(0f, 1 - u.pow(2.2f))
            val top = curve + (3 + mouth.open * 66 * (1 - 0.1f * mouth.round)) * arch
            val bottom = curve - (3 + mouth.open * 78) * arch - thick
            if (y > top + STEP / 2 || y < bottom - STEP / 2) return 0f
            if (mouth.open < 0.10f || min(top - y, y - bottom) < STEP * 0.55f) return 1f
            var inside = 0.22f
            if (mouth.teeth > 0.2f && y > top - STEP * 2.1f) inside = 0.22f + 0.7f * mouth.teeth
            if (mouth.tongue > 0.2f && y < bottom + STEP * 2.2f) inside = max(inside, 0.22f + 0.55f * mouth.tongue)
            return inside.coerceAtMost(0.92f)
        }
        if (mouth.loud < 0.02f) return 0f
        // A wave runs out to both sides while he speaks.
        val away = abs(x) - half
        val reach = mouth.loud * 44 * abs(sin(x * 0.045f + seconds * 9)) * exp(-away / 60)
        return if (abs(y - mouth.smile * 58) < reach + 6) 0.7f * min(1f, mouth.loud * 2) * exp(-away / 70) else 0f
    }

    private fun lamp(canvas: Canvas, x: Float, y: Float, light: Float, color: Int, isFar: Boolean) {
        if (light > 0.3f) {
            fill.color = color
            fill.alpha = (light * 110).toInt()
            matrix.setScale(42f / halo.width, 42f / halo.height)
            matrix.postTranslate(x - 21, y - 21)
            canvas.drawBitmap(halo, matrix, fill)
        }
        val white = light * 0.5f
        val size = if (isFar) STEP / 2 else 5.6f
        fill.color = Color.argb((light * 255).toInt(), lighter(Color.red(color), white), lighter(Color.green(color), white), lighter(Color.blue(color), white))
        canvas.drawRoundRect(x - size, y - size, x + size, y + size, 3.4f, 3.4f, fill)
    }

    private fun Int.faded(share: Float) = this and 0xFFFFFF or ((share.coerceIn(0f, 1f) * 255).toInt() shl 24)

    private fun lighter(part: Int, white: Float) = (part + (255 - part) * white).toInt()

    private fun mix(a: Float, b: Float, share: Float) = a + (b - a) * share

    /** The upper edge of the mask, from the right of the picture to the left. */
    private fun Path.edge() {
        lineTo(EDGE[0], EDGE[1])
        for (i in 2 until EDGE.size step 4) quadTo(EDGE[i], EDGE[i + 1], EDGE[i + 2], EDGE[i + 3])
    }

    companion object {
        const val SIZE = 640

        // What the picture of the lights covers, and how many dots it has.
        const val LIGHTS_LEFT = 14f
        const val LIGHTS_TOP = 171f
        const val LIGHTS_WIDE = 612f
        const val LIGHTS_HIGH = 469f
        const val LIGHTS_X = 512
        const val LIGHTS_Y = 392

        /** The middle of his mouth. */
        const val MIDDLE_X = 320f
        const val MIDDLE_Y = 418f
        private const val STEP = 13.6f
        private const val COLUMNS = 14
        private const val ROWS = 9
        private const val STREAMS = 19
        private const val INK = 0xFF15100F.toInt()

        private fun at(x: Int, y: Int) = Vec(x.toFloat(), y.toFloat(), 0f)

        private val RIGHT = Eye(0, -1f, at(222, 162), at(84, 120), at(126, 114), at(178, 112), at(190, 178), at(128, 182), at(98, 150), at(163, 131), at(38, 40), at(48, 96))
        private val LEFT = Eye(1, 1f, at(400, 164), at(547, 111), at(500, 106), at(446, 104), at(440, 176), at(505, 174), at(536, 140), at(468, 122), at(335, 32), at(384, 87))

        private val EDGE = floatArrayOf(
            602f, 196f, 540f, 236f, 480f, 253f, 455f, 260f, 430f, 256f, 405f, 252f, 380f, 241f, 355f, 222f, 335f, 216f, 318f, 208f, 305f, 210f,
            285f, 212f, 270f, 216f, 245f, 240f, 225f, 249f, 205f, 262f, 190f, 263f, 168f, 266f, 150f, 264f, 115f, 256f, 90f, 246f, 60f, 232f, 40f, 214f,
        )
        private val JAW = listOf(
            50f to 284f, 72f to 322f, 102f to 400f, 134f to 468f, 176f to 519f, 224f to 567f, 282f to 600f, 330f to 605f, 392f to 598f, 436f to 566f, 488f to 518f, 540f to 466f, 567f to 422f, 584f to 360f, 598f to 284f,
        )
    }
}
