package com.example.avatar

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws his face as an artist would, anew whenever something in it moves: his eyes, his brows and the mask, and apart from that the
 * lights on the mask. The pictures lie on the front of his head. All places are in millimetres, as on the model: x from the middle, and
 * y up from the floor. See tools/ninja_model/head.py.
 */
class FacePainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val halo: Bitmap by lazy {
        val size = 48
        Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8).also {
            Canvas(it).drawCircle(size / 2f, size / 2f, size * 0.17f, Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(size * 0.27f, BlurMaskFilter.Blur.NORMAL) })
        }
    }

    // --- The face ---

    fun paint(picture: Bitmap, eyes: EyeLook) {
        val canvas = Canvas(picture)
        canvas.drawColor(SKIN)
        canvas.scale(picture.width / WIDE, -picture.height / HIGH)
        canvas.translate(WIDE / 2, -LOW - HIGH)

        // The fringe throws a shadow on his forehead.
        canvas.shape(SKIN_DARK) {
            start(-95f, 1720f); to(-95f, 1664f); to(-60f, 1660f); to(-40f, 1666f); to(-20f, 1663f); to(0f, 1668f)
            to(20f, 1663f); to(40f, 1666f); to(60f, 1660f); to(95f, 1664f); to(95f, 1720f)
        }
        canvas.shape(HAIR) { addRect(-95f, 1707f, 95f, 1727f, Path.Direction.CW) }
        for (s in SIDES) {
            canvas.shape(SKIN_DARK) { start(s * 6, 1650f); bend(s * 10, 1640f, s * 7, 1628f); bend(s * 16, 1630f, s * 20, 1624f); to(s * 10, 1622f); to(s * 3, 1634f); to(s * 4, 1644f) }
            canvas.shape(SKIN_DARK) { start(s * 78, 1664f); bend(s * 66, 1640f, s * 66, 1612f); to(s * 95, 1600f); to(s * 95, 1664f) }
            canvas.stroke(SKIN_DARK, 1.1f) { start(s * 3.2f, 1652f); bend(s * 5, 1645f, s * 3.6f, 1638f) }
        }
        eye(canvas, 1f, eyes.blinkLeft, eyes)
        eye(canvas, -1f, eyes.blinkRight, eyes)
        mask(canvas)
    }

    private fun eye(canvas: Canvas, side: Float, blink: Float, look: EyeLook) {
        canvas.save()
        canvas.scale(side, 1f)
        val open = ((1 - blink) * (1 + 0.25f * look.wide - 0.38f * look.squint)).coerceAtLeast(0f)
        val low = look.squint * 2.2f
        val corner = mix(1641f, 1648f, min(1f, open + 0.15f))
        val high1 = mix(SHUT, 1651.5f, open)
        val high2 = mix(SHUT, 1657.5f, open)

        // Low at the nose and high outside: that makes him look so determined.
        fun lid(path: Path) = path.run { start(14.5f, 1638.5f); cubicTo(21f, high1, 37f, high2, 52f, corner) }
        canvas.save()
        canvas.clipPath(
            path.apply {
                rewind()
                lid(this)
                cubicTo(46f, 1633.5f + low, 29f, 1629.5f + low, 14.5f, 1638.5f)
                close()
            },
        )
        canvas.drawColor(if (open > 0.05f) WHITE else SKIN)
        if (open > 0.05f) {
            val x = 33 + side * look.gazeX * 26
            val y = 1642.5f + look.gazeY * 22
            canvas.oval(IRIS_DARK, x, y, 9.4f, 12.2f)
            canvas.oval(IRIS, x, y - 1.2f, 7.9f, 10.2f)
            canvas.shape(IRIS_LIGHT) { start(x - 6, y - 5); bend(x, y - 13.5f, x + 6, y - 5); bend(x, y - 7, x - 6, y - 5) }
            canvas.oval(PUPIL, x, y, 4.1f, 5.6f)
            canvas.oval(Color.WHITE, x - side * 3.4f, y + 4.6f, 2.7f, 3.1f)
            canvas.oval(Color.WHITE, x + side * 3.6f, y - 4.6f, 1.2f, 1.4f)
            canvas.shape(LID_SHADOW) {
                lid(this)
                to(52f, 1634f); cubicTo(37f, mix(SHUT, 1651.5f, open), 21f, mix(SHUT, 1646f, open), 14.5f, 1638.5f)
            }
        }
        canvas.restore()

        // The lashes: a wedge that grows thicker to the outside.
        canvas.shape(INK) {
            start(12f, 1637f); cubicTo(20f, mix(SHUT, 1652.5f, open), 37f, mix(SHUT + 1, 1659.5f, open), 56.5f, corner + 1.5f)
            to(52f, corner - 2.6f); cubicTo(37f, mix(SHUT - 1.5f, 1655f, open), 22f, mix(SHUT - 1, 1650f, open), 13.5f, 1637.9f)
        }
        canvas.stroke(INK, 1f) { start(24f, mix(SHUT - 0.5f, 1631.8f + low, open)); bend(38f, mix(SHUT - 2, 1630.2f + low, open), 49f, mix(1638f, 1639.5f, open)) }
        if (open > 0.3f) canvas.stroke(CREASE, 0.9f) { start(22f, 1655 + 2 * open); bend(36f, 1661.5f + 1.5f * open, 50f, 1655 + open) }

        val up = 6.5f * look.browUp - 5.2f * look.browDown
        val inner = 7 * look.browInner - 3.2f * look.browDown
        canvas.shape(BROW) {
            start(9.5f, 1652 + up * 0.55f + inner); to(11.5f, 1657.2f + up * 0.6f + inner)
            cubicTo(32f, 1665.5f + up, 45f, 1669.5f + up, 58f, 1664.5f + up * 0.8f)
            cubicTo(40f, 1664 + up, 26f, 1658.5f + up * 0.9f, 9.5f, 1652 + up * 0.55f + inner)
        }
        canvas.restore()
    }

    private fun mask(canvas: Canvas) {
        fun edge(path: Path) = path.run {
            start(-95f, 1626f); to(-74f, 1626f); bend(-60f, 1622f, -40f, 1615f); bend(-22f, 1611f, -9f, 1622f); bend(0f, 1629f, 9f, 1622f)
            bend(22f, 1611f, 40f, 1615f); bend(60f, 1622f, 74f, 1626f); to(95f, 1626f)
        }
        path.rewind()
        edge(path)
        path.run { to(95f, 1505f); to(-95f, 1505f); close() }
        canvas.save()
        canvas.clipPath(path)
        canvas.drawColor(MASK_DARK)
        canvas.shape(MASK) { start(-58f, 1624f); bend(-56f, 1584f, -34f, 1552f); bend(-16f, 1534f, 0f, 1531f); bend(14f, 1534f, 30f, 1553f); bend(46f, 1580f, 44f, 1624f) }
        canvas.shape(MASK_LIGHT) { start(-52f, 1622f); bend(-50f, 1592f, -38f, 1566f); bend(-44f, 1590f, -42f, 1622f) }
        canvas.shape(MASK_LIGHT) { start(-3f, 1624f); bend(-7f, 1612f, -5f, 1602f); bend(-1f, 1610f, 2f, 1625f) }
        canvas.restore()
        canvas.stroke(INK, 1.5f) { edge(this) }
        for (s in SIDES) {
            canvas.stroke(SEAM, 0.9f) { start(s * 50, 1617f); bend(s * 46, 1612f, s * 50, 1606f) }
            canvas.stroke(SEAM, 0.9f) { start(s * 57, 1620f); bend(s * 52, 1612f, s * 55, 1602f) }
        }
    }

    // --- The lights ---

    /** @param isFar true if he is so small that single lamps could not be seen */
    fun paintLights(picture: Bitmap, mouth: MouthLook, color: Int, seconds: Float, isFar: Boolean = false) {
        picture.eraseColor(0)
        val canvas = Canvas(picture)
        canvas.scale(picture.width / LIGHTS_WIDE, -picture.height / LIGHTS_HIGH)
        canvas.translate(LIGHTS_WIDE / 2, -LIGHTS_LOW - LIGHTS_HIGH)
        fill.style = Paint.Style.FILL
        for (row in 0 until ROWS) for (column in 0 until COLUMNS) {
            val x = (column - (COLUMNS - 1) / 2) * STEP
            val y = ((ROWS - 1) / 2 - row) * STEP
            val light = max(lightAt(x, y, mouth, seconds), if (isFar) 0f else 0.05f)
            if (light > 0f) lamp(canvas, x, MIDDLE + y, light, color, if (isFar) 1.75f else 1.25f)
        }
    }

    /** How bright a lamp is, this far from the middle of his mouth. */
    internal fun lightAt(x: Float, y: Float, mouth: MouthLook, seconds: Float): Float {
        val half = mix(11.5f, 31f, mouth.wide) * (1 - 0.55f * mouth.round)
        val u = abs(x) / half
        if (u < 1.08f) {
            val curve = mouth.smile * (9 * u * u - 3.2f) + mouth.smirk * (if (x > 0) 6f * u * u else 0f)
            val arch = sqrt(max(0f, 1 - u * u))
            val top = curve + (0.2f + mouth.open * 13.5f * (1 - 0.15f * mouth.round)) * arch
            val bottom = curve - (0.2f + mouth.open * 16.5f) * arch
            if (min(abs(y - top), abs(y - bottom)) < STEP * 0.62f) return 1f
            if (y > top || y < bottom) return 0f
            var inside = 0.16f
            if (mouth.teeth > 0.2f && y > top - STEP * 1.7f) inside = 0.16f + 0.55f * mouth.teeth
            if (mouth.tongue > 0.2f && y < bottom + STEP * 1.9f) inside = max(inside, 0.16f + 0.5f * mouth.tongue)
            return inside
        }
        if (mouth.loud < 0.02f) return 0f
        // A wave runs out to both sides while he speaks.
        val away = max(0f, abs(x) - half)
        val reach = mouth.loud * 9 * abs(sin(x * 0.19f + seconds * 9)) * exp(-away / 16)
        return if (abs(y) < reach + 1.2f) 0.55f * min(1f, mouth.loud * 2) * exp(-away / 20) else 0f
    }

    private fun lamp(canvas: Canvas, x: Float, y: Float, light: Float, color: Int, size: Float) {
        if (light > 0.3f) {
            fill.color = color
            fill.alpha = (light * 150).toInt()
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(size * 7.2f / halo.width, size * 7.2f / halo.height)
            canvas.drawBitmap(halo, -halo.width / 2f, -halo.height / 2f, fill)
            canvas.restore()
        }
        val white = light * 0.35f
        fill.color = Color.argb((light * 255).toInt(), mix(Color.red(color), white), mix(Color.green(color), white), mix(Color.blue(color), white))
        canvas.drawCircle(x, y, size, fill)
    }

    private fun mix(part: Int, white: Float) = (part + (255 - part) * white).toInt()

    // --- Drawing ---

    private inline fun Canvas.shape(color: Int, draw: Path.() -> Unit) {
        val shape = Path().apply(draw).apply { close() }
        fill.color = color
        drawPath(shape, fill)
    }

    private inline fun Canvas.stroke(color: Int, width: Float, draw: Path.() -> Unit) {
        line.color = color
        line.strokeWidth = width
        drawPath(Path().apply(draw), line)
    }

    private fun Canvas.oval(color: Int, x: Float, y: Float, a: Float, b: Float) {
        fill.color = color
        drawOval(x - a, y - b, x + a, y + b, fill)
    }

    private fun Path.start(x: Float, y: Float) = moveTo(x, y)

    private fun Path.to(x: Float, y: Float) = lineTo(x, y)

    private fun Path.bend(x1: Float, y1: Float, x: Float, y: Float) = quadTo(x1, y1, x, y)

    private fun mix(a: Float, b: Float, share: Float) = a + (b - a) * share

    companion object {
        // What the picture of the face covers.
        const val WIDE = 180f
        const val HIGH = 210f
        const val LOW = 1512f
        const val SIZE = 512

        // And the one of the lights.
        const val LIGHTS_WIDE = 140f
        const val LIGHTS_HIGH = 88f
        const val LIGHTS_LOW = 1533f
        const val LIGHTS_X = 400
        const val LIGHTS_Y = 252
        private const val MIDDLE = 1581f
        private const val COLUMNS = 27
        private const val ROWS = 13
        private const val STEP = 3.1f

        /** Where a shut lid lies. */
        private const val SHUT = 1636.5f
        private val SIDES = floatArrayOf(-1f, 1f)

        private const val SKIN = 0xFFE6B48E.toInt()
        private const val SKIN_DARK = 0xFFC68A68.toInt()
        private const val CREASE = 0xFFA86D4F.toInt()
        private const val HAIR = 0xFF1B1E2A.toInt()
        private const val BROW = 0xFF14161F.toInt()
        private const val INK = 0xFF0C0D12.toInt()
        private const val WHITE = 0xFFEEF1F4.toInt()
        private const val IRIS = 0xFF5B6A86.toInt()
        private const val IRIS_DARK = 0xFF2C3446.toInt()
        private const val IRIS_LIGHT = 0xFF8FA3C4.toInt()
        private const val PUPIL = 0xFF10131B.toInt()
        private const val LID_SHADOW = 0x6B1E243C
        private const val MASK = 0xFF2B2F37.toInt()
        private const val MASK_DARK = 0xFF1B1E24.toInt()
        private const val MASK_LIGHT = 0xFF3D434E.toInt()
        private const val SEAM = 0xFF14161B.toInt()
    }
}
