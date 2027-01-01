package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.*
import kotlin.random.Random

/** What a button is made of. Each one is a kind of button in the design. */
class Forge(
    val ink: Color,
    val cut: Dp,
    val height: Dp,
    val textSize: TextUnit,
    val font: FontFamily = Rajdhani,
    val weight: FontWeight = FontWeight.Bold,
    val side: Dp = 14.dp,
    /** Draws the button. It gets no glow while the button is switched off. */
    val draw: DrawScope.(lit: Boolean) -> Unit,
)

@Composable
fun ForgedButton(
    label: String,
    forge: Forge,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null,
    iconTint: Color = forge.ink,
    iconSize: Dp = 24.dp,
    subLabel: String? = null,
    centered: Boolean = true,
    wraps: Boolean = false,
    decoration: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .alpha(if (enabled) 1f else 0.45f)
            .defaultMinSize(minHeight = forge.height)
            .drawOnce(room = 20.dp) { forge.draw(this, enabled) }
            .clip(CutCornerShape(forge.cut))
            .clickable(enabled, role = Role.Button, onClick = onClick),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        decoration()
        Row(
            Modifier.padding(horizontal = forge.side, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(iconSize))
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    label,
                    if (wraps) Modifier else Modifier.shrinkToFit(),
                    color = forge.ink,
                    fontFamily = forge.font,
                    fontWeight = forge.weight,
                    fontSize = forge.textSize,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 4f)),
                )
                if (subLabel != null) {
                    Text(
                        subLabel,
                        Modifier.shrinkToFit(),
                        color = Color(0xFFF79B93),
                        fontFamily = forge.font,
                        fontSize = forge.textSize * 0.87f,
                    )
                }
            }
        }
    }
}

/** A plain word to tap, for the way out of a dialog. */
@Composable
fun TextAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Text(
        label,
        modifier
            .minimumInteractiveComponentSize()
            .clip(CutCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .shrinkToFit(),
        color = look.accent,
        fontFamily = look.headingFont,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
    )
}

/** The quiz button, with a throwing knife at each end. */
@Composable
fun QuizButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ForgedButton(label, SteelForge, onClick, modifier) {
        val knife = painterResource(R.drawable.ic_kunai)
        Image(knife, null, Modifier.align(AbsoluteAlignment.TopLeft).padding(7.dp).size(25.dp, 29.dp))
        Image(knife, null, Modifier.align(AbsoluteAlignment.BottomRight).padding(7.dp).size(25.dp, 29.dp).rotate(180f))
    }
}

// --- The gold look ---

/** Grey steel with worn red hazard stripes. */
val HazardForge = Forge(Snow, 10.dp, 51.dp, 15.6.sp, side = 13.dp) {
    steelFrame(10.dp)
    val panel = plate(5.4.dp, 10.dp)
    drawPath(panel, Brush.verticalGradient(listOf(Color(0xFF282D32), Color(0xFF1A1F23))))
    clipPath(panel) {
        for (top in listOf(5.4.dp.toPx(), size.height - 12.dp.toPx())) hazardStripes(top, 6.6.dp.toPx(), Color(0xFF7E3036))
    }
    drawPath(panel, HAIRLINE, style = Stroke(1.dp.toPx()))
}

/** Glowing red glass in a double red line. */
val NeonForge = Forge(Color.White, 12.dp, 51.dp, 15.6.sp, side = 13.dp) { lit ->
    val outer = rounded(0.8.dp, 13.dp)
    if (lit) glow(outer, LampRed, 13.dp)
    drawPath(outer, Color(0xFF5B141A))
    drawPath(outer, Color(0xFFCB434B), style = Stroke(1.5.dp.toPx()))
    val glass = rounded(4.6.dp, 10.dp)
    drawPath(
        glass,
        Brush.verticalGradient(
            0f to Color(0xFFC92832), 0.25f to Color(0xFF9A1E27), 0.55f to Color(0xFF8A1B23), 0.8f to Color(0xFFA5202A), 1f to Color(0xFFCF2A34),
        ),
    )
    clipPath(glass) {
        glow(glass, LampRed, 9.dp, if (lit) 0.9f else 0.2f)
        for (y in listOf(4.6.dp.toPx(), size.height - 4.6.dp.toPx())) {
            flare(Offset(size.width / 2, y), size.width * 0.4f, 11.dp.toPx(), LampRed.copy(alpha = 0.7f))
        }
    }
    drawPath(glass, Color(0xFFEF555C), style = Stroke(1.3.dp.toPx()))
    for (y in listOf(4.6.dp.toPx(), size.height - 4.6.dp.toPx())) streak(y, 0.28f, Color(0xFFFF8A8C), lit)
}

