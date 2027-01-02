package com.example.ui

import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.data.Kennel
import com.example.data.SETTINGS
import com.example.data.Saved
import com.example.data.SavedSwitch
import com.example.ime.KeyboardSetup
import com.example.ui.theme.Jade
import com.example.ui.theme.Night
import com.example.ui.theme.Snow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** Decides whether a hint may show up. There is one for the whole app, so that never two hints ask for attention. */
class GhostTips internal constructor(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val wanted = SavedSwitch(context, "ghost_tips", isOnAtFirst = true)
    private val seen = Saved.texts(context, "ghost_tips_seen")
    private val quietUntil = Saved(context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE), { getLong(QUIET, 0) }, { putLong(QUIET, it) })
    private val kennel = Kennel(context)

    /** The hint that is on the screen right now. */
    var shown by mutableStateOf<String?>(null)
        private set

    /** True for a day after the user has said "kick rocks". If somebody turns the clock back, it is over as well. */
    val isHushed get() = quietUntil.value - now() in 1..DAY

    val isOn get() = wanted.isOn && !isHushed

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = combine(wanted.changes, quietUntil.changes) { _, _ -> isOn }.distinctUntilChanged()

    fun switch(isOn: Boolean) {
        wanted.isOn = isOn
        quietUntil.value = 0
        if (!isOn) shown = null
    }

    fun hushForADay() {
        quietUntil.value = now() + DAY
        shown = null
    }

    /** Never twice, and not while the ninja sits in his cage: then the user wants to be left alone. */
    fun mayShow(tip: String) = isOn && !kennel.isCaged && tip !in seen.value

    /** False if it may not, or if another one is on the screen. */
    fun show(tip: String): Boolean {
        if ((shown != null && shown != tip) || !mayShow(tip)) return false
        shown = tip
        return true
    }

    /** The user has seen it. It never comes back. */
    fun dismiss(tip: String) {
        if (shown != tip) return
        shown = null
        seen.value += tip
    }

    /** Its card is gone. The user may not have seen it, so it can come back. */
    fun leave(tip: String) {
        if (shown == tip) shown = null
    }

    companion object {
        private const val QUIET = "ghost_tips_quiet_until"
        private const val DAY = 86_400_000L

        private var instance: GhostTips? = null

        fun of(context: Context): GhostTips = instance ?: GhostTips(context.applicationContext).also { instance = it }

        /** For tests. */
        internal fun use(tips: GhostTips?) {
            instance = tips
        }
    }
}

/** Where a card is, and how often the user has done something with it. */
private data class Stir(val isInView: Boolean = false, val place: Offset = Offset.Zero, val touches: Int = 0)

/**
 * Put this around a card, or a part of one, that has several steps. If the user stops on a step for [pause] seconds, the edge glows softly
 * and a hint appears. Any touch sends it away, and it never comes back for that step.
 *
 * Nothing happens while the card is out of sight or behind another app, while the user types, or while another hint is on the screen. Nothing moves while no
 * hint is shown.
 *
 * @param card a name for the card that no other card has
 * @param step a name for the step that the user is on. Null if there is nothing to help with
 * @param tip one short line: what to do next
 * @param activity changes whenever the user does something that can't be seen from here, such as the text in a field
 * @param reach how far the glow stands away from what is inside. For a part of a card, which has no edge of its own
 */
