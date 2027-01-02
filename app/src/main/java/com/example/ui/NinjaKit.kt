package com.example.ui

import android.graphics.BlurMaskFilter
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.*
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** The design has two looks: green glass for Dojo and Tactical, coral with throwing stars for the rest. */
enum class Look(
    val accent: Color,
    val headingFont: FontFamily,
    val heading: TextUnit,
    val label: TextUnit,
    val body: TextUnit,
    val bodyLine: TextUnit,
    val note: TextUnit,
    val pageMargin: Dp,
    val cardRadius: Dp,
    val cardPadding: PaddingValues,
) {
    Glass(Jade, Rajdhani, 21.sp, 20.sp, 17.5.sp, 22.5.sp, 16.3.sp, 18.dp, 14.dp, PaddingValues(18.dp, 23.dp)),
    Star(Coral, RobotoCondensed, 17.5.sp, 17.8.sp, 15.3.sp, 18.5.sp, 14.6.sp, 16.dp, 8.dp, PaddingValues(16.dp)),
}

val LocalLook = staticCompositionLocalOf { Look.Glass }

/** Puts everything inside it in one of the two looks. */
@Composable
fun Wear(look: Look, content: @Composable () -> Unit) {
    // Replaces Material's reading text, which has wider letters and taller lines than the design. "Animated" keeps the
    // exact width of every letter. Without it a phone rounds them, and lines break in other places than in the design.
    CompositionLocalProvider(
        LocalLook provides look,
        LocalTextStyle provides TextStyle(textMotion = TextMotion.Animated),
        content = content,
    )
}

/** Light around letters. */
@Composable
fun textGlow(color: Color, reach: Dp = 7.dp) =
    Shadow(color, Offset.Zero, with(LocalDensity.current) { reach.toPx() })

// --- Text ---

@Composable
fun Heading(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalLook.current.accent,
    size: TextUnit = LocalLook.current.heading,
) {
    val look = LocalLook.current
    Text(
        text,
        modifier,
        color = color,
        fontFamily = look.headingFont,
        fontWeight = FontWeight.Bold,
        fontSize = size,
        style = LocalTextStyle.current.copy(shadow = if (look == Look.Glass) textGlow(color.copy(alpha = 0.45f)) else null),
    )
}

/** Plain reading text. */
@Composable
fun Body(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Snow,
    textAlign: TextAlign? = null,
) {
    val look = LocalLook.current
    Text(
        text,
        modifier,
        color = color,
        fontFamily = Inconsolata,
        fontWeight = FontWeight.Medium,
        fontSize = look.body,
        lineHeight = look.bodyLine,
        textAlign = textAlign,
    )
}

/** A bold line above smaller text, such as the name of a setting. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Snow) {
    Text(
        text,
        modifier,
        color = color,
        fontFamily = Inconsolata,
        fontWeight = FontWeight.Bold,
        fontSize = LocalLook.current.label,
    )
}

/** Small quiet text. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Mist, textAlign: TextAlign? = null, font: FontFamily? = null) {
    Text(
        text,
        modifier,
        color = color,
        fontFamily = font ?: Inconsolata,
        fontWeight = FontWeight.Medium,
        fontSize = LocalLook.current.note,
        textAlign = textAlign,
    )
}

/** Keeps a label on one line. Where it is too wide for its button, it is drawn smaller, not cut. */
fun Modifier.shrinkToFit() = this then ShrinkToFit

private object ShrinkToFit : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val label = measurable.measure(Constraints(maxWidth = measurable.maxIntrinsicWidth(Constraints.Infinity)))
        val fit = min(1f, constraints.maxWidth / label.width.coerceAtLeast(1).toFloat())
        return layout((label.width * fit).roundToInt(), (label.height * fit).roundToInt()) {
            label.placeWithLayer(0, 0) {
                scaleX = fit
                scaleY = fit
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }

    // Anything that asks how tall the label will be gets the height of the full-size label.
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) =
        measurable.minIntrinsicHeight(Constraints.Infinity)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) =
        measurable.maxIntrinsicHeight(Constraints.Infinity)
}

/** For a button beside text. However large the letters are, the text keeps at least half of the row. */
fun Modifier.atMostHalf() = layout { measurable, constraints ->
    val control = measurable.measure(constraints.copy(maxWidth = maxOf(constraints.minWidth, constraints.maxWidth / 2)))
    layout(control.width, control.height) { control.place(0, 0) }
}

// --- Cards ---

