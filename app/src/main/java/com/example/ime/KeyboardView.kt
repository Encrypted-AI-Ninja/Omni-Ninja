package com.example.ime

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.KeyboardTab
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.width
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.shrinkToFit
import com.example.ui.textGlow
import kotlin.math.ceil

internal val STRIP = 48.dp

/** The row with the buttons for texts, calls and mail. */
internal val COMMS = 38.dp

/** Lower than this, five rows of keys could not be hit any more. Then the buttons make room for them, as on a phone that is held sideways. */
private val LEAST_FOR_KEYS = 185.dp

/** The whole keyboard: the strip with the tools, and the keys. It is as tall as the user wants it. */
@Composable
fun KeyboardView(keyboard: Keyboard) {
    val field = keyboard.typist?.field ?: return
    val settings = keyboard.settings
    val isHidden = keyboard.isStealth || keyboard.isXRay
    val look = remember(settings, isHidden) { KeyLook(settings, isHidden) }
    val screen = LocalConfiguration.current.screenHeightDp
    val belowStrip = settings.heightOn(screen, field.app).dp - look.top - STRIP
    // They are part of the height that the user has chosen.
    val hasComms = settings.liveBar && settings.comms.isNotEmpty() && belowStrip - COMMS >= LEAST_FOR_KEYS
    val height = if (hasComms) belowStrip - COMMS else belowStrip
    val lift = settings.liftOn(screen, field.app).dp
    val bar = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    val below = bar + with(LocalDensity.current) { lift.roundToPx() }

    MakeRoomForNavigationBar(bar)
    // The keyboard goes away with the light, and the memo would end there.
    val view = LocalView.current
    val isRecording = keyboard.live.recording != null
    DisposableEffect(view, isRecording) {
        view.keepScreenOn = isRecording
        onDispose { view.keepScreenOn = false }
    }
    CompositionLocalProvider(LocalIndication provides ripple(color = look.accent)) {
        Column(Modifier.fillMaxWidth().then(look.frame(below)).navigationBarsPadding().padding(top = look.top, bottom = lift)) {
            CaughtCard(keyboard, look)
            LiveBar(keyboard, look, hasComms)
            Strip(keyboard, look)
            val room = Modifier.fillMaxWidth().height(height).padding(start = look.side, end = look.side, bottom = look.bottom)
            when {
                keyboard.panel == Panel.Clips -> ClipsPanel(keyboard, look, room)
                keyboard.panel == Panel.AiCore && keyboard.ai.state != AiCore.State.Asking -> AnswerPanel(keyboard, look, room)
                keyboard.panel == Panel.Drawer -> DrawerPanel(keyboard, look, room)
                keyboard.panel == Panel.Review -> ReviewPanel(keyboard, look, room)
                keyboard.panel == Panel.Diagnostics -> DiagnosticsPanel(keyboard, look, room)
                keyboard.panel == Panel.Messages && keyboard.replies.to == null -> MessagesPanel(keyboard, look, room)
                else -> {
                    if (keyboard.panel == Panel.AiCore) PromptPanel(keyboard, look)
                    if (keyboard.panel == Panel.Messages) ReplyPanel(keyboard, look)
                    Keys(keyboard, look, height)
                }
            }
        }
    }
}

/**
 * Android can report the bar at the bottom of the screen in the middle of measuring the window, and then does not notice
 * that the keyboard needs more room. So this asks for it once more.
 */
@Composable
private fun MakeRoomForNavigationBar(bar: Int) {
    val view = LocalView.current
    LaunchedEffect(bar) { view.requestLayout() }
}

/** What stands above the keys right now. */
@Composable
private fun Strip(keyboard: Keyboard, look: KeyLook) {
    val dictation = keyboard.dictation
    val note = dictation.note
    val notice = keyboard.notice
    val suggestions = keyboard.suggestions
    when {
        dictation.isOn -> Column {
            notice?.let { Notice(it, keyboard, look) }
            Listening(dictation, look)
        }
        note != null -> Note(note, dictation::stop, look)
        notice != null -> Notice(notice, keyboard, look)
        keyboard.logins.chips.isNotEmpty() && keyboard.panel == Panel.None && !keyboard.isStealth -> Logins(keyboard, look)
        suggestions.isNotEmpty() && keyboard.panel == Panel.None -> Suggestions(suggestions, keyboard, look)
        else -> Tools(keyboard, look)
    }
}