/** The big gold plate with corner brackets. */
val GoldPlateForge = Forge(Gold, 10.dp, 63.dp, 19.5.sp) { lit ->
    val line = plate(1.4.dp, 10.dp, topStep = Step(0.375f, 7.dp))
    if (lit) glow(line, Color(0xFFE8A63C), 14.dp, 0.8f)
    drawPath(line, Color(0xFF17150F))
    val panel = plate(6.dp, 10.dp, topStep = Step(0.375f, 2.4.dp), sideStep = Step(0.40f, 2.4.dp))
    drawPath(panel, Brush.verticalGradient(listOf(Color(0xFF4A3C22), Color(0xFF383020), Color(0xFF383020), Color(0xFF4A3C22))))
    clipPath(panel) {
        hatch(0f, 58.dp.toPx(), Gold.copy(alpha = 0.13f))
        hatch(size.width - 58.dp.toPx(), 58.dp.toPx(), Gold.copy(alpha = 0.13f))
    }
    clipPath(line) {
        for (y in listOf(8.4.dp.toPx(), size.height - 8.4.dp.toPx())) {
            flare(Offset(size.width / 2, y), size.width * 0.3f, 12.dp.toPx(), Color(0xFFE8A63C).copy(alpha = if (lit) 0.55f else 0.15f))
        }
    }
    drawPath(panel, Color(0xFF9A7B45).copy(alpha = 0.8f), style = Stroke(1.dp.toPx()))
    drawPath(line, Color(0xFFBF9653), style = Stroke(1.2.dp.toPx()))
    for (y in listOf(8.4.dp.toPx(), size.height - 8.4.dp.toPx())) streak(y, 0.17f, Color(0xFFFFD58A), lit)

    // Heavy brackets around the four corners, and thin ones inside them.
    eachCorner { x, y ->
        val near = 1.6.dp.toPx()
        val bracket = Path().apply {
            moveTo(x(26.dp.toPx()), y(near))
            lineTo(x(10.dp.toPx()), y(near))
            lineTo(x(near), y(10.dp.toPx()))
            lineTo(x(near), y(21.dp.toPx()))
        }
        drawPath(bracket, Color(0xFFDDAE60), style = Stroke(3.2.dp.toPx()))
        val far = 13.5.dp.toPx()
        val mark = Path().apply {
            moveTo(x(21.dp.toPx()), y(far))
            lineTo(x(far), y(far))
            lineTo(x(far), y(20.dp.toPx()))
        }
        drawPath(mark, Color(0xFFC9A05A), style = Stroke(1.2.dp.toPx()))
    }
    eachSide(reach = 0.17f, from = 0.dp, thick = 4.8.dp) { lamp(it, Color(0xFFEDBB6B), Color(0xFFD5A556), lit) }
}

/** A steel plate in a glowing red line. */
val RedPlateForge = Forge(Color(0xFFF35F5E), 10.dp, 64.dp, 19.5.sp) { lit ->
    val line = plate(0.8.dp, 10.dp)
    if (lit) glow(line, LampRed, 13.dp, 0.8f)
    drawPath(line, Color(0xFF150E11))
    val panel = plate(5.6.dp, 10.dp, topStep = Step(0.36f, 3.4.dp), sideStep = Step(0.33f, 2.6.dp))
    brushed(panel, Color(0xFF2D3339), Color(0xFF21272C))
    clipPath(line) {
        for (y in listOf(8.4.dp.toPx(), size.height - 8.4.dp.toPx())) {
            flare(Offset(size.width / 2, y), size.width * 0.2f, 8.dp.toPx(), LampRed.copy(alpha = if (lit) 0.75f else 0.2f))
        }
    }
    drawPath(panel, Color(0xFF656C71), style = Stroke(1.dp.toPx()))
    for (y in listOf(9.dp.toPx(), size.height - 9.dp.toPx())) streak(y, 0.15f, Color(0xFFFF6A6C), lit)
    drawPath(line, Color(0xFFDD484F), style = Stroke(1.5.dp.toPx()))
    eachSide(reach = 0.17f, from = 4.4.dp, thick = 2.8.dp) { lamp(it, LampRed, LampRed, lit) }
}