@Composable
fun GhostTip(card: String, step: String?, tip: String, modifier: Modifier = Modifier, activity: Any? = null, pause: Int = 12, reach: Dp = 0.dp, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val tips = remember { GhostTips.of(context) }
    val isOn by tips.changes.collectAsState(tips.isOn)
    val name = step?.let { "$card/$it" }
    val current by rememberUpdatedState(name)
    // Not a state of the screen, or else every step of a scroll would build the card anew.
    val stirs = remember { MutableStateFlow(Stir()) }
    var hasFocus by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val isKeyboardUp by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    val isTyping = hasFocus && isKeyboardUp
    // Whoever is in another app, such as their browser, has not stopped here.
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isInFront = state.isAtLeast(Lifecycle.State.RESUMED)

    LaunchedEffect(name, isOn, isTyping, isInFront, activity) {
        if (name == null) return@LaunchedEffect
        // The user goes on, so the hint has done its work.
        tips.dismiss(name)
        if (!isOn || isTyping || !isInFront || !tips.mayShow(name)) return@LaunchedEffect
        stirs.collectLatest { stir ->
            if (!stir.isInView) return@collectLatest tips.leave(name)
            while (tips.shown != name && tips.mayShow(name)) {
                snapshotFlow { tips.shown }.first { it == null }
                delay(pause * 1_000L)
                tips.show(name)
            }
        }
    }
    DisposableEffect(name) { onDispose { if (name != null) tips.leave(name) } }

    Box(
        modifier
            .onFocusChanged { hasFocus = it.hasFocus }
            .onGloballyPositioned { box -> stirs.update { it.copy(isInView = box.isInView(), place = box.positionInWindow()) } }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        // Sees the finger before the buttons do, and leaves it to them.
                        if (awaitPointerEvent(PointerEventPass.Initial).changes.none { it.changedToDownIgnoreConsumed() }) continue
                        current?.let(tips::dismiss)
                        stirs.update { it.copy(touches = it.touches + 1) }
                    }
                }
            },
    ) {
        content()
        if (name != null && tips.shown == name) Ghost(tip, reach) { tips.dismiss(name) }
    }
}

/** True if most of it can be seen, or if it fills a good part of the screen. */
private fun LayoutCoordinates.isInView(): Boolean {
    if (!isAttached) return false
    val seen = boundsInWindow()
    val window = generateSequence(this) { it.parentLayoutCoordinates }.last().size
    return seen.width > 0 && (seen.height >= size.height * 0.6f || seen.height >= window.height * 0.5f) && seen.height > 0
}

@Composable
private fun BoxScope.Ghost(tip: String, reach: Dp, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isCalm = remember { isCalm(context) }
    val glow = remember { Animatable(if (isCalm) STEADY else 0f) }
    if (!isCalm) {
        LaunchedEffect(Unit) {
            // It stops by itself. A phone that was left lying around should not glow all night.
            repeat(PULSES) {
                glow.animateTo(1f, tween(1_100))
                glow.animateTo(0.3f, tween(1_100))
            }
            glow.animateTo(STEADY, tween(1_100))
        }
    }
    val radius = LocalLook.current.cardRadius
    Box(
        Modifier.matchParentSize().drawBehind {
            val out = reach.toPx()
            for ((width, strength) in listOf(7.dp to 0.25f, 2.dp to 0.9f)) {
                drawRoundRect(Jade.copy(alpha = strength * glow.value), Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(radius.toPx()), Stroke(width.toPx()))
            }
        },
    )
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(6.dp)
            .fillMaxWidth()
            // Comes up with the first glow.
            .graphicsLayer { alpha = if (isCalm) 1f else (glow.value * 3).coerceAtMost(1f) }
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(Night.copy(alpha = 0.94f))
            .border(1.dp, Jade.copy(alpha = 0.6f), shape)
            .clickable(onClickLabel = "Got it", onClick = onDismiss)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("ghost_tip"),
        Alignment.CenterStart,
    ) {
        Note(tip, color = Snow)
    }
}

/** True if nothing may blink: somebody listens to the screen, or has switched animations off in Android. */
private fun isCalm(context: Context) =
    context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true ||
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private const val STEADY = 0.7f
private const val PULSES = 8

/** For the card that turns the Ninja Seek keyboard on. */
@Composable
fun KeyboardTip(state: KeyboardSetup.State, content: @Composable () -> Unit) = GhostTip(
    "keyboard",
    state.name.takeIf { state != KeyboardSetup.State.InUse },
    if (state == KeyboardSetup.State.Off) "Next: open Android's list, flip the switch next to Ninja Seek, and come back here." else "Almost there. Tap CHOOSE KEYBOARD and pick Ninja Seek.",
    content = content,
)

/** The switch for all hints. */
@Composable
fun GhostTipSetting() {
    val context = LocalContext.current
    val tips = remember { GhostTips.of(context) }
    val isOn by tips.changes.collectAsState(tips.isOn)
    ForgedCard {
        SwitchRow(
            "Ghost tips",
            if (!isOn && tips.isHushed) {
                "Quiet for a day, because you said kick rocks. Flip the switch to have the hints back sooner."
            } else {
                "When you stop on a step for a while, a small hint shows up. A tap sends it away for good. Say kick rocks in the chat, and all of them leave you alone for a day."
            },
            isOn,
            { tips.switch(!isOn) },
            Modifier.testTag("switch_ghost_tips"),
        )
    }
}