/** [plates] are the card corners that get a riveted metal plate. [art] is drawn under the content. */
@Composable
fun ForgedCard(
    modifier: Modifier = Modifier,
    plates: List<Alignment> = emptyList(),
    edge: Color = SteelEdge,
    padding: PaddingValues = LocalLook.current.cardPadding,
    art: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(LocalLook.current.cardRadius)
    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(CARD_GLASS)
                .carbon(0.5f)
                .border(1.2.dp, edge, shape),
            content = art,
        )
        if (plates.isEmpty() && edge == SteelEdge) Box(Modifier.matchParentSize().steelTips())
        Column(Modifier.fillMaxWidth().padding(padding), content = content)
        plates.forEach { CornerPlate(it) }
    }
}

/** Green light falls in from the upper left, and red light from the lower right. */
internal val CARD_GLASS = Brush.linearGradient(0f to Color(0xFF1B2926), 0.35f to Color(0xFF1A2023), 0.7f to Color(0xFF181C20), 1f to Color(0xFF241B1F))

/** The weave of carbon, so faint that it is more felt than seen. It is a small tile, so even a long card costs nothing. */
internal fun Modifier.carbon(strength: Float = 1f) = drawWithCache {
    val brush = carbonBrush()
    onDrawBehind { drawRect(brush, alpha = strength) }
}

internal fun Density.carbonBrush(): ShaderBrush {
    val half = 3.dp.roundToPx().coerceAtLeast(2)
    val tile = ImageBitmap(half * 2, half * 2)
    CanvasDrawScope().draw(this, LayoutDirection.Ltr, Canvas(tile), Size(half * 2f, half * 2f)) {
        val cell = Size(half.toFloat(), half.toFloat())
        for ((x, y) in listOf(0 to 0, 1 to 1)) {
            val corner = Offset(x * half.toFloat(), y * half.toFloat())
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Black.copy(alpha = 0.10f)), corner.y, corner.y + half), corner, cell)
        }
        for ((x, y) in listOf(1 to 0, 0 to 1)) {
            val corner = Offset(x * half.toFloat(), y * half.toFloat())
            drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f)), corner.x, corner.x + half), corner, cell)
        }
    }
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/** A thin piece of steel around each corner of a card. */
private fun Modifier.steelTips() = drawBehind {
    val arm = 17.dp.toPx()
    val round = 13.dp.toPx()
    for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
        fun x(inward: Float) = if (right) size.width - inward else inward
        fun y(inward: Float) = if (bottom) size.height - inward else inward
        val near = 0.8.dp.toPx()
        val tip = Path().apply {
            moveTo(x(arm + round * 0.4f), y(near))
            lineTo(x(round), y(near))
            quadraticTo(x(near), y(near), x(near), y(round))
            lineTo(x(near), y(arm + round * 0.4f))
        }
        drawPath(tip, if (bottom) Color(0xFF747E82) else Color(0xFFB4BFC1), style = Stroke(2.4.dp.toPx()))
    }
}

val AllCorners = listOf(
    AbsoluteAlignment.TopLeft,
    AbsoluteAlignment.TopRight,
    AbsoluteAlignment.BottomLeft,
    AbsoluteAlignment.BottomRight,
)

@Composable
fun BoxScope.CornerPlate(corner: Alignment, size: Dp = 28.dp) {
    val x = if (corner == AbsoluteAlignment.TopRight || corner == AbsoluteAlignment.BottomRight) -1f else 1f
    val y = if (corner == AbsoluteAlignment.BottomLeft || corner == AbsoluteAlignment.BottomRight) -1f else 1f
    Image(
        painterResource(R.drawable.corner_plate),
        contentDescription = null,
        modifier = Modifier.align(corner).offset((-1.5 * x).dp, (-1.5 * y).dp).size(size).scale(x, y),
    )
}

/** Decoration in a corner of a card or of the page. */
@Composable
fun BoxScope.Art(
    @DrawableRes picture: Int,
    corner: Alignment,
    width: Dp,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    x: Dp = 0.dp,
    y: Dp = 0.dp,
) {
    Image(
        painterResource(picture),
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        alpha = alpha,
        modifier = Modifier.align(corner).offset(x, y).width(width).then(modifier),
    )
}

/** A sunken box for results, lists and messages inside a card. */
@Composable
fun SunkenBox(modifier: Modifier = Modifier, edge: Color = SteelEdge, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier.fillMaxWidth().background(SteelPit, shape).border(1.dp, edge, shape).padding(12.dp),
        content = content,
    )
}

@Composable
fun CardDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SteelEdge.copy(alpha = 0.8f)))
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))