/** Dark carbon in a steel frame, with a lamp at each side. [edges] draws the pieces in the top and bottom edge. */
private fun carbonForge(ink: Color, light: Color, sideInset: Dp, edges: DrawScope.(lit: Boolean) -> Unit) =
    Forge(ink, 9.dp, 50.dp, 15.4.sp, side = 16.dp) { lit ->
        steelFrame(9.dp)
        val panel = plate(5.4.dp, 9.dp, topStep = Step(0.46f, 1.6.dp), sideStep = Step(0.44f, 1.8.dp))
        drawPath(panel, Color(0xFF1C2125))
        clipPath(panel) {
            carbonWeave()
            for (y in listOf(0f, size.height)) {
                flare(Offset(size.width / 2, y), size.width * 0.42f, 17.dp.toPx(), light.copy(alpha = if (lit) 0.26f else 0f))
            }
        }
        drawPath(panel, HAIRLINE, style = Stroke(1.dp.toPx()))
        edges(lit)
        eachSide(reach = 0.17f, from = sideInset, thick = 3.4.dp) { lamp(it, light, light, lit) }
    }

val CarbonRedForge = carbonForge(Color(0xFFEE8079), LampRed, sideInset = 4.2.dp) { lit ->
    // Steel, with a thin light along its inner side.
    eachEdge(0.46f) { drawPath(it, Brush.horizontalGradient(listOf(Color(0xFF3C4247), Color(0xFF6B4145), Color(0xFF3C4247)))) }
    for (y in listOf(4.dp.toPx(), size.height - 4.dp.toPx())) {
        flare(Offset(size.width / 2, y), size.width * 0.3f, 9.dp.toPx(), LampRed.copy(alpha = if (lit) 0.5f else 0f))
        streak(y, 0.19f, Color(0xFFFF6A6C), lit)
    }
}
val CarbonGoldForge = carbonForge(Color(0xFFF1CB88), Color(0xFFDFAB55), sideInset = 0.dp) { lit ->
    // Two hatched corners, as if taped off.
    for (x in listOf(0f, size.width)) {
        val reach = if (x == 0f) 34.dp.toPx() else -34.dp.toPx()
        val corner = Path().apply {
            moveTo(x, if (x == 0f) 0f else size.height)
            lineTo(x + reach, if (x == 0f) 0f else size.height)
            lineTo(x, if (x == 0f) 34.dp.toPx() else size.height - 34.dp.toPx())
            close()
        }
        clipPath(plate(6.dp, 9.dp)) { clipPath(corner) { hatch(minOf(x, x + reach), 34.dp.toPx(), Gold.copy(alpha = 0.28f)) } }
    }
    eachEdge(0.46f) { lamp(it, Color(0xFFDFAB55), Color(0xFF9C7336), lit, across = true) }
}

/** Brushed steel, with room for a knife at each end. */
val SteelForge = Forge(Snow, 9.dp, 53.dp, 17.6.sp, side = 44.dp) { steelSlab() }

/** The same without that room, for two buttons side by side. */
val SmallSteelForge = Forge(Snow, 9.dp, 50.dp, 15.6.sp, side = 12.dp) { steelSlab() }

/** The same with reading text, for the answers of a quiz. */
val AnswerForge =
    Forge(Snow, 9.dp, 50.dp, 17.sp, Inconsolata, FontWeight.Medium, side = 16.dp) { steelSlab(bands = false) }

