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
import androidx.compose.ui.geometry.Size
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

// --- The glass look ---

/** Dark glass in a line of light. [stripes] makes it a warning. */
private fun glassForge(
    light: Color,
    ink: Color = Color.White,
    cut: Dp = 10.dp,
    height: Dp = 51.dp,
    textSize: TextUnit = 15.6.sp,
    side: Dp = 13.dp,
    tint: Color = Color.Transparent,
    stripes: Color? = null,
) = Forge(ink, cut, height, textSize, side = side) { lit ->
    val line = plate(0.9.dp, cut)
    if (lit) glow(line, light, 11.dp, 0.75f)
    drawPath(line, Color(0xFF0C1012))
    val pane = plate(4.4.dp, cut)
    drawPath(pane, Brush.verticalGradient(listOf(Color(0xFF30373B), Color(0xFF1D2327), Color(0xFF171C1F))))
    drawPath(pane, tint)
    clipPath(pane) {
        for (x in listOf(4.dp.toPx(), size.width - 30.dp.toPx())) hatch(x, 24.dp.toPx(), Color.White.copy(alpha = 0.035f))
        if (stripes != null) for (top in listOf(4.4.dp.toPx(), size.height - 11.dp.toPx())) hazardStripes(top, 6.6.dp.toPx(), stripes)
        // The light from above lies on the upper half of the glass.
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.02f)), 0f, size.height * 0.46f), size = Size(size.width, size.height * 0.46f))
        flare(Offset(size.width / 2, size.height), size.width * 0.45f, 13.dp.toPx(), light.copy(alpha = if (lit) 0.24f else 0.06f))
    }
    drawPath(pane, HAIRLINE, style = Stroke(1.dp.toPx()))
    drawPath(line, light.copy(alpha = if (lit) 1f else 0.5f), style = Stroke(1.6.dp.toPx()))
}

private val RED_LINE = Color(0xFFF4605C)
private val GREEN_LINE = Color(0xFF57D88B)

/** With worn red hazard stripes. */
val HazardForge = glassForge(RED_LINE, stripes = Color(0xFF7E3036))

/** What plays or moves. */
val NeonForge = glassForge(RED_LINE)

/** The one thing to do on a card. */
val GreenPlateForge = glassForge(GREEN_LINE, height = 63.dp, textSize = 19.5.sp, side = 14.dp, tint = GREEN_LINE.copy(alpha = 0.10f))

/** The same for what can't be taken back. */
val RedPlateForge = glassForge(RED_LINE, height = 64.dp, textSize = 19.5.sp, side = 14.dp, tint = RED_LINE.copy(alpha = 0.08f))

val GreenGlassForge = glassForge(GREEN_LINE, cut = 9.dp, height = 50.dp, textSize = 15.4.sp, side = 16.dp)

/** For what stops, removes or forgets something. Its words are red, too. */
val RedGlassForge = glassForge(RED_LINE, Color(0xFFFF9C95), cut = 9.dp, height = 50.dp, textSize = 15.4.sp, side = 16.dp)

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
