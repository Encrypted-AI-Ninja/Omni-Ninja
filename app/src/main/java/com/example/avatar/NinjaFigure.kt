package com.example.avatar

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The living ninja. He is always one of the user's own drawings, never bent into another pose: what moves are his head, his eyes and brows,
 * the cloth that hangs on him, the throwing star, and the five bars of his voice.
 */
class NinjaFigure(val actor: Actor = Actor()) {
    var art: NinjaArt? = null
        set(value) {
            if (value === field) return
            field = value
            eyes = value?.takeIf { it.style == NinjaStyle.Spiky }?.let(::Eyes)
        }

    /** What the wind does to his scarf: 0 is a breeze, and above 0 it blows to his left. */
    var wind = 0f

    /** Whether the long end of his scarf flies behind his shoulder. */
    var hasSash = true

    /** True if he looks to the other side. Only his low stance can. */
    var isMirrored = false

    /** Where the lower edge of his portrait is, from the top of the picture. */
    var floor = 1f

    /** The color of his voice, and of his eyes as far as they have one. */
    var light = MaskLight.Green.color!!

    /** Nothing waves, turns or sways. Only his eyes and his voice go on. */
    var isCalm = false
        set(value) {
            field = value
            actor.isCalm = value
        }

    val bars = VoiceBars()
    private var eyes: Eyes? = null
    private var clock = 0f
    private var jaw = 0f

    /** How far the hooded one has ducked behind the edge, from 0 to 1. */
    private var ducked = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val piece = Matrix()
    private val spot = FloatArray(2)

    fun update(seconds: Float, mouth: FloatArray?) {
        if (!isCalm) clock += seconds
        actor.isSpeaking = mouth != null
        actor.update(seconds)
        bars.update(seconds, mouth)
        val open = mouth?.let { VoiceBars.goalOf(it)[VoiceBars.COUNT / 2] } ?: 0f
        jaw += (open - jaw) * (1 - exp(-28f * seconds))
        ducked += ((if (actor.move == Move.Crouch) 1f else 0f) - ducked) * (1 - exp(-9f * seconds))
    }

    fun draw(scope: DrawScope) {
        val art = art ?: return
        val canvas = scope.drawContext.canvas.nativeCanvas
        when {
            art.style == NinjaStyle.Hooded -> hooded(scope, canvas, art)
            art.shot == Shot.Bust -> bust(scope, canvas, art)
            actor.move == Move.Crouch || actor.move == Move.Throw -> low(scope, canvas, art)
            else -> standing(scope, canvas, art)
        }
    }

    // --- The spiky-haired one ---

    private fun bust(scope: DrawScope, canvas: Canvas, art: NinjaArt) {
        val scale = min(scope.size.width / 400, scope.size.height * floor / 438)
        fitted(canvas, scale, 282f, 450f, scope.size.width / 2, scope.size.height * floor) {
            canvas.translate(0f, breath(1.1f))
            val warp = HeadWarp(HeadWarp.Spiky, actor.head, jaw)
            if (hasSash) sash(canvas, art, 334f, 206f, 0.64f)
            behindHead(canvas, art, warp)
            still(canvas, art["a_bust"])
            head(scope, canvas, art, warp)
        }
    }

    private fun standing(scope: DrawScope, canvas: Canvas, art: NinjaArt) {
        val scale = scope.size.height * TALL / 1_040
        fitted(canvas, scale, 277f, 1_058f, scope.size.width / 2, scope.size.height * FEET) {
            // His chest rises, and his feet stay where they are.
            canvas.scale(1f, 1 + breath(0.0016f), 277f, 1_058f)
            val warp = HeadWarp(HeadWarp.Spiky, actor.head, jaw)
            cloth(canvas, art["a_tail"], isHanging = true, 9f + 14f * abs(wind), 0f, 0f)
            val isDizzy = actor.move == Move.Dizzy
            if (isDizzy) stars(canvas, art, areInFront = false)
            behindHead(canvas, art, warp)
            star(canvas, art, 88.2f, 623.3f, if (actor.move == Move.Spin) spun(actor.time) else 0f, if (actor.move == Move.Spin) 2 else 0)
            still(canvas, art["a_stand"])
            head(scope, canvas, art, warp)
            if (isDizzy) stars(canvas, art, areInFront = true)
        }
    }

    /** His action pose, just as it is drawn. The star leaves his hand when he throws. */
    private fun low(scope: DrawScope, canvas: Canvas, art: NinjaArt) {
        val scale = scope.size.height * TALL / 1_040
        fitted(canvas, scale, LOW, 804f, scope.size.width / 2, scope.size.height * FEET) {
            if (isMirrored) canvas.scale(-1f, 1f, LOW, 0f)
            canvas.scale(1f, 1 + breath(0.002f), LOW, 804f)
            nodding(canvas, art["a_low"])
            val since = actor.time - THROWS
            if (actor.move == Move.Throw && since > 0f) star(canvas, art, 262f - since * 1_500, 190f - since * 60, since * 1_900, 3)
        }
    }

