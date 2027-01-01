package com.example.ime

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.round
import com.example.ui.shrinkToFit
import com.example.ui.theme.Inconsolata

private val STRIP = 48.dp

/** The whole keyboard: the strip with the tools, and the keys. It is as tall as the user wants it. */
@Composable
fun KeyboardView(keyboard: Keyboard) {
    val field = keyboard.typist?.field ?: return
    val settings = keyboard.settings
    val look = remember(settings, keyboard.isStealth) { KeyLook(settings, keyboard.isStealth) }
    // Most of a phone that is held sideways would be keyboard otherwise.
    val most = LocalConfiguration.current.screenHeightDp.dp * 0.55f
    val height = min(settings.heightIn(field.app).dp, most)

    MakeRoomForNavigationBar()
    CompositionLocalProvider(LocalIndication provides ripple(color = look.accent)) {
        Column(Modifier.fillMaxWidth().then(look.frame()).navigationBarsPadding()) {
            Strip(keyboard, look)
            val room = Modifier.fillMaxWidth().height(height - STRIP).padding(start = 3.dp, end = 3.dp, bottom = 4.dp)
            when {
                keyboard.panel == Panel.Clips -> ClipsPanel(keyboard, look, room)
                keyboard.panel == Panel.AiCore && keyboard.ai.state != AiCore.State.Asking -> AnswerPanel(keyboard, look, room)
                else -> {
                    if (keyboard.panel == Panel.AiCore) PromptPanel(keyboard, look)
                    Keys(keyboard, look, room)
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
private fun MakeRoomForNavigationBar() {
    val view = LocalView.current
    val bar = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    LaunchedEffect(bar) { view.requestLayout() }
}

/** What stands above the keys right now. */
@Composable
private fun Strip(keyboard: Keyboard, look: KeyLook) {
    val dictation = keyboard.dictation
    val note = dictation.note
    val suggestions = keyboard.suggestions
    when {
        dictation.isOn -> Listening(dictation, look)
        note != null -> Note(note, dictation::stop, look)
        suggestions.isNotEmpty() && keyboard.panel == Panel.None -> Suggestions(suggestions, keyboard, look)
        else -> Tools(keyboard, look)
    }
}

@Composable
private fun Listening(dictation: Dictation, look: KeyLook) {
    Row(Modifier.fillMaxWidth().height(STRIP).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(STRIP).drawBehind {
                drawCircle(look.accent.copy(alpha = 0.25f), radius = lerp(13.dp, 22.dp, dictation.loudness).toPx())
            },
            Alignment.Center,
        ) {
            Icon(Icons.Filled.Mic, null, Modifier.size(22.dp), tint = look.accent)
        }
        val status = if (dictation.isListening) Dictation.LISTENING else Dictation.ONE_MOMENT
        KeyText(status, 17.dp, look.letters, look, Modifier.weight(1f).padding(start = 4.dp))
        PanelKey("DONE", look, dictation::finish, Modifier.width(84.dp).height(42.dp), isMain = true)
    }
}

/** Says why something did not work. It makes the keyboard taller if it has to. */
@Composable
private fun Note(text: String, onClose: () -> Unit, look: KeyLook) {
    Row(Modifier.fillMaxWidth().heightIn(min = STRIP), verticalAlignment = Alignment.CenterVertically) {
        PanelText(text, look, Modifier.weight(1f).padding(start = 12.dp, top = 5.dp, bottom = 5.dp))
        Box(Modifier.size(STRIP).clickable(role = Role.Button, onClick = onClose), Alignment.Center) {
            Icon(Icons.Filled.Close, "Close the message", Modifier.size(20.dp), tint = look.accent)
        }
    }
}

@Composable
private fun Suggestions(suggestions: List<String>, keyboard: Keyboard, look: KeyLook) {
    Row(Modifier.fillMaxWidth().height(STRIP), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(STRIP).fillMaxHeight().clickable(role = Role.Button, onClick = keyboard::hideSuggestions),
            Alignment.Center,
        ) {
            Icon(Icons.Filled.Apps, "Tools", Modifier.size(20.dp), tint = look.accent)
        }
        for (word in suggestions) {
            VerticalDivider(Modifier.height(22.dp), color = look.letters.copy(alpha = 0.2f))
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { keyboard.useSuggestion(word) },
                Alignment.Center,
            ) {
                KeyText(word, 18.dp, look.letters, look, Modifier.padding(horizontal = 8.dp).shrinkToFit())
            }
        }
    }
}

@Composable
private fun Tools(keyboard: Keyboard, look: KeyLook) {
    val target = keyboard.target
    Row(Modifier.fillMaxWidth().height(STRIP), verticalAlignment = Alignment.CenterVertically) {
        Tool(Icons.AutoMirrored.Filled.Undo, "Undo", look, keyboard::undo, isEnabled = target?.canUndo == true)
        Tool(Icons.AutoMirrored.Filled.Redo, "Redo", look, keyboard::redo, isEnabled = target?.canRedo == true)
        Tool(Icons.Filled.ContentPaste, "Clipboard", look, { keyboard.show(Panel.Clips) }, isOpen = keyboard.panel == Panel.Clips)
        Tool(Icons.Filled.Mic, "Voice typing", look, keyboard::startDictation)
        AiTool(look, { keyboard.show(Panel.AiCore) }, isOpen = keyboard.panel == Panel.AiCore)
        Tool(Icons.Filled.Settings, "Keyboard settings", look, keyboard::openSettings)
        Tool(Icons.Filled.Language, "Other keyboards", look, keyboard::chooseKeyboard)
    }
}

@Composable
private fun RowScope.Tool(
    icon: ImageVector,
    name: String,
    look: KeyLook,
    onClick: () -> Unit,
    isEnabled: Boolean = true,
    isOpen: Boolean = false,
) {
    Box(
        Modifier.weight(1f).fillMaxHeight().clickable(isEnabled, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(icon, name, Modifier.size(22.dp).alpha(if (isEnabled) 1f else 0.35f), tint = if (isOpen) look.accent else look.letters)
    }
}

@Composable
private fun RowScope.AiTool(look: KeyLook, onClick: () -> Unit, isOpen: Boolean) {
    Box(
        Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "AI CORE" },
        Alignment.Center,
    ) {
        KeyText("AI", 21.dp, if (isOpen) look.accent else look.letters, look, Modifier.clearAndSetSemantics {})
    }
}

// --- Keys ---

@Composable
private fun Keys(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val rows = keyboard.rows
    BoxWithConstraints(modifier) {
        val map = remember(rows, constraints) { KeyMap(rows, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())) }
        val now by rememberUpdatedState(map)
        val scope = rememberCoroutineScope()
        val swipeLength = with(LocalDensity.current) { 90.dp.toPx() }
        val touches = remember(keyboard, swipeLength) { Touches(scope, { now.at(it) }, swipeLength, keyboard) }
        val rowHeight = maxHeight / rows.size

        Layout(
            { for (placed in map.keys) key(placed) { KeyFace(placed, keyboard, look, rowHeight) } },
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

/** What stands on a key: a text or an icon. */
private class Face(val text: String, val icon: ImageVector? = null, val name: String? = null)

@Composable
private fun KeyFace(placed: PlacedKey, keyboard: Keyboard, look: KeyLook, rowHeight: Dp) {
    val key = placed.key
    val face = faceOf(key, keyboard)
    val ink = look.ink(key)
    Box(
        look.plate(key) { placed.isPressed }.semantics(mergeDescendants = true) {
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
            else -> KeyText(face.text, rowHeight * if (isSign) 0.44f else 0.3f, ink, look, Modifier.padding(horizontal = 4.dp).shrinkToFit())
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
    Key.Space -> Face("SPACE", name = "Space")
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
    if (eye != null) Icon(eye, null, corner.size(rowHeight * 0.18f), tint = look.accent)
    if (macro != null) KeyText(if (TextRules.isOneSign(macro)) macro else "…", rowHeight * 0.18f, look.accent, look, corner)
}

/** Sized in dp: large system letters would not fit on the keys. The keyboard has a size setting of its own. */
@Composable
internal fun KeyText(text: String, size: Dp, color: Color, look: KeyLook, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = color,
        fontFamily = Inconsolata,
        fontWeight = FontWeight.Bold,
        fontSize = with(LocalDensity.current) { size.toSp() },
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(shadow = look.shade),
    )
}