/** The angular lattice in the top right corner of some cards. */
@Composable
fun BoxScope.Lattice(lines: List<List<Offset>>) {
    Box(
        Modifier.align(AbsoluteAlignment.TopRight).size(76.dp, 100.dp).drawBehind {
            val step = 6.8.dp.toPx()
            val path = Path()
            for (line in lines) {
                line.forEachIndexed { i, (left, down) ->
                    val x = size.width - 7.dp.toPx() - left * step
                    val y = 7.dp.toPx() + down * step
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
            }
            val tone = Color(0xFF8A949B)
            drawPath(
                path,
                Brush.radialGradient(
                    0f to tone.copy(alpha = 0.55f),
                    0.45f to tone.copy(alpha = 0.40f),
                    1f to tone.copy(alpha = 0f),
                    center = Offset(size.width, 0f),
                    radius = size.height,
                ),
                style = Stroke(1.3.dp.toPx()),
            )
        },
    )
}

/** Each pair is the next corner of a line: squares to the left, then squares down, from the top right. */
private fun lattice(vararg lines: String) =
    lines.map { line -> line.split(" ").map { Offset(it.substringBefore(',').toFloat(), it.substringAfter(',').toFloat()) } }

val WideLattice = lattice(
    "10,0 8,0 8,2 5,2 5,0 3,0 3,3 0,3 0,5 2,5 2,7 0,7 0,6 1,6 1,8 0,8 0,14",
    "7,1 7,0 6,0 6,1 9,1",
    "2,0 0,0 0,2 4,2 4,1 1,1 1,4 2,4 2,0",
)
val SmallLattice = lattice("8,0 5,0 5,1 4,1 4,0 2,0 2,3 1,3 1,0 0,0 0,1 3,1 3,2 0,2 0,4 1,4 1,5 0,5 0,8")

/** A white heading in a frame of lit corner brackets, with an arrow on each side if there is room to fill. */
@Composable
fun TitlePlate(text: String, arrows: Boolean = false, color: Color = LocalLook.current.accent) {
    val side = if (arrows) 14.dp else 12.dp
    val plate = Modifier.drawOnce(room = 10.dp) {
        drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0.10f), color.copy(alpha = 0.03f), color.copy(alpha = 0.10f))))
        drawRect(SteelEdge, style = Stroke(1.dp.toPx()))
        for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
            fun bracket(inset: Dp, arm: Dp) = Path().apply {
                val near = inset.toPx()
                val far = (inset + arm).toPx()
                moveTo(if (x == 0f) far else x - far, if (y == 0f) near else y - near)
                lineTo(if (x == 0f) near else x - near, if (y == 0f) near else y - near)
                lineTo(if (x == 0f) near else x - near, if (y == 0f) far else y - far)
            }
            glow(bracket(0.dp, 10.dp), color, 7.dp, 0.7f)
            drawPath(bracket(0.dp, 10.dp), color, style = Stroke(2.2.dp.toPx()))
            if (arrows) drawPath(bracket(4.dp, 5.dp), color.copy(alpha = 0.5f), style = Stroke(1.2.dp.toPx()))
        }
    }.padding(horizontal = side, vertical = 5.dp)

    @Composable
    fun Title() = Box(plate) { Heading(text, Modifier.shrinkToFit(), if (color == LocalLook.current.accent) Snow else color, size = if (arrows) 22.5.sp else 20.5.sp) }

    if (!arrows) {
        // Reaches into the margin by its own padding, so that the words line up with the text below.
        Box(
            Modifier.layout { measurable, constraints ->
                val reach = side.roundToPx()
                val title = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + reach))
                layout(title.width - reach, title.height) { title.place(-reach, 0) }
            },
        ) { Title() }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TitleArrow(pointsRight = false, SteelQuiet, Modifier.weight(1f))
        Title()
        TitleArrow(pointsRight = true, SteelQuiet, Modifier.weight(1f))
    }
}

@Composable
private fun TitleArrow(pointsRight: Boolean, color: Color, modifier: Modifier) {
    Box(
        modifier.height(12.dp).drawBehind {
            // Drawn for the right side. The left one is the same in a mirror.
            scale(if (pointsRight) 1f else -1f, 1f) {
                val start = 8.dp.toPx()
                val tip = start + 6.5.dp.toPx()
                val head = Path().apply {
                    moveTo(start, 0f)
                    lineTo(tip, center.y)
                    lineTo(start, size.height)
                    close()
                }
                drawPath(head, color.copy(alpha = 0.8f), style = Stroke(1.3.dp.toPx()))
                val end = min(size.width - 4.dp.toPx(), tip + 62.dp.toPx())
                if (end > tip) {
                    drawLine(
                        Brush.horizontalGradient(listOf(color.copy(alpha = 0.6f), color.copy(alpha = 0f)), tip, end),
                        Offset(tip, center.y),
                        Offset(end, center.y),
                        1.dp.toPx(),
                    )
                }
            }
        },
    )
}