// --- The throwing star look ---

/** A polished frame around dark glass. [tint] colours the glass, and [shine] is the light on the frame. */
private fun chromeForge(
    glass: List<Color> = listOf(Color(0xFF2A3137), Color(0xFF1E2429)),
    tint: Color? = null,
    shine: Color = Color(0xFFD6DADD),
    glows: Boolean = false,
    height: Dp = 47.dp,
    textSize: TextUnit = 17.6.sp,
    font: FontFamily = Inconsolata,
    side: Dp = 16.dp,
) = Forge(Snow, 8.dp, height, textSize, font, side = side) { lit ->
    val frame = plate(0.dp, 8.dp)
    glow(frame, if (lit && glows && tint != null) tint else Color.Black, 10.dp, 0.8f)
    // Light catches the middle of every edge. The corners stay dark.
    drawPath(
        frame,
        Brush.horizontalGradient(
            0f to lerp(shine, CHROME_MID, 0.25f), 0.03f to CHROME_MID, 0.12f to CHROME_DARK, 0.28f to CHROME_MID, 0.5f to shine,
            0.72f to CHROME_MID, 0.88f to CHROME_DARK, 0.97f to CHROME_MID, 1f to lerp(shine, CHROME_MID, 0.25f),
        ),
    )
    drawPath(plate(1.4.dp, 8.dp), Color.Black.copy(alpha = 0.30f))
    drawPath(plate(3.dp, 8.dp), Color(0xFF0B0E10))
    val pane = plate(4.6.dp, 8.dp)
    drawPath(pane, Brush.verticalGradient(glass))
    if (tint != null) clipPath(pane) { glow(pane, tint, 11.dp, if (lit) 0.75f else 0.3f) }
    drawPath(pane, tint?.copy(alpha = 0.75f) ?: HAIRLINE, style = Stroke(1.dp.toPx()))
}

private val CHROME_MID = Color(0xFF8A9095)
private val CHROME_DARK = Color(0xFF596065)
private val GREEN_GLASS = listOf(Color(0xFF203A2E), Color(0xFF1C3027))
private val RED_GLASS = listOf(Color(0xFF45272C), Color(0xFF3B2328))
private val HOT_GLASS = listOf(Color(0xFF7A2629), Color(0xFF6A2023))
private val GREEN_LIGHT = Color(0xFF45C477)
private val RED_LIGHT = Color(0xFFE0474B)

val ChromeForge = chromeForge(textSize = 18.3.sp, side = 20.dp)
val SmallChromeForge = chromeForge(height = 38.dp, textSize = 16.8.sp, side = 14.dp)
val TinyChromeForge = chromeForge(height = 31.dp, textSize = 16.sp, side = 12.dp)
val GreenChromeForge = chromeForge(GREEN_GLASS, GREEN_LIGHT)
val SmallGreenChromeForge = chromeForge(GREEN_GLASS, GREEN_LIGHT, height = 38.dp, textSize = 16.8.sp, side = 14.dp)
val RedChromeForge = chromeForge(RED_GLASS, RED_LIGHT)
val HotChromeForge = chromeForge(HOT_GLASS, RED_LIGHT, glows = true, height = 40.dp, textSize = 16.8.sp, side = 18.dp)

// In the emergency menu the frames themselves are lit.
val SmokeForge = chromeForge(GREEN_GLASS, GREEN_LIGHT, Color(0xFF6CF09B), true, textSize = 17.8.sp, font = RobotoCondensed)
val EmpForge = chromeForge(textSize = 17.8.sp, font = RobotoCondensed)
val CodeRedForge =
    chromeForge(HOT_GLASS, RED_LIGHT, Color(0xFFFF7A70), true, height = 56.dp, textSize = 17.8.sp, font = RobotoCondensed)

// --- Shapes and surfaces ---

/** The middle [share] of an edge, pushed [depth] inward. */
private class Step(val share: Float, val depth: Dp)

