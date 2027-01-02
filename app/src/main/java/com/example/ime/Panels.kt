package com.example.ime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.shrinkToFit
import com.example.ui.theme.Inconsolata

/** In the place of the keys: what the user copied lately. A tap types it. */
@Composable
internal fun ClipsPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val clips = keyboard.clips
    val message = when {
        keyboard.isLocked -> Clips.LOCKED
        !keyboard.settings.keepsClips -> Clips.OFF
        clips.isEmpty() -> Clips.NOTHING_YET
        else -> null
    }
    Column(modifier) {
        if (message != null) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Alignment.Center) { PanelText(message, look, isCentered = true) }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 3.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(clips, key = { it }) { ClipRow(it, keyboard, look) }
            }
        }
        PanelKeys {
            PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
            if (message == null) ClearAll(look, keyboard::clearClips, Modifier.weight(2f).fillMaxHeight())
        }
    }
}

@Composable
private fun ClipRow(clip: String, keyboard: Keyboard, look: KeyLook) {
    Row(Modifier.fillMaxWidth().then(look.pane(isButton = true)), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).clickable { keyboard.useClip(clip) }.padding(horizontal = 12.dp, vertical = 9.dp)) {
            PanelText(clip, look, maxLines = 2)
        }
        Box(Modifier.clickable(role = Role.Button) { keyboard.deleteClip(clip) }.padding(12.dp)) {
            Icon(Icons.Filled.Close, "Delete ${clip.take(30)}", Modifier.size(20.dp), tint = look.crosses)
        }
    }
}

/** Throwing everything away takes two taps. */
@Composable
internal fun ClearAll(look: KeyLook, onClear: () -> Unit, modifier: Modifier, again: String = "TAP AGAIN TO CLEAR") {
    var isSure by remember { mutableStateOf(false) }
    PanelKey(if (isSure) again else "CLEAR ALL", look, { if (isSure) onClear() else isSure = true }, modifier)
}

// --- Parts of all panels ---

/** Grows with the phone's text size, unlike the letters on the keys: this is for reading. */
@Composable
internal fun PanelText(
    text: String,
    look: KeyLook,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    isCentered: Boolean = false,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    Text(
        text,
        modifier,
        color = look.words,
        fontFamily = look.readingFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp * look.panelScale,
        lineHeight = 19.sp * look.panelScale,
        textAlign = if (isCentered) TextAlign.Center else null,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = onTextLayout,
    )
}

/** The buttons at the bottom of a panel. */
@Composable
internal fun PanelKeys(keys: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(46.dp), content = keys)

/** A button that looks like the keys. */
@Composable
internal fun PanelKey(
    text: String,
    look: KeyLook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMain: Boolean = false,
    isEnabled: Boolean = true,
) {
    val touch = remember { MutableInteractionSource() }
    val isPressed by touch.collectIsPressedAsState()
    val like = if (isMain) Key.Enter else Key.Turn(Page.Letters)
    Box(
        modifier
            .alpha(if (isEnabled) 1f else 0.4f)
            .then(look.plate(like) { isPressed })
            .clickable(touch, indication = null, enabled = isEnabled, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        val ink = if (look.isNinja && !isMain) look.words else look.ink(like)
        KeyText(text, if (look.isNinja) 17.dp else 15.dp, ink, look, Modifier.padding(horizontal = 8.dp).shrinkToFit())
    }
}