/** How whole the armor is: a slanted gauge cut into bars. */
@Composable
fun ArmorBar(share: Float, color: Color) {
    Box(
        Modifier.widthIn(max = 200.dp).fillMaxWidth().height(15.dp).drawOnce(room = 10.dp) {
            val slant = 5.dp.toPx()
            fun slab(left: Float, right: Float, top: Float, bottom: Float) = Path().apply {
                // Leans the same way at every height, so that the bars stay parallel to the frame.
                fun lean(y: Float) = slant * (1 - y / size.height)
                moveTo(left + lean(top), top)
                lineTo(right + lean(top), top)
                lineTo(right + lean(bottom), bottom)
                lineTo(left + lean(bottom), bottom)
                close()
            }
            val frame = slab(0f, size.width - slant, 0f, size.height)
            glow(frame, color, 6.dp, 0.5f)
            drawPath(frame, SteelPit)
            drawPath(frame, color.copy(alpha = 0.6f), style = Stroke(1.3.dp.toPx()))
            val gap = 3.dp.toPx()
            val room = size.width - slant - gap * 2
            val step = 8.5.dp.toPx()
            val bars = (room / step).toInt()
            for (i in 0 until bars) {
                val left = gap + i * room / bars
                val bar = slab(left, left + room / bars - 1.8.dp.toPx(), gap, size.height - gap)
                val full = bars * share
                // Whole bars run from orange to yellow. The rest are dark.
                drawPath(
                    bar,
                    if (i + 0.5f < full) lerp(lerp(color, Color(0xFFC46A2A), 0.3f), lerp(color, Color(0xFFFFF0B0), 0.4f), i / full) else color.copy(alpha = 0.18f),
                )
            }
        },
    )
}

// --- Controls ---

/**
 * The on/off switch: a brushed steel knob in a dark track, which lights up red when it is on.
 *
 * @param onToggle null if the row around the switch takes the taps
 */
@Composable
fun SteelSwitch(checked: Boolean, onToggle: (() -> Unit)?, modifier: Modifier = Modifier) {
    val slide by animateFloatAsState(if (checked) 1f else 0f, label = "switch")
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .drawBehind {
                val track = Size(58.dp.toPx(), 30.dp.toPx())
                val corner = Offset((size.width - track.width) / 2, (size.height - track.height) / 2)
                val round = CornerRadius(track.height / 2)
                drawRoundRect(SteelPit, corner, track, round)
                drawRoundRect(LampRed.copy(alpha = 0.20f * slide), corner, track, round)
                drawRoundRect(lerp(Color(0xFF6B7176), Color(0xFFF4605C), slide), corner, track, round, Stroke(2.dp.toPx()))
                val knob = Offset(corner.x + track.height / 2 + (track.width - track.height) * slide, size.height / 2)
                steelKnob(knob, 0.28f * slide, LampRed)
            }
            .size(58.dp, 30.dp)
            .then(if (onToggle != null) Modifier.toggleable(checked, role = Role.Switch) { onToggle() } else Modifier),
    )
}

/** [light] is how strongly it shines in the [color] of what it does. */
private fun DrawScope.steelKnob(middle: Offset, light: Float, color: Color) {
    flare(middle, 24.dp.toPx(), 24.dp.toPx(), color.copy(alpha = light))
    val radius = 11.5.dp.toPx()
    drawCircle(Brush.sweepGradient(BRUSHED_STEEL, middle), radius, middle)
    drawCircle(Color(0xFF3A4145), radius, middle, style = Stroke(1.dp.toPx()))
    drawCircle(Color.White.copy(alpha = 0.35f), radius - 1.5.dp.toPx(), middle, style = Stroke(0.7.dp.toPx()))
}

private val BRUSHED_STEEL = listOf(
    Color(0xFF9AA3A7), Color(0xFFE6ECEE), Color(0xFF7F888C), Color(0xFFBAC2C5), Color(0xFFF2F6F7),
    Color(0xFF8B9498), Color(0xFFCBD3D5), Color(0xFF788185), Color(0xFF9AA3A7),
)