/** An eight-sided plate, [inset] from the edges of the button. Every edge can have a step in it. */
private fun DrawScope.plate(inset: Dp, cut: Dp, topStep: Step? = null, sideStep: Step? = null): Path {
    val i = inset.toPx()
    val c = (cut.toPx() - i * 0.586f).coerceAtLeast(1f)
    val (w, h) = size
    val top = topStep?.depth?.toPx() ?: 0f
    val half = w * (topStep?.share ?: 0f) / 2
    val side = sideStep?.depth?.toPx() ?: 0f
    val tall = h * (sideStep?.share ?: 0f) / 2
    return Path().apply {
        moveTo(i + c, i)
        if (topStep != null) {
            lineTo(w / 2 - half - top, i); lineTo(w / 2 - half, i + top)
            lineTo(w / 2 + half, i + top); lineTo(w / 2 + half + top, i)
        }
        lineTo(w - i - c, i); lineTo(w - i, i + c)
        if (sideStep != null) {
            lineTo(w - i, h / 2 - tall - side); lineTo(w - i - side, h / 2 - tall)
            lineTo(w - i - side, h / 2 + tall); lineTo(w - i, h / 2 + tall + side)
        }
        lineTo(w - i, h - i - c); lineTo(w - i - c, h - i)
        if (topStep != null) {
            lineTo(w / 2 + half + top, h - i); lineTo(w / 2 + half, h - i - top)
            lineTo(w / 2 - half, h - i - top); lineTo(w / 2 - half - top, h - i)
        }
        lineTo(i + c, h - i); lineTo(i, h - i - c)
        if (sideStep != null) {
            lineTo(i, h / 2 + tall + side); lineTo(i + side, h / 2 + tall)
            lineTo(i + side, h / 2 - tall); lineTo(i, h / 2 - tall - side)
        }
        lineTo(i, i + c)
        close()
    }
}

private fun DrawScope.rounded(inset: Dp, radius: Dp): Path {
    val i = inset.toPx()
    return Path().apply {
        addRoundRect(
            RoundRect(i, i, size.width - i, size.height - i, CornerRadius(radius.toPx())),
        )
    }
}

/** Calls [draw] for each corner, with functions that count inward from that corner. */
private fun DrawScope.eachCorner(draw: (x: (Float) -> Float, y: (Float) -> Float) -> Unit) {
    for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
        draw({ if (right) size.width - it else it }, { if (bottom) size.height - it else it })
    }
}

/** Calls [draw] with a plate in the middle of the top edge, and then of the bottom edge. */
private fun DrawScope.eachEdge(share: Float, draw: (Path) -> Unit) {
    val half = size.width * share / 2
    val thick = 3.4.dp.toPx()
    for (bottom in listOf(false, true)) {
        fun y(down: Float) = if (bottom) size.height - down else down
        draw(
            Path().apply {
                moveTo(size.width / 2 - half - thick, y(0.4.dp.toPx()))
                lineTo(size.width / 2 + half + thick, y(0.4.dp.toPx()))
                lineTo(size.width / 2 + half, y(0.4.dp.toPx() + thick))
                lineTo(size.width / 2 - half, y(0.4.dp.toPx() + thick))
                close()
            },
        )
    }
}

/** Calls [draw] with a plate in the middle of the left side, and then of the right side. */
private fun DrawScope.eachSide(reach: Float, from: Dp, thick: Dp, draw: (Path) -> Unit) {
    val half = size.height * reach
    for (right in listOf(false, true)) {
        fun x(inward: Float) = if (right) size.width - inward else inward
        draw(
            Path().apply {
                moveTo(x(from.toPx()), size.height / 2 - half - thick.toPx() * 0.7f)
                lineTo(x((from + thick).toPx()), size.height / 2 - half)
                lineTo(x((from + thick).toPx()), size.height / 2 + half)
                lineTo(x(from.toPx()), size.height / 2 + half + thick.toPx() * 0.7f)
                close()
            },
        )
    }
}