@Composable
private fun Listening(dictation: Dictation, look: KeyLook) {
    Row(Modifier.fillMaxWidth().height(STRIP).padding(horizontal = look.side), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(40.dp).padding(start = 3.dp, end = 3.dp).then(look.pane()).padding(horizontal = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            KeyText(if (dictation.isListening) Dictation.LISTENING else Dictation.ONE_MOMENT, 17.dp, look.words, look)
            Spacer(Modifier.weight(1f).height(26.dp).soundWave(dictation, look.accent))
        }
        PanelKey("DONE", look, dictation::finish, Modifier.width(84.dp).height(46.dp), isMain = true)
    }
}

/** The sound of the last moments, with the newest one on the right. Silence is a row of dots. */
private fun Modifier.soundWave(dictation: Dictation, color: Color) = drawBehind {
    if (!dictation.isListening) return@drawBehind
    val sound = List(Dictation.MOMENTS - dictation.sound.size) { 0f } + dictation.sound
    val step = minOf(size.width / sound.size, 6.dp.toPx())
    val dot = step * 0.45f
    sound.forEachIndexed { i, loudness ->
        val x = center.x + (i - (sound.size - 1) / 2f) * step
        val reach = loudness * (size.height - dot) / 2
        val age = (i + 1f) / sound.size
        drawLine(color, Offset(x, center.y - reach), Offset(x, center.y + reach), dot, StrokeCap.Round, alpha = 0.3f + 0.7f * age)
    }
}

@Composable
private fun Notice(text: String, keyboard: Keyboard, look: KeyLook) = Note(text, keyboard::closeNotice, look, if (keyboard.canUndoNotice) keyboard::undoNotice else null)

/** Says why something did not work. It makes the keyboard taller if it has to. */
@Composable
private fun Note(text: String, onClose: () -> Unit, look: KeyLook, onUndo: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = STRIP).padding(horizontal = look.side + 3.dp, vertical = 4.dp).then(look.pane()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelText(text, look, Modifier.weight(1f).padding(start = 12.dp, top = 5.dp, bottom = 5.dp))
        onUndo?.let { PanelKey("UNDO", look, it, Modifier.width(74.dp).height(46.dp), isMain = true) }
        Box(Modifier.size(44.dp, 40.dp).clickable(role = Role.Button, onClick = onClose), Alignment.Center) {
            Icon(Icons.Filled.Close, "Close the message", Modifier.size(20.dp), tint = look.tools)
        }
    }
}

/** Leads from suggestions back to the tools. */
@Composable
private fun ToolsButton(look: KeyLook, onClick: () -> Unit) {
    StripButton(look, onClick, Modifier.width(44.dp)) {
        Icon(Icons.Filled.Apps, "Tools", Modifier.size(20.dp).then(look.metal()), tint = if (look.isNinja) look.tools else look.accent)
    }
}

@Composable
private fun Logins(keyboard: Keyboard, look: KeyLook) {
    val chips = keyboard.logins.chips
    Row(Modifier.fillMaxWidth().height(STRIP).padding(horizontal = look.side), verticalAlignment = Alignment.CenterVertically) {
        ToolsButton(look, keyboard.logins::clear)
        AndroidView(::LoginRow, Modifier.weight(1f).padding(start = 4.dp).height(Logins.HEIGHT.dp)) { it.show(chips) }
    }
}

@Composable
private fun Suggestions(suggestions: List<String>, keyboard: Keyboard, look: KeyLook) {
    Row(Modifier.fillMaxWidth().height(STRIP).padding(horizontal = look.side), verticalAlignment = Alignment.CenterVertically) {
        ToolsButton(look, keyboard::hideSuggestions)
        for (word in suggestions) {
            if (!look.isNinja) VerticalDivider(Modifier.height(22.dp), color = look.letters.copy(alpha = 0.2f))
            StripButton(look, { keyboard.useSuggestion(word) }, Modifier.weight(1f)) {
                KeyText(word, 18.dp, look.words, look, Modifier.padding(horizontal = 8.dp).shrinkToFit())
            }
        }
    }
}

/** @param signal a color that says something about the tool, or null */
@Composable
internal fun ToolIcon(icon: ImageVector, name: String?, look: KeyLook, isOpen: Boolean, modifier: Modifier, signal: Color? = null) {
    when {
        signal != null && look.hasStars -> Icon(icon, name, modifier, tint = signal)
        isOpen -> Icon(icon, name, modifier, tint = look.accent)
        else -> Icon(icon, name, modifier.then(look.metal()), tint = look.tools)
    }
}

