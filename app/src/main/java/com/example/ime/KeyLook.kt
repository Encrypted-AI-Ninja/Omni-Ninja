package com.example.ime

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.Night
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SteelPit

/** How the keyboard is drawn: the user's theme and colors, or almost nothing while it is hidden. */
class KeyLook(settings: KeyboardSettings, private val isHidden: Boolean) {
    private val theme = settings.theme
    private val isForged = theme == KeyboardTheme.ForgedSteel
    private val solidity = settings.solidity / 100f

    val letters = if (isHidden) settings.letters.copy(alpha = HIDDEN) else settings.letters

    /** Icons and everything that stands out. */
    val accent = if (isHidden) settings.icons.copy(alpha = HIDDEN) else settings.icons

    /** Keeps the letters readable when the app behind the keyboard shows through. */
    val shade = if (isHidden || solidity < 1f) Shadow(Night.copy(alpha = if (isHidden) 0.35f else 0.8f), Offset(0f, 1f), 3f) else null

    private val isGoldEnter = isForged && !isHidden

    /** Letters or the icon on a key. */
    fun ink(key: Key): Color = when {
        key == Key.Enter && isGoldEnter -> Night
        key.isTyped || key == Key.Enter && !isForged -> letters
        else -> accent
    }

    private val Key.isTyped get() = this is Key.Sign || this is Key.Macro || this == Key.Space

    // --- Behind the keys ---

    fun frame() = Modifier.drawWithCache {
        if (isHidden) return@drawWithCache onDrawBehind {}
        val corner = 16.dp.toPx()
        val line = 1.2.dp.toPx()
        // Runs past the bottom, where the screen ends.
        val area = Rect(line / 2, line / 2, size.width - line / 2, size.height + corner * 2)
        val shape = if (isForged) octagon(area, corner) else rounded(area, corner)
        val fill = Brush.verticalGradient(listOf(theme.top, theme.bottom))
        val fadesDown = Brush.verticalGradient(listOf(theme.accent, theme.accent.copy(alpha = 0.12f)), 0f, 48.dp.toPx())
        val grid = if (isForged) null else grid()
        onDrawBehind {
            drawPath(shape, fill, alpha = solidity)
            if (grid != null) drawPath(grid, theme.accent.copy(alpha = 0.05f), style = Stroke(1.dp.toPx()))
            drawPath(shape, fadesDown, alpha = if (isForged) 0.8f else 0.6f, style = Stroke(line))
        }
    }

    private fun CacheDrawScope.grid() = Path().apply {
        val step = 24.dp.toPx()
        var x = step
        while (x < size.width) {
            moveTo(x, 0f); lineTo(x, size.height)
            x += step
        }
        var y = step
        while (y < size.height) {
            moveTo(0f, y); lineTo(size.width, y)
            y += step
        }
    }

    // --- Keys ---

    /** The plate of a key, which lights up under the finger. */
    fun plate(key: Key, isPressed: () -> Boolean) = Modifier.drawWithCache {
        when {
            isHidden -> onDrawBehind {
                if (isPressed()) drawRect(theme.accent.copy(alpha = HIDDEN))
            }
            isForged -> steel(key, isPressed)
            else -> glass(key, isPressed)
        }
    }

    /** A plate of steel with cut corners. The enter key is made of gold. */
    private fun CacheDrawScope.steel(key: Key, isPressed: () -> Boolean) = run {
        val area = inside(2.2.dp, 3.2.dp)
        val cut = 5.dp.toPx()
        val line = 1.dp.toPx()
        val rim = octagon(area, cut)
        val face = octagon(area.deflate(line), cut - line * 0.4f)
        val shadow = octagon(area.translate(0f, 1.8.dp.toPx()), cut)
        val (top, bottom) = when {
            key == Key.Enter -> Color(0xFFF2C878) to Color(0xFFB98236)
            key.isTyped -> Color(0xFF394047) to Color(0xFF252B30)
            else -> Color(0xFF232930) to Color(0xFF171C21)
        }
        val edges = if (key == Key.Enter) listOf(Color(0xFFFFE3A6), Color(0xFF7A5623)) else listOf(Color(0xFF7B848A), Color(0xFF3A4146), Color(0xFF2A3035))
        val edge = Brush.verticalGradient(edges, area.top, area.bottom)
        val metal = Brush.verticalGradient(listOf(top, bottom), area.top, area.bottom)
        val lit = Brush.verticalGradient(listOf(lerp(top, theme.accent, 0.75f), lerp(bottom, theme.accent, 0.45f)), area.top, area.bottom)
        val alpha = 0.35f + 0.65f * solidity
        onDrawBehind {
            drawPath(shadow, Color.Black, alpha = 0.55f * alpha)
            drawPath(rim, edge, alpha = alpha)
            drawPath(face, if (isPressed()) lit else metal, alpha = alpha)
            if (isPressed()) drawPath(rim, theme.accent, style = Stroke(line * 1.6f))
        }
    }

    /** A rounded pane with a thin light around it, as on the first Ninja Seek keyboard. */
    private fun CacheDrawScope.glass(key: Key, isPressed: () -> Boolean) = run {
        val area = inside(2.5.dp, 3.5.dp)
        val pane = rounded(area, 8.dp.toPx())
        val fill = when {
            key == Key.Enter -> theme.accent.copy(alpha = 0.5f)
            key.isTyped -> theme.key
            else -> theme.key.copy(alpha = 0.35f)
        }
        onDrawBehind {
            drawPath(pane, if (isPressed()) theme.accent.copy(alpha = 0.55f) else fill)
            drawPath(pane, theme.accent.copy(alpha = if (isPressed()) 1f else 0.25f), style = Stroke(1.dp.toPx()))
        }
    }

    /** A sunken pane for a text in one of the panels. */
    fun pane() = Modifier.drawWithCache {
        val line = 1.dp.toPx()
        val area = Rect(line / 2, line / 2, size.width - line / 2, size.height - line / 2)
        val pane = if (isForged) octagon(area, 5.dp.toPx()) else rounded(area, 8.dp.toPx())
        onDrawBehind {
            if (isForged) drawPath(pane, SteelPit) else drawPath(pane, theme.key)
            drawPath(pane, if (isForged) SteelEdge else theme.accent.copy(alpha = 0.3f), style = Stroke(line))
        }
    }

    private fun CacheDrawScope.inside(side: Dp, top: Dp) =
        Rect(side.toPx(), top.toPx(), size.width - side.toPx(), size.height - top.toPx())

    private companion object {
        /** How much is left of the letters while the keyboard is hidden. */
        const val HIDDEN = 0.2f

        fun rounded(area: Rect, radius: Float) = Path().apply { addRoundRect(RoundRect(area, CornerRadius(radius))) }

        fun octagon(area: Rect, cut: Float) = Path().apply {
            moveTo(area.left + cut, area.top)
            lineTo(area.right - cut, area.top); lineTo(area.right, area.top + cut)
            lineTo(area.right, area.bottom - cut); lineTo(area.right - cut, area.bottom)
            lineTo(area.left + cut, area.bottom); lineTo(area.left, area.bottom - cut)
            lineTo(area.left, area.top + cut)
            close()
        }
    }
}