    /**
     * In his low stance, his head turns a little too. It is not cut out for that: what lies around it goes along softly, and nothing else moves.
     */
    private fun nodding(canvas: Canvas, layer: Layer) {
        val crop = nod?.takeIf { it.first === layer }?.second ?: layer.part(NOD).also { nod = layer to it }
        canvas.save()
        canvas.without(NOD)
        still(canvas, layer)
        canvas.restore()
        canvas.save()
        canvas.clipRect(NOD.left, NOD.top - 60, NOD.right, NOD.bottom)
        val turn = actor.head
        val lean = turn.lean * 0.8f
        mesh(canvas, crop, NOD_COLUMNS, NOD_ROWS) { x, y, i ->
            val beside = if (x < NOD_X) 1 - smooth(66f, 84f, NOD_X - x) else 1 - smooth(75f, 195f, x - NOD_X)
            val along = beside * (1 - smooth(64f, 112f, y - NOD_Y))
            // His face is round, and its middle comes nearer.
            val near = sqrt((1 - ((x - NOD_X) / 62).let { it * it } - ((y - NOD_Y - 26) / 72).let { it * it }).coerceAtLeast(0f))
            val byX = x - NOD_X
            val byY = y - (NOD_Y + 86)
            net[i] = x + along * (byX * (cos(lean) - 1) - byY * sin(lean) + turn.aside * (5 + 15 * near))
            net[i + 1] = y + along * (byX * sin(lean) + byY * (cos(lean) - 1) - turn.up * (4 + 13 * near))
        }
        canvas.restore()
    }

    private var nod: Pair<Layer, Layer>? = null

    private fun smooth(from: Float, to: Float, x: Float) = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun Canvas.without(room: RectF) {
        @Suppress("DEPRECATION") // The newer way needs Android 8.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) clipOutRect(room) else clipRect(room, Region.Op.DIFFERENCE)
    }

    private fun behindHead(canvas: Canvas, art: NinjaArt, warp: HeadWarp) {
        // Both hang on the back of his head, so they go the other way when he turns it.
        turned(canvas, art["a_hair"], warp, depth = -20f)
        val knotX = 338f
        val knotY = 142f
        warp.place(knotX, knotY, spot, depth = -14f)
        cloth(canvas, art["a_ribbons"], isHanging = false, 7f + 8f * abs(wind), spot[0] - knotX, spot[1] - knotY)
    }

    private fun head(scope: DrawScope, canvas: Canvas, art: NinjaArt, warp: HeadWarp) {
        turned(canvas, art["a_head"], warp)
        eyes?.draw(canvas, warp, actor.eyes(), light)
        bars.draw(scope, VoiceBars.Spiky, warp, Color(light))
    }

    // --- The hooded one ---

    private fun hooded(scope: DrawScope, canvas: Canvas, art: NinjaArt) {
        val isFull = art.shot == Shot.Full
        val scale = if (isFull) scope.size.width * 0.94f / 358 else min(scope.size.width / 372, scope.size.height * floor / 356)
        val edge = scope.size.height * if (isFull) FEET else floor
        canvas.save()
        // He looks over the edge that he stands behind.
        canvas.clipRect(0f, 0f, scope.size.width, edge)
        fitted(canvas, scale, 200f, if (isFull) 366f else 380f, scope.size.width / 2, edge) {
            canvas.translate(0f, breath(0.9f) + if (isFull) ducked * 178 else 0f)
            val warp = HeadWarp(HeadWarp.Hooded, actor.head, jaw)
            val isDizzy = actor.move == Move.Dizzy
            if (isDizzy) stars(canvas, art, areInFront = false)
            if (hasSash) sash(canvas, art, 243f, 212f, 0.60f)
            still(canvas, art["b_body"])
            turned(canvas, art["b_hair"], warp, depth = -7f)
            turned(canvas, art["b_head"], warp)
            glowingEyes(canvas, art["b_eyes"], warp)
            bars.draw(scope, VoiceBars.Hooded, warp, Color(light))
            if (isDizzy) stars(canvas, art, areInFront = true)
            if (actor.move == Move.Spin) star(canvas, art, 330f, 78f + 4 * sin(clock * 2.2f), spun(actor.time), 2, 0.9f)
            val since = actor.time - THROWS
            if (actor.move == Move.Throw && since > 0f) star(canvas, art, 330f + since * 1_300, 78f - since * 260, since * 1_900, 3, 0.9f)
        }
        canvas.restore()
    }

    /** They have no lids: the light in them goes out from above. */
    private fun glowingEyes(canvas: Canvas, layer: Layer, warp: HeadWarp) {
        val look = actor.eyes()
        val open = (1 - maxOf(look.blinkLeft, look.blinkRight)) * (1 - 0.45f * look.squint)
        if (open < 0.06f) return
        canvas.save()
        canvas.concat(warp.near(203f, 146f, 8f, piece))
        canvas.translate(look.gazeX * 7, -look.gazeY * 5)
        val low = layer.y + layer.high
        canvas.clipRect(layer.x, low - layer.high * open, layer.x + layer.wide, low)
        paint.alpha = (255 * (0.92f + 0.08f * sin(clock * 2.6f))).toInt()
        still(canvas, layer)
        paint.alpha = 255
        canvas.restore()
    }