@Composable
internal fun StripButton(
    look: KeyLook,
    onClick: () -> Unit,
    modifier: Modifier,
    isEnabled: Boolean = true,
    isOpen: Boolean = false,
    isLit: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    // Takes touches from the whole height of the strip, also beside the pill.
    Box(modifier.fillMaxHeight().clickable(touch, indication = null, isEnabled, role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxSize().then(look.pill(isOpen, isLit)).indication(touch, LocalIndication.current), Alignment.Center, content = content)
    }
}

// --- Keys ---

@Composable
private fun Keys(keyboard: Keyboard, look: KeyLook, height: Dp) {
    val rows = keyboard.rows
    // As wide as the screen, so that a thumb on its edge still types the key beside it.
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        // With a panel above them on a phone that is held sideways, there is less room than they want. They get lower then, and none is lost.
        val area = DpRect(look.side, 0.dp, maxWidth - look.side, maxHeight - look.bottom)
        val map = remember(rows, area, density) { KeyMap(rows, with(density) { area.toRect() }) }
        val now by rememberUpdatedState(map)
        val scope = rememberCoroutineScope()
        val swipeLength = with(density) { 90.dp.toPx() }
        val touches = remember(keyboard, swipeLength) { Touches(scope, { now.at(it) }, swipeLength, keyboard) }
        val rowHeight = area.height / rows.size
        val signSize = look.signSize(area.width / 10, rowHeight)

        Layout(
            { for (placed in map.keys) key(placed) { KeyFace(placed, keyboard, look, rowHeight, signSize) } },
            Modifier.fillMaxSize().fingersOn(touches),
        ) { faces, room ->
            val placed = faces.zip(map.keys) { face, key ->
                val start = key.bounds.topLeft.round()
                val end = key.bounds.bottomRight.round()
                start to face.measure(Constraints.fixed(end.x - start.x, end.y - start.y))
            }
            layout(room.maxWidth, room.maxHeight) { for ((start, face) in placed) face.place(start) }
        }
    }
}

/** One handler for all keys, so that a finger between two keys still types one of them. */
private fun Modifier.fingersOn(touches: Touches) = pointerInput(touches) {
    awaitPointerEventScope {
        while (true) {
            for (finger in awaitPointerEvent().changes) {
                val id = finger.id.value
                when {
                    finger.changedToDown() -> touches.down(id, finger.position, finger.uptimeMillis)
                    finger.changedToUp() -> touches.up(id)
                    finger.changedToUpIgnoreConsumed() -> touches.cancel() // Android took the touch back.
                    else -> touches.move(id, finger.position, finger.uptimeMillis)
                }
                finger.consume()
            }
        }
    }
}

/** The fuse on the space bar burns from left to right. */
private fun Modifier.burning(burned: () -> Float?) = drawWithContent {
    val share = burned()
    if (share != null) {
        val room = 4.dp.toPx()
        val round = CornerRadius(8.dp.toPx())
        drawRoundRect(Color(0xFFFF5A3C), Offset(room, room), Size((size.width - 2 * room) * (0.06f + 0.94f * share), size.height - 2 * room), round, alpha = 0.55f)
    }
    drawContent()
}

/** What stands on a key: a text or an icon. */
private class Face(val text: String, val icon: ImageVector? = null, val name: String? = null)

@Composable
private fun KeyFace(placed: PlacedKey, keyboard: Keyboard, look: KeyLook, rowHeight: Dp, signSize: Dp) {
    val key = placed.key
    val face = faceOf(key, keyboard)
    val ink = look.ink(key)
    Box(
        look.plate(key) { placed.isPressed }.burning { if (key == Key.Space) keyboard.fuse else null }.semantics(mergeDescendants = true) {
            role = Role.Button
            if (face.name != null) contentDescription = face.name
            if (key == Key.Shift) selected = keyboard.shift == Shift.Locked
            onClick { keyboard.press(key); true }
        },
        Alignment.Center,
    ) {
        val isSign = key is Key.Sign
        when {
            face.icon != null -> Icon(face.icon, null, Modifier.size(min(rowHeight * 0.44f, 26.dp)), tint = ink)
            key is Key.Macro -> KeyText(face.text, rowHeight * 0.34f, ink, look, Modifier.padding(horizontal = 6.dp))
            isSign -> KeyText(face.text, signSize, ink, look, Modifier.padding(horizontal = 4.dp).shrinkToFit(), look.keyFont)
            else -> KeyText(face.text, rowHeight * 0.3f, ink, look, Modifier.padding(horizontal = look.edge).shrinkToFit(), look.keyFont)
        }
        if (isSign) Hint(key, keyboard, look, rowHeight)
    }
}

