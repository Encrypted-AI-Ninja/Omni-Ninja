package com.example.ime

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.example.ui.theme.Inconsolata
import com.example.ui.theme.Night
import com.example.ui.theme.Orbitron
import com.example.ui.theme.RobotoCondensed
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SteelPit

/** How the keyboard is drawn: the user's theme and colors, or almost nothing while it is hidden. */
class KeyLook(settings: KeyboardSettings, private val isHidden: Boolean) {
    private val theme = settings.theme
    private val isForged = theme == KeyboardTheme.ForgedSteel
    private val solidity = settings.solidity / 100f
    private val ninja = NinjaGlass(solidity)

    /** Ninja Glass has parts that no other theme has, such as the pills in the strip. */
    val isNinja = theme == KeyboardTheme.NinjaGlass
    val hasStars = isNinja && !isHidden

    val letters = settings.letters.unlessHidden()

    /** Icons and everything that stands out. */
    val accent = settings.icons.unlessHidden()

    /** Whole words: on buttons and in texts. */
    val words = if (isNinja) NinjaGlass.Words.unlessHidden() else letters

    /** The icons in the strip. */
    val tools = if (isNinja) NinjaGlass.Silver.unlessHidden() else letters

    /** The crosses for throwing something away. */
    val crosses = if (isNinja) NinjaGlass.Orange else accent

    private fun Color.unlessHidden() = if (isHidden) copy(alpha = HIDDEN) else this

    /** Keeps the letters readable when the app behind the keyboard shows through. */
    val shade = if (isHidden || solidity < 1f) Shadow(Night.copy(alpha = if (isHidden) 0.35f else 0.8f), Offset(0f, 1f), 3f) else null

    /** The light that a text in this color gives off, or null. White texts shine in the color of the theme. */
    fun glow(ink: Color): Color? {
        if (!isNinja) return null
        val isWhite = minOf(ink.red, ink.green, ink.blue) > 0.8f
        return if (isWhite) accent.copy(alpha = 0.6f) else ink.copy(alpha = 0.4f)
    }

    private val ownFont = settings.font.family
    val keyFont = ownFont ?: if (isNinja) Orbitron else Inconsolata
    val wordFont = ownFont ?: if (isNinja) RobotoCondensed else Inconsolata

    /** For whole sentences. */
    val readingFont = ownFont ?: Inconsolata

    /** The user's own sizes. */
    val keyScale = settings.keyTextSize / 100f
    val panelScale = settings.panelTextSize / 100f

    /** The size of the signs on keys this large. The letters of Ninja Glass are wide. */
    fun signSize(width: Dp, height: Dp) = if (keyFont == Orbitron) min(height * 0.42f, width * 0.54f) else height * 0.44f

    /** How far a word on a key stays away from its sides, where Ninja Glass has its red light. */
    val edge = if (isNinja) 8.dp else 4.dp

    private val isGoldEnter = isForged && !isHidden

    /** Letters or the icon on a key. */
    fun ink(key: Key): Color = when {
        key == Key.Enter && isGoldEnter -> Night
        isNinja || key.isTyped || key == Key.Enter && !isForged -> letters
        else -> accent
    }

    private val Key.isTyped get() = this is Key.Sign || this is Key.Macro || this == Key.Space

    // --- Behind the keys ---

    /** How much room the keys leave for the frame. */
    val top = if (isNinja) NinjaGlass.TOP else 0.dp
    val side = if (isNinja) NinjaGlass.SIDE else 3.dp
    val bottom = if (isNinja) NinjaGlass.BOTTOM else 4.dp

    /**
     * @param bar the height of Android's navigation bar, over which the keyboard reaches
     * @param arm the length of steel corners
     */
    fun frame(bar: Int, arm: Dp = 34.dp) = if (isNinja && !isHidden) ninja.frame(bar, arm) else Modifier.drawWithCache {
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
    fun plate(key: Key, isPressed: () -> Boolean) = when {
        isHidden -> Modifier.drawWithCache {
            val area = inside(3.dp, 3.5.dp)
            val round = rounded(area, 8.dp.toPx())
            val line = 1.2.dp.toPx()
            onDrawBehind {
                // A shadow under the line, so that it can be seen on bright pages as well.
                translate(0f, line) { drawPath(round, Color.Black, alpha = HIDDEN * 0.7f, style = Stroke(line)) }
                drawPath(round, theme.accent, alpha = HIDDEN, style = Stroke(line))
                if (isPressed()) drawPath(round, theme.accent, alpha = HIDDEN)
            }
        }
        isNinja -> if (key.isTyped || key == Key.Turn(Page.Emoji)) ninja.key(isPressed) else ninja.command(isPressed)
        isForged -> Modifier.drawWithCache { steel(key, isPressed) }
        else -> Modifier.drawWithCache { glass(key, isPressed) }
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

    /** Lets an icon in the strip shine like metal. */
    fun metal() = if (isNinja && !isHidden) ninja.metal() else Modifier

    /** What a button in the strip stands on. Only Ninja Glass has something there. */
    fun pill(isOpen: Boolean, isLit: Boolean = false) = if (isNinja && !isHidden) ninja.pill(isOpen, isLit) else Modifier

    /** A pane for a text in one of the panels. */
    fun pane(isButton: Boolean = false) = if (isNinja) ninja.pane(isRaised = isButton) else Modifier.drawWithCache {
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
        /** How much ink is left while the user looks through the keyboard. */
        const val HIDDEN = 0.22f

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
