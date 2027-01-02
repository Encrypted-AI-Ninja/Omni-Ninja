package com.example.avatar

import android.content.Context
import android.provider.Settings
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.voice.Speaker

/**
 * The living ninja, in the style that the user has chosen.
 *
 * @param entrance he slides in from the side whenever this changes. Null if he should just be there.
 */
@Composable
fun NinjaView(shot: Shot, modifier: Modifier = Modifier, move: Move = Move.Idle, mood: Mood = Mood.Calm, light: MaskLight = MaskLight.Green, hasSash: Boolean = true, entrance: Any? = null) {
    val context = LocalContext.current
    val speaker = remember { Speaker.of(context) }
    val figure = remember { NinjaFigure() }
    val savedStyle = remember { NinjaStyle.saved(context) }
    val style by savedStyle.changes.collectAsState(savedStyle.value)
    val savedLight = remember { MaskLight.saved(context) }
    val chosen by savedLight.changes.collectAsState(savedLight.value)
    var frame by remember { mutableLongStateOf(0L) }
    val away = remember { Animatable(if (entrance == null) 0f else 1f) }
    val owner = LocalLifecycleOwner.current

    SideEffect {
        figure.light = chosen.or(light)
        figure.hasSash = hasSash
        figure.isCalm = isCalm(context)
        figure.actor.mood = mood
        figure.actor.play(move)
    }
    LaunchedEffect(style, shot) {
        figure.art = NinjaArt.load(context, style, shot)
        frame++
    }
    LaunchedEffect(entrance) {
        if (entrance == null) return@LaunchedEffect
        away.snapTo(1f)
        away.animateTo(0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))
    }
    LaunchedEffect(figure, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) withInfiniteAnimationFrameNanos { now ->
                val mouth = speaker.mouth()
                // While he is silent, half of the pictures are enough.
                if (last == 0L || mouth != null || figure.bars.isVisible || now - last > 30_000_000) {
                    if (last != 0L) figure.update(((now - last) / 1e9f).coerceAtMost(0.1f), mouth)
                    last = now
                    frame = now
                }
            }
        }
    }

    Canvas(
        modifier
            .semantics {
                contentDescription = "Omni Ninja"
                stateDescription = if (hasSash) "With his red sash" else "Without his red sash"
            }
            .graphicsLayer {
                translationX = away.value * size.width * 0.8f
                alpha = (1 - away.value).coerceIn(0f, 1f)
            },
    ) {
        if (frame >= 0) figure.draw(this)
    }
}

/** The user has switched Android's animations off, for example because movement makes them dizzy. He blinks and talks then, and that is all. */
fun isCalm(context: Context) = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** The same ninja for the window of the floating one, which is no Compose screen. Draws only when it is told to. */
class NinjaFrame(context: Context) : View(context) {
    val figure = NinjaFigure()
    private val scope = CanvasDrawScope()

    fun update(seconds: Float, mouth: FloatArray?) {
        figure.update(seconds, mouth)
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        scope.draw(Density(resources.displayMetrics.density), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(width.toFloat(), height.toFloat())) { figure.draw(this) }
    }
}