@Composable
private fun faceOf(key: Key, keyboard: Keyboard): Face = when (key) {
    is Key.Sign -> Face(if (keyboard.shift == Shift.Off) key.text else key.text.uppercase())
    is Key.Macro -> Face(keyboard.macroText(key.number))
    is Key.Turn -> when (key.page) {
        Page.Letters -> Face("ABC", name = "Letters")
        Page.Symbols -> Face("?123", name = "Symbols")
        Page.MoreSymbols -> Face("=\\<", name = "More symbols")
        Page.Emoji -> Face("", Icons.Outlined.EmojiEmotions, "Emoji")
        Page.Numbers -> Face("123", name = "Numbers")
    }
    Key.Shift -> when (keyboard.shift) {
        Shift.Off -> Face("", KeyIcons.Shift, "Shift")
        Shift.Once -> Face("", KeyIcons.ShiftOnce, "Shift")
        Shift.Locked -> Face("", KeyIcons.ShiftLocked, "Shift")
    }
    Key.Backspace -> Face("", Icons.AutoMirrored.Outlined.Backspace, "Backspace")
    Key.Space -> keyboard.fuse.let { burned ->
        // In words, so that it is no surprise: letting go puts the fuse out.
        if (burned == null) Face("SPACE", name = "Space") else Face("BOOM IN ${ceil((1 - burned) * 1.8f).toInt().coerceAtLeast(1)}", name = "The fuse burns. Let go to put it out.")
    }
    Key.Enter -> keyboard.enterLabel?.let { Face(it) } ?: when (keyboard.enterAction) {
        EditorInfo.IME_ACTION_SEARCH -> Face("", Icons.Filled.Search, "Search")
        EditorInfo.IME_ACTION_SEND -> Face("", Icons.AutoMirrored.Filled.Send, "Send")
        EditorInfo.IME_ACTION_GO -> Face("", Icons.AutoMirrored.Filled.ArrowForward, "Go")
        EditorInfo.IME_ACTION_NEXT -> Face("", Icons.AutoMirrored.Filled.KeyboardTab, "Next")
        EditorInfo.IME_ACTION_PREVIOUS -> Face("", Icons.AutoMirrored.Filled.ArrowBack, "Back")
        EditorInfo.IME_ACTION_DONE -> Face("", Icons.Filled.Done, "Done")
        else -> Face("", Icons.AutoMirrored.Filled.KeyboardReturn, "Enter")
    }
}

/** In the corner of a key: what holding it does. */
@Composable
private fun BoxScope.Hint(key: Key, keyboard: Keyboard, look: KeyLook, rowHeight: Dp) {
    val corner = Modifier.align(AbsoluteAlignment.TopRight).padding(top = 5.dp, end = 5.dp).clearAndSetSemantics {}
    val macro = keyboard.macroOn(key)
    val eye = when {
        key == Keyboard.HIDE && !keyboard.isStealth -> Icons.Filled.VisibilityOff
        key == Keyboard.SHOW && keyboard.isStealth -> Icons.Filled.Visibility
        else -> null
    }
    when {
        eye == null -> Unit
        look.hasStars -> Image(painterResource(R.drawable.ic_steel_star), null, corner.size(rowHeight * 0.2f))
        else -> Icon(eye, null, corner.size(rowHeight * 0.18f), tint = look.accent)
    }
    if (macro != null) KeyText(if (TextRules.isOneSign(macro)) macro else "…", rowHeight * 0.18f, look.accent, look, corner)
}

/** Sized in dp: large system letters would not fit on the keys. The keyboard has a size setting of its own. */
@Composable
internal fun KeyText(text: String, size: Dp, color: Color, look: KeyLook, modifier: Modifier = Modifier, font: FontFamily = look.wordFont) {
    Text(
        text,
        modifier,
        color = color,
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = with(LocalDensity.current) { (size * look.keyScale).toSp() },
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(shadow = look.shade ?: look.glow(color)?.let { textGlow(it, 5.dp) }),
    )
}