    // --- Pieces ---

    private fun breath(size: Float) = sin(clock * 1.7f) * size

    /** From now on the canvas has the places of the sheet: [x] and [y] there are at [toX] and [toY] on the screen. */
    private inline fun fitted(canvas: Canvas, scale: Float, x: Float, y: Float, toX: Float, toY: Float, draw: () -> Unit) {
        canvas.save()
        canvas.translate(toX, toY)
        canvas.scale(scale, scale)
        canvas.translate(-x, -y)
        draw()
        canvas.restore()
    }

    private fun still(canvas: Canvas, layer: Layer) {
        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.scale(1 / layer.scale, 1 / layer.scale)
        canvas.drawBitmap(layer.picture, 0f, 0f, paint)
        canvas.restore()
    }

    private val net = FloatArray((NOD_COLUMNS + 1) * (NOD_ROWS + 1) * 2)

    private inline fun mesh(canvas: Canvas, layer: Layer, columns: Int = COLUMNS, rows: Int = ROWS, place: (Float, Float, Int) -> Unit) {
        var i = 0
        for (row in 0..rows) for (column in 0..columns) {
            place(layer.x + layer.wide * column / columns, layer.y + layer.high * row / rows, i)
            i += 2
        }
        canvas.drawBitmapMesh(layer.picture, columns, rows, net, 0, null, 0, paint)
    }

    private fun turned(canvas: Canvas, layer: Layer, warp: HeadWarp, depth: Float = Float.NaN) = mesh(canvas, layer) { x, y, i -> warp.place(x, y, net, i, depth) }

    /** Cloth that is held at one end and waves more and more towards the other one. */
    private fun cloth(canvas: Canvas, layer: Layer, isHanging: Boolean, size: Float, byX: Float, byY: Float) = mesh(canvas, layer) { x, y, i ->
        val far = if (isHanging) (y - layer.y) / layer.high else (x - layer.x) / layer.wide
        val swing = sin(clock * (if (isHanging) 1.9f else 2.7f) - far * 4.4f) * size * far
        val small = sin(clock * 3.7f - far * 9f) * size * 0.22f * far
        net[i] = x + byX + if (isHanging) swing + small + wind * 46 * far * far else small * 0.5f
        net[i + 1] = y + byY + if (isHanging) small * 0.4f else swing + small
    }

    private fun spun(time: Float) = 640 * (time - 0.35f * (1 - exp(-time / 0.35f)))

    /** @param trail how many pale copies follow it */
    private fun star(canvas: Canvas, art: NinjaArt, x: Float, y: Float, angle: Float, trail: Int, size: Float = 1f) {
        val layer = art.find("a_star") ?: return
        for (i in trail downTo 0) {
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(angle - i * 13)
            canvas.scale(size / layer.scale, size / layer.scale)
            paint.alpha = if (i == 0) 255 else 70 / i
            canvas.drawBitmap(layer.picture, -layer.picture.width / 2f, -layer.picture.height / 2f, paint)
            canvas.restore()
        }
        paint.alpha = 255
    }

    /** The long end of his scarf, held at [x] and [y]. */
    private fun sash(canvas: Canvas, art: NinjaArt, x: Float, y: Float, size: Float) {
        val layer = art["a_sash"]
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(size, size)
        canvas.translate(-layer.x, -layer.y - layer.high * 0.5f)
        cloth(canvas, layer, isHanging = false, 13f + 12f * abs(wind), 0f, 0f)
        canvas.restore()
    }

    /** What one sees after three knocks on the head. */
    private fun stars(canvas: Canvas, art: NinjaArt, areInFront: Boolean) {
        val shape = if (art.style == NinjaStyle.Hooded) HeadWarp.Hooded else HeadWarp.Spiky
        for (i in 0 until 5) {
            val angle = clock * 3.4f + i * 1.257f
            if (sin(angle) > 0 != areInFront) continue
            star(canvas, art, shape.middleX + cos(angle) * shape.wide * 1.05f, shape.middleY - shape.high * 0.82f + sin(angle) * 17, clock * 200 + i * 40, 0, 0.30f + 0.06f * sin(angle))
        }
    }

    companion object {
        /** Where his feet are in his picture, from the top, and how much of it he fills. */
        const val FEET = 0.938f
        private const val TALL = 0.90f
        private const val COLUMNS = 12
        private const val ROWS = 14

        /** The middle of his head in the low stance, and what goes along with it. */
        private const val NOD_X = 668f
        private const val NOD_Y = 124f
        private val NOD = RectF(580f, 30f, 872f, 242f)
        private const val NOD_COLUMNS = 24
        private const val NOD_ROWS = 18

        /** The middle of his low stance. */
        private const val LOW = 586f

        /** In seconds: when the star leaves his hand. */
        private const val THROWS = 0.22f
    }
}