/** Fills a plate with light that is brightest in its middle. */
private fun DrawScope.lamp(plate: Path, light: Color, ends: Color, lit: Boolean, across: Boolean = false) {
    val area = plate.getBounds()
    if (lit) glow(plate, light, 9.dp, 0.6f)
    val colors = if (lit) listOf(ends, light, lerp(light, Color.White, 0.45f), light, ends) else listOf(ends, light, ends)
    drawPath(
        plate,
        if (across) Brush.horizontalGradient(colors, area.left, area.right) else Brush.verticalGradient(colors, area.top, area.bottom),
    )
}

/** A thin line of light across the middle, [share] of the width to each side. */
private fun DrawScope.streak(y: Float, share: Float, light: Color, lit: Boolean) {
    flare(Offset(size.width / 2, y), size.width * share, 1.3.dp.toPx(), light.copy(alpha = if (lit) 1f else 0.3f))
}

private val HAIRLINE = Color(0xFF585F64)

/** A grey steel rim with a dark groove inside it. */
private fun DrawScope.steelFrame(cut: Dp) {
    val rim = plate(0.dp, cut)
    glow(rim, Color.Black, 7.dp, 0.8f)
    drawPath(
        rim,
        Brush.verticalGradient(0f to Color(0xFF454B50), 0.16f to Color(0xFF32383D), 0.84f to Color(0xFF292E33), 1f to Color(0xFF3C4247)),
    )
    drawPath(plate(0.5.dp, cut), Color(0xFF666D72), style = Stroke(1.dp.toPx()))
    drawPath(plate(3.8.dp, cut), Color(0xFF0D1012))
}

private fun DrawScope.steelSlab(bands: Boolean = true) {
    steelFrame(9.dp)
    val panel = plate(5.4.dp, 9.dp, topStep = if (bands) Step(0.40f, 2.dp) else null)
    brushed(panel, Color(0xFF2C3135), Color(0xFF1F2428))
    if (bands) {
        // The shine of polished metal in the middle.
        clipPath(panel) { flare(Offset(size.width / 2, size.height / 2), size.width * 0.28f, size.height * 0.8f, Color.White.copy(alpha = 0.09f)) }
        eachEdge(0.40f) { lamp(it, Color(0xFF747B80), Color(0xFF454B50), lit = false, across = true) }
    }
    drawPath(panel, HAIRLINE, style = Stroke(1.dp.toPx()))
}

/** Fills a plate with steel that has fine sideways scratches. */
private fun DrawScope.brushed(plate: Path, top: Color, bottom: Color) {
    drawPath(plate, Brush.verticalGradient(listOf(top, bottom)))
    val scratches = Random(7)
    clipPath(plate) {
        repeat((size.width * size.height / 1.6.dp.toPx() / 26.dp.toPx()).toInt()) {
            val start = Offset(size.width * (scratches.nextFloat() * 1.2f - 0.2f), size.height * scratches.nextFloat())
            val end = start.copy(x = start.x + (10 + 60 * scratches.nextFloat()).dp.toPx())
            val color = if (scratches.nextBoolean()) Color.White else Color.Black
            drawLine(color.copy(alpha = 0.035f), start, end, 0.6.dp.toPx())
        }
    }
}

private fun DrawScope.carbonWeave() {
    val step = 5.5.dp.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(Color.White.copy(alpha = 0.045f), Offset(x, size.height), Offset(x + size.height * 0.8f, 0f), step * 0.45f)
        x += step
    }
}

/** Slanted red bars from [top], [height] tall. */
private fun DrawScope.hazardStripes(top: Float, height: Float, color: Color) {
    val step = 11.dp.toPx()
    var x = 4.dp.toPx()
    while (x < size.width) {
        val bar = Path().apply {
            moveTo(x + height, top); lineTo(x + height + step * 0.52f, top)
            lineTo(x + step * 0.52f, top + height); lineTo(x, top + height)
            close()
        }
        drawPath(bar, color)
        x += step
    }
}

/** Fine slanted lines over part of a plate. */
private fun DrawScope.hatch(left: Float, width: Float, color: Color) {
    val step = 3.dp.toPx()
    var x = left
    while (x < left + width) {
        drawLine(color, Offset(x - size.height * 0.45f, size.height), Offset(x + size.height * 0.45f, 0f), 1.dp.toPx())
        x += step
    }
}
