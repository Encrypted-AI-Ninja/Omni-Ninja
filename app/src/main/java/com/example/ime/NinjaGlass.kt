package com.example.ime

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.carbonBrush
import com.example.ui.drawOnce
import com.example.ui.glow

/**
 * The keyboard's own look: keys of glass in a frame of steel, lit green from the left and red from the right.
 *
 * @param solidity from 0 to 1. The app behind the keyboard shines through the rest.
 */
internal class NinjaGlass(private val solidity: Float) {

    // --- Behind the keys ---

    /**
     * The dark case down to the end of the screen, and in it the panel for the keys with steel on its corners.
     *
     * @param bar the height of Android's navigation bar, which stays below the panel
     * @param arm the length of the steel corners
     */
    fun frame(bar: Int, arm: Dp) = Modifier.drawWithCache {
        val steel = arm.toPx()
        val rim = RIM.toPx()
        val case = Rect(0f, OUTSIDE.toPx(), size.width, size.height)
        val panel = Rect(rim, case.top + rim, size.width - rim, size.height - bar - rim)
        val corner = CornerRadius(steel * 0.42f)
        val glass = Path().apply { addRoundRect(RoundRect(panel, corner)) }
        // With a hole for the panel: two see-through layers would hide more than the user wants.
        val around = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(RoundRect(case, topLeft = CornerRadius(steel / 2), topRight = CornerRadius(steel / 2)))
            addRoundRect(RoundRect(panel, corner))
        }
        val dark = Brush.horizontalGradient(listOf(Color(0xFF051A13), Color(0xFF050D0E), Color(0xFF0D0A0E)))
        val pane = Brush.horizontalGradient(listOf(Color(0xFF1C2B2B), Color(0xFF192123), Color(0xFF231F23)), panel.left, panel.right)
        val green = light(Offset(panel.left, panel.top + panel.height * 0.2f), panel.width * 0.75f, Color(0xFF4FC58F).copy(alpha = 0.08f))
        val red = light(Offset(panel.right, panel.bottom), panel.width * 0.6f, Color(0xFFE0483F).copy(alpha = 0.16f))
        val reflection = reflection(panel)
        val edge = Brush.linearGradient(
            0f to Color(0xFF86D3B8), 0.4f to Color(0xFF56706B), 1f to Color(0xFF6A5E61),
            start = panel.topLeft, end = panel.bottomRight,
        )
        val weave = carbonBrush()
        val leftLight = Brush.verticalGradient(0.35f to Green.copy(alpha = 0f), 0.55f to Green, 0.75f to Green.copy(alpha = 0f), startY = panel.top, endY = panel.bottom)
        val rightLight = Brush.verticalGradient(0.45f to Red.copy(alpha = 0f), 0.68f to Red, 0.9f to Red.copy(alpha = 0f), startY = panel.top, endY = panel.bottom)
        onDrawBehind {
            drawPath(around, dark, alpha = solidity)
            drawPath(around, red, alpha = solidity)
            for (layer in listOf(pane, green, red)) drawPath(glass, layer, alpha = solidity)
            clipPath(glass) {
                val band = 7.dp.toPx()
                for (i in 0 until BANDS) drawRect(weave, Offset(panel.left, panel.top + i * band), Size(panel.width, band), alpha = solidity * (1 - i / BANDS.toFloat()))
            }
            clipPath(glass) { drawPath(reflection, Color.White, alpha = 0.025f * solidity) }
            drawPath(glass, edge, alpha = 0.8f, style = Stroke(1.1.dp.toPx()))
            val wide = 1.8.dp.toPx()
            drawRect(leftLight, Offset(panel.left - wide / 2, panel.top), Size(wide, panel.height))
            drawRect(rightLight, Offset(panel.right - wide / 2, panel.top), Size(wide, panel.height))
            steelCorners(panel.inflate(rim - 0.5.dp.toPx()), steel)
        }
    }

    private fun light(center: Offset, reach: Float, color: Color) = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, reach)

    /** A slanting strip of light, as on a window. */
    private fun reflection(panel: Rect) = Path().apply {
        val slant = panel.height * 0.45f
        moveTo(panel.left + panel.width * 0.62f, panel.top)
        lineTo(panel.left + panel.width * 0.86f, panel.top)
        lineTo(panel.left + panel.width * 0.86f - slant, panel.bottom)
        lineTo(panel.left + panel.width * 0.62f - slant, panel.bottom)
        close()
    }

    // --- Steel ---

    private fun DrawScope.steelCorners(area: Rect, arm: Float) {
        val corner = steelCorner(arm)
        for (isTop in listOf(true, false)) for (isLeft in listOf(true, false)) {
            withTransform({
                translate(if (isLeft) area.left else area.right, if (isTop) area.top else area.bottom)
                scale(if (isLeft) 1f else -1f, if (isTop) 1f else -1f, Offset.Zero)
            }) {
                // The light comes from the upper left.
                val light = (if (isTop) 0.6f else 0.3f) + (if (isLeft) 0.4f else 0.1f)
                val dark = lerp(Color(0xFF4A5457), Color(0xFF8B9C9B), light)
                val bright = lerp(Color(0xFF7C8588), Color(0xFFD9E5E4), light)
                val along = Brush.linearGradient(0f to dark, 0.35f to lerp(dark, bright, 0.6f), 0.6f to lerp(dark, bright, 0.3f), 1f to bright, start = Offset(0f, arm), end = Offset(arm, 0f))
                drawPath(corner, Color(0xFF0A0F10), alpha = 0.7f, style = Stroke(arm * 0.08f))
                drawPath(corner, along)
                drawPath(corner, Color(0xFFEAF2F2), alpha = 0.5f + 0.45f * light, style = Stroke(arm * 0.027f))
                for (screw in listOf(Offset(arm * 0.72f, arm * 0.1f), Offset(arm * 0.1f, arm * 0.72f))) {
                    drawCircle(Color(0xFF1A2123), arm * 0.052f, screw, alpha = 0.9f)
                    drawCircle(bright, arm * 0.036f, screw)
                    drawLine(Color(0xFF2A3336), screw - Offset(arm * 0.024f, arm * 0.024f), screw + Offset(arm * 0.024f, arm * 0.024f), arm * 0.014f)
                }
            }
        }
    }

    /** Turns an icon into metal, with the light from above. */
    fun metal() = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color(0xFFEBF1F1), Silver, Color(0xFF87939A))), blendMode = BlendMode.SrcIn)
    }

    /** For the upper left corner. The other ones are the same in a mirror. */
    private fun steelCorner(arm: Float) = Path().apply {
        val thick = arm * 0.2f
        val outer = arm * 0.5f
        val inner = outer - thick
        moveTo(arm, 0f)
        lineTo(outer, 0f)
        arcTo(Rect(Offset.Zero, Size(outer * 2, outer * 2)), 270f, -90f, forceMoveTo = false)
        lineTo(0f, arm)
        lineTo(thick, arm - thick)
        lineTo(thick, outer)
        arcTo(Rect(Offset(thick, thick), Size(inner * 2, inner * 2)), 180f, 90f, forceMoveTo = false)
        lineTo(arm - thick, thick)
        close()
    }

    // --- Glass ---

    fun key(isPressed: () -> Boolean) = Modifier.drawWithCache {
        val area = keyArea()
        val glass = glass(area, KEY_CORNER.toPx(), light = 1f)
        val lit = lit(area, KEY_CORNER.toPx())
        onDrawBehind {
            glass()
            if (isPressed()) lit()
        }
    }

    /** A key that does more than type a sign. A red light runs around it. */
    fun command(isPressed: () -> Boolean) = Modifier
        .drawOnce(room = 7.dp) {
            val area = keyArea()
            val line = Path().apply { addRoundRect(RoundRect(area, CornerRadius(KEY_CORNER.toPx()))) }
            glow(line, Red, 6.dp, 0.9f)
            drawPath(line, Color(0xFFF06361), style = Stroke(1.5.dp.toPx()))
        }
        .drawWithCache {
            val step = 2.4.dp.toPx()
            val area = keyArea().deflate(step)
            val glass = glass(area, KEY_CORNER.toPx() - step, light = 0.5f)
            val lit = lit(area, KEY_CORNER.toPx() - step)
            onDrawBehind {
                glass()
                if (isPressed()) lit()
            }
        }

    /** A tool in the strip above the keys. */
    fun pill(isOpen: Boolean, isLit: Boolean) = Modifier
        .padding(start = 2.5.dp, end = 2.5.dp, top = 8.5.dp, bottom = 6.5.dp)
        .drawWithCache {
            val area = Rect(Offset.Zero, size).deflate(0.6.dp.toPx())
            val glass = glass(area, area.minDimension / 2, light = 1f)
            val lit = lit(area, area.minDimension / 2)
            onDrawBehind {
                glass()
                if (isLit) {
                    drawRoundRect(Green, area.topLeft, area.size, CornerRadius(area.minDimension / 2), alpha = 0.10f)
                    drawRoundRect(Green, area.topLeft, area.size, CornerRadius(area.minDimension / 2), alpha = 0.75f, style = Stroke(1.4.dp.toPx()))
                }
                if (isOpen) lit()
            }
        }
        .clip(CircleShape)

    /** A pane for a text. One that can be tapped is raised, the others are sunken. */
    fun pane(isRaised: Boolean) = Modifier.drawWithCache {
        val area = Rect(Offset.Zero, size).deflate(0.6.dp.toPx())
        val corner = 9.dp.toPx()
        val glass = glass(area, corner, light = 1f)
        onDrawBehind {
            if (isRaised) return@onDrawBehind glass()
            drawRoundRect(Night, area.topLeft, area.size, CornerRadius(corner), alpha = 0.5f)
            drawRoundRect(Edge, area.topLeft, area.size, CornerRadius(corner), alpha = 0.28f, style = Stroke(1.dp.toPx()))
        }
    }

    /** Light on a pane, a bright edge around it and a shadow below it. */
    private fun Density.glass(area: Rect, radius: Float, light: Float): DrawScope.() -> Unit {
        fun down(color: Color, vararg steps: Pair<Float, Float>) =
            Brush.verticalGradient(*Array(steps.size) { steps[it].first to color.copy(alpha = steps[it].second * light) }, startY = area.top, endY = area.bottom)
        val face = down(Color.White, 0f to 0.115f, 0.5f to 0.06f, 1f to 0.02f)
        val edge = down(Edge, 0f to 0.48f, 0.5f to 0.32f, 1f to 0.3f)
        val lowerEdge = down(Edge, 0.5f to 0f, 1f to 0.17f)
        val shadow = down(Color.Black, 0.5f to 0f, 1f to 0.5f)
        val round = CornerRadius(radius)
        val inner = area.deflate(2.dp.toPx())
        val bevel = area.deflate(3.4.dp.toPx())
        return {
            // Otherwise nobody could read the keys on a bright app behind a see-through keyboard.
            if (solidity < 1f) drawRoundRect(Night, area.topLeft, area.size, round, alpha = 0.8f * (1 - solidity))
            drawRoundRect(shadow, area.topLeft + Offset(0f, 1.3.dp.toPx()), area.size, round, style = Stroke(1.8.dp.toPx()))
            drawRoundRect(face, area.topLeft, area.size, round)
            // The bevel: the glass is thicker in its middle.
            drawRoundRect(Edge, bevel.topLeft, bevel.size, CornerRadius((radius - 3.4.dp.toPx()).coerceAtLeast(0f)), alpha = 0.10f * light, style = Stroke(1.dp.toPx()))
            drawRoundRect(lowerEdge, inner.topLeft, inner.size, CornerRadius(radius - 2.dp.toPx()), style = Stroke(0.8.dp.toPx()))
            drawRoundRect(edge, area.topLeft, area.size, round, style = Stroke(1.1.dp.toPx()))
        }
    }

    /** Green light in a pane, under a finger or while its panel is open. */
    private fun Density.lit(area: Rect, radius: Float): DrawScope.() -> Unit = {
        drawRoundRect(Green, area.topLeft, area.size, CornerRadius(radius), alpha = 0.28f)
        drawRoundRect(Green, area.topLeft, area.size, CornerRadius(radius), style = Stroke(1.3.dp.toPx()))
    }

    private fun Density.keyArea(size: Size) = Rect(3.2.dp.toPx(), 3.8.dp.toPx(), size.width - 3.2.dp.toPx(), size.height - 3.8.dp.toPx())

    private fun CacheDrawScope.keyArea() = keyArea(size)

    private fun DrawScope.keyArea() = keyArea(size)

    companion object {
        val Words = Color(0xFFEAF3F0)
        val Silver = Color(0xFFB9C1C4)

        /** For throwing something away. */
        val Orange = Color(0xFFE8916C)

        private val Green = KeyboardTheme.NinjaGlass.accent
        private val Red = Color(0xFFE8413F)
        private val Night = Color(0xFF0B1113)
        private val Edge = Color(0xFFD3E6E0)

        private val KEY_CORNER = 8.dp

        /** The carbon is strongest at the top, and gone where the letters begin. */
        private const val BANDS = 20

        /** Above the case. Here the star on the AI button sticks out. */
        private val OUTSIDE = 1.dp

        /** Between the edge of the case and the panel. */
        private val RIM = 3.dp

        /** How much room the keys leave for the frame. */
        val TOP = 4.dp
        val SIDE = 5.5.dp
        val BOTTOM = 5.dp
    }
}