/** A setting that is on or off. A tap anywhere in the row switches it. */
@Composable
fun SwitchRow(name: String, about: String, isOn: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) {
    Row(
        modifier.fillMaxWidth().toggleable(isOn, isEnabled, Role.Switch) { onToggle() },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(name)
            Gap(3.dp)
            Note(about)
        }
        SteelSwitch(isOn, onToggle = null, Modifier.alpha(if (isEnabled) 1f else 0.4f))
    }
}

/** A steel knob on a rail that fills up with green light. It stops at every [step]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelSlider(value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val length = range.last - range.first
    Slider(
        value.toFloat(),
        { onChange(it.roundToInt()) },
        modifier,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = length / step - 1,
        thumb = { Box(Modifier.size(26.dp).drawBehind { steelKnob(center, 0.5f, Jade) }) },
        track = { slider ->
            Box(
                Modifier.fillMaxWidth().height(10.dp).drawBehind {
                    val round = CornerRadius(size.height / 2)
                    drawRoundRect(SteelPit, cornerRadius = round)
                    val full = Size(size.width * (slider.value - range.first) / length, size.height)
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2E8F57), Color(0xFF7DF5A8), Color(0xFF2E8F57))), size = full, cornerRadius = round)
                    drawRoundRect(SteelEdge, cornerRadius = round, style = Stroke(1.2.dp.toPx()))
                },
            )
        },
    )
}

/** A tick box as in the design: green when done. The row around it takes the taps. */
@Composable
fun TickBox(checked: Boolean) {
    Box(
        Modifier.size(22.dp).drawBehind {
            val round = CornerRadius(4.dp.toPx())
            if (!checked) {
                val line = 1.5.dp.toPx()
                drawRoundRect(SteelQuiet, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), round, Stroke(line))
                return@drawBehind
            }
            flare(center, size.width, size.width, SuccessGreen.copy(alpha = 0.35f))
            drawRoundRect(SuccessGreen, cornerRadius = round)
            val tick = Path().apply {
                moveTo(size.width * .22f, size.height * .52f)
                lineTo(size.width * .43f, size.height * .72f)
                lineTo(size.width * .79f, size.height * .30f)
            }
            drawPath(tick, Night, style = Stroke(2.4.dp.toPx()))
        },
    )
}

/** A small framed word, such as the state of the watch. */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier, framed: Boolean = true) {
    val shape = RoundedCornerShape(4.dp)
    Text(
        text,
        modifier
            .background(color.copy(alpha = if (framed) 0.10f else 0.20f), shape)
            .then(if (framed) Modifier.border(1.2.dp, color, shape) else Modifier)
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .shrinkToFit(),
        color = color,
        fontFamily = Inconsolata,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
    )
}

// --- Light ---

/** A soft spot of light, stretched to fit: for lamps, and for the shine on metal. */
fun DrawScope.flare(center: Offset, halfWidth: Float, halfHeight: Float, color: Color) {
    if (halfWidth <= 0f || halfHeight <= 0f) return
    scale(1f, halfHeight / halfWidth, center) {
        drawCircle(
            Brush.radialGradient(listOf(color, color.copy(alpha = color.alpha * 0.4f), color.copy(alpha = 0f)), center, halfWidth),
            halfWidth,
            center,
        )
    }
}

/** Light around a line. Only for [drawOnce], because older phones cannot blur straight onto the screen. */
fun DrawScope.glow(line: Path, color: Color, spread: Dp, strength: Float = 1f) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.style = android.graphics.Paint.Style.STROKE
    // A wide faint light with a narrow bright one in it.
    for ((width, blur, alpha) in listOf(Triple(0.55f, 1f, 0.55f), Triple(0.25f, 0.35f, 0.4f))) {
        paint.color = color.copy(alpha = (alpha * strength).coerceAtMost(1f)).toArgb()
        paint.strokeWidth = spread.toPx() * width
        paint.maskFilter = BlurMaskFilter(spread.toPx() * blur, BlurMaskFilter.Blur.NORMAL)
        drawContext.canvas.nativeCanvas.drawPath(line.asAndroidPath(), paint)
    }
}

/**
 * Draws once into a picture and then shows that picture. A button here is many layers of metal and light, too many
 * to draw again for every step of a scroll. [room] is how far its light reaches past the edges.
 */
fun Modifier.drawOnce(room: Dp, draw: DrawScope.() -> Unit) = drawWithCache {
    val edge = ceil(room.toPx())
    val picture = ImageBitmap(ceil(size.width + edge * 2).toInt(), ceil(size.height + edge * 2).toInt())
    CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), size) { translate(edge, edge, draw) }
    onDrawBehind { drawImage(picture, Offset(-edge, -edge)) }
}
