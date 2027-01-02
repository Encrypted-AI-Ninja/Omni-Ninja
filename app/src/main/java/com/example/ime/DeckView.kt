package com.example.ime

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.data.QuickApps
import com.example.ui.shrinkToFit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Good = Color(0xFF78F5A8)
internal val Bad = Color(0xFFFF6B5E)
internal val Warm = Color(0xFFFFC450)

// --- The strip ---

/** The user's own choice of tools, and at the far right the arrow to all the others. Too many of them can be pushed sideways. */
@Composable
internal fun Tools(keyboard: Keyboard, look: KeyLook) {
    val strip = keyboard.settings.strip
    Row(Modifier.fillMaxWidth().height(STRIP).padding(horizontal = look.side), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val shares = strip.sumOf { shareOf(it, look).toDouble() }.toFloat()
            val one = if (shares > 0) max(maxWidth / shares, NARROWEST) else NARROWEST
            val isTooWide = one * shares > maxWidth + 1.dp
            Row(if (isTooWide) Modifier.horizontalScroll(rememberScrollState()).testTag("strip_scroll") else Modifier) {
                for (tool in strip) ToolButton(tool, keyboard, look, Modifier.width(one * shareOf(tool, look)))
            }
        }
        val isOpen = keyboard.panel == Panel.Drawer
        StripButton(look, { keyboard.show(Panel.Drawer) }, Modifier.width(NARROWEST), isOpen = isOpen) {
            ToolIcon(if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (isOpen) "Close the drawer" else "More tools", look, isOpen, Modifier.size(26.dp))
        }
    }
}

private val NARROWEST = 44.dp

/** The AI button has a word beside its icon. */
private fun shareOf(tool: Tool, look: KeyLook) = if (tool == Tool.Ai && look.isNinja) 1.6f else 1f

/** True while the tool does what its name says. */
private fun Keyboard.isOn(tool: Tool) = when (tool) {
    Tool.Clipboard -> panel == Panel.Clips
    Tool.Ai -> panel == Panel.AiCore
    Tool.Review -> panel == Panel.Review
    Tool.Messages -> panel == Panel.Messages
    Tool.Diagnostics -> panel == Panel.Diagnostics
    Tool.XRay -> isXRay
    Tool.Incognito -> isIncognito
    Tool.ReadAloud -> live.isReading
    Tool.Recorder -> live.recording != null
    Tool.Vpn -> live.isVpnOn
    else -> false
}

private fun Keyboard.isReady(tool: Tool) = when (tool) {
    Tool.Undo -> target?.canUndo == true
    Tool.Redo -> target?.canRedo == true
    else -> true
}

/** Some icons have a color that says something. */
private fun Keyboard.signal(tool: Tool): Color? = when {
    tool == Tool.Recorder -> Bad
    tool == Tool.Vpn -> if (live.isVpnOn) Good else Bad
    tool == Tool.Messages && live.waiting.isNotEmpty() -> Good
    tool == Tool.Incognito && isIncognito -> Warm
    else -> null
}

@Composable
private fun ToolButton(tool: Tool, keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val isOn = keyboard.isOn(tool)
    if (tool == Tool.XRay) return XRayButton(keyboard, look, isOn, modifier)
    if (tool == Tool.Ai) return AiButton(keyboard, look, isOn, modifier)
    val isReady = keyboard.isReady(tool)
    StripButton(look, { keyboard.use(tool) }, modifier, isReady, isOn) {
        ToolIcon(tool.icon, tool.about, look, isOn, Modifier.size(22.dp).alpha(if (isReady) 1f else 0.35f), keyboard.signal(tool))
        Count(tool, keyboard, look, Modifier.align(AbsoluteAlignment.TopRight))
    }
}

/** How many messages wait, in the corner of their button. */
@Composable
private fun Count(tool: Tool, keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val count = if (tool == Tool.Messages) keyboard.live.waiting.sumOf { it.count } else 0
    if (count == 0) return
    Box(modifier.padding(2.dp).clip(RoundedCornerShape(50)).drawBehind { drawRect(Bad) }.padding(horizontal = 4.dp).clearAndSetSemantics {}) {
        KeyText(number(count), 10.dp, Color.White, look)
    }
}

/** Holding it looks through the keyboard. Two quick taps keep it that way, and one more tap ends it. */
@Composable
private fun XRayButton(keyboard: Keyboard, look: KeyLook, isOn: Boolean, modifier: Modifier) {
    Box(
        modifier
            .fillMaxHeight()
            .testTag("x_ray")
            .pointerInput(keyboard) {
                var tappedAt = Long.MIN_VALUE / 2
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val wasLocked = keyboard.isXRayLocked
                    val isSecond = down.uptimeMillis - tappedAt < viewConfiguration.doubleTapTimeoutMillis
                    keyboard.holdXRay(true)
                    val up = waitForUpOrCancellation()
                    val isTap = up != null && up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                    when {
                        wasLocked && isTap -> keyboard.lockXRay(false)
                        isSecond && isTap -> keyboard.lockXRay(true)
                        else -> keyboard.holdXRay(false)
                    }
                    tappedAt = if (isTap && !wasLocked && !isSecond) up!!.uptimeMillis else Long.MIN_VALUE / 2
                }
            }
            // Nobody can hold a button with a screen reader.
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = Tool.XRay.about
                selected = keyboard.isXRayLocked
                onClick { keyboard.lockXRay(!keyboard.isXRayLocked); true }
            },
    ) {
        Box(Modifier.fillMaxSize().then(look.pill(isOn)), Alignment.Center) { ToolIcon(Tool.XRay.icon, null, look, isOn, Modifier.size(22.dp)) }
    }
}

@Composable
private fun AiButton(keyboard: Keyboard, look: KeyLook, isOpen: Boolean, modifier: Modifier) {
    val name = Modifier.semantics { contentDescription = Tool.Ai.about }
    if (!look.isNinja) {
        return StripButton(look, { keyboard.use(Tool.Ai) }, modifier.then(name), isOpen = isOpen) {
            KeyText("AI", 21.dp, if (isOpen) look.accent else look.letters, look, Modifier.clearAndSetSemantics {})
        }
    }
    Box(modifier) {
        StripButton(look, { keyboard.use(Tool.Ai) }, name, isOpen = isOpen, isLit = true) {
            // Leaves some room for the star.
            Row(Modifier.padding(end = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                ToolIcon(Tool.Ai.icon, null, look, isOpen, Modifier.size(17.dp))
                KeyText("AI", 17.dp, if (isOpen) look.accent else look.words, look, Modifier.clearAndSetSemantics {}, look.keyFont)
            }
        }
        // Sticks out over the edge of the keyboard.
        val place = Modifier.align(AbsoluteAlignment.TopRight).absoluteOffset(x = 5.dp, y = (-6).dp).size(33.dp)
        if (look.hasStars) Image(painterResource(R.drawable.ic_steel_star), null, place)
    }
}

// --- The drawer ---

/** In the place of the keys: every tool that is not in the strip, with its name, and the user's apps. */
@Composable
internal fun DrawerPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val context = LocalContext.current
    val apps by produceState(emptyList<Pair<com.example.data.QuickApp, Bitmap>>()) {
        value = withContext(Dispatchers.Default) { QuickApps(context).shown().map { it to it.icon.toBitmap(96, 96) } }
    }
    val tools = keyboard.settings.drawer
    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val columns = (maxWidth / (76.dp * look.panelScale.coerceAtMost(1.5f))).toInt().coerceIn(3, 8)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("drawer").padding(vertical = 3.dp)) {
                for (row in tools.chunked(columns)) Row(Modifier.fillMaxWidth()) {
                    for (tool in row) DrawerTool(tool, keyboard, look, Modifier.weight(1f))
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
                if (apps.isNotEmpty()) PanelText("Go to", look, Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp))
                for (row in apps.chunked(columns)) Row(Modifier.fillMaxWidth()) {
                    for ((app, icon) in row) {
                        Column(
                            Modifier.weight(1f).clickable(role = Role.Button) { keyboard.openApp(app.id) }.padding(vertical = 6.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(icon.asImageBitmap(), null, Modifier.size(32.dp))
                            KeyText(app.name, 12.dp, look.words, look, Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        PanelKeys {
            PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
            PanelKey("CHANGE THE STRIP", look, keyboard::openSettings, Modifier.weight(2f).fillMaxHeight())
        }
    }
}

@Composable
private fun DrawerTool(tool: Tool, keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val isOn = keyboard.isOn(tool)
    Column(
        modifier
            .heightIn(min = 62.dp)
            .padding(2.dp)
            .then(look.pane(isButton = true))
            .clip(RoundedCornerShape(9.dp))
            .clickable(role = Role.Button) { keyboard.use(tool) }
            .semantics(mergeDescendants = true) {
                contentDescription = tool.about
                if (tool == Tool.Incognito || tool == Tool.XRay || tool == Tool.Recorder) selected = isOn
            }
            .testTag("tool_${tool.name}")
            .padding(vertical = 7.dp, horizontal = 3.dp),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        ToolIcon(tool.icon, null, look, isOn, Modifier.size(24.dp), keyboard.signal(tool))
        KeyText(tool.label, 11.5.dp, if (isOn) look.accent else look.words, look, Modifier.padding(top = 5.dp).shrinkToFit().clearAndSetSemantics {})
    }
}

// --- What is going on ---

private class Pill(val text: String, val about: String, val color: Color, val isRecording: Boolean = false, val onClick: () -> Unit)

@Composable
private fun pills(keyboard: Keyboard): List<Pill> = buildList {
    val live = keyboard.live
    live.recording?.let { add(Pill("● ${clock(it)}", "Recording for ${clock(it)}. Tap to stop and keep it.", Bad, isRecording = true, onClick = keyboard::record)) }
    if (keyboard.isIncognito) add(Pill("INCOGNITO", "The incognito shield is up. Tap to take it down.", Warm) { keyboard.use(Tool.Incognito) })
    if (live.isReading) add(Pill("■ READING", "Reading aloud. Tap to stop.", Good, onClick = keyboard::readAloud))
    live.call?.let { call ->
        if (!call.isRinging) {
            add(Pill("SPEAKER", "You are on a call. Tap to switch the loudspeaker.", Good, onClick = keyboard::switchSpeaker))
        } else if (call.isMarked && !keyboard.isLocked) {
            if (call.canDecline) add(Pill("SPAM? DECLINE", "${call.from} is calling, and it is marked as spam. Tap to turn the call down.", Bad) { keyboard.settle(call, isTaken = false) })
            if (call.canAnswer) add(Pill("TAKE IT", "Take the call from ${call.from}.", Warm) { keyboard.settle(call, isTaken = true) })
        }
    }
    if (live.hasProtonVpn) add(Pill(if (live.isVpnOn) "VPN ON" else "VPN OFF", if (live.isVpnOn) "The VPN is on. Tap to open Proton VPN." else "The VPN is off. Tap to open Proton VPN.", if (live.isVpnOn) Good else Bad, onClick = live::openVpn))
    live.pile?.let { add(Pill("$it DOWNLOADS", "$it unsorted files lie in Downloads. Tap to sort them.", Warm, onClick = keyboard::sortDownloads)) }
}

internal fun clock(millis: Long) = "%d:%02d".format(millis / 60_000, millis / 1_000 % 60)

/** A narrow row above the strip: the buttons for texts, calls and mail, and everything that is going on. */
@Composable
internal fun LiveBar(keyboard: Keyboard, look: KeyLook, hasComms: Boolean) {
    // A running recording is always shown, whatever the settings say, and also while the keyboard hides.
    val isQuiet = !keyboard.settings.liveBar || keyboard.isStealth || keyboard.isXRay
    val pills = pills(keyboard).filter { !isQuiet || it.isRecording }
    if (pills.isEmpty() && !hasComms) return
    Row(Modifier.fillMaxWidth().height(if (hasComms) COMMS else 32.dp).padding(horizontal = look.side + 2.dp, vertical = 2.dp).testTag("live_bar"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        // Their place stays when the keyboard hides, so that no key moves away under a finger.
        if (hasComms && !isQuiet) CommButtons(keyboard, look, if (look.isNinja) Modifier.padding(start = 20.dp) else Modifier)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { for (pill in pills) {
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(50))
                    .drawBehind {
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(pill.color, cornerRadius = round, alpha = 0.16f)
                        drawRoundRect(pill.color, cornerRadius = round, alpha = 0.7f, style = Stroke(1.dp.toPx()))
                    }
                    .clickable(role = Role.Button, onClick = pill.onClick)
                    .semantics(mergeDescendants = true) { contentDescription = pill.about }
                    .padding(horizontal = 10.dp),
                Alignment.Center,
            ) { KeyText(pill.text, 12.5.dp, pill.color, look, Modifier.clearAndSetSemantics {}) }
        } }
    }
}

// --- What was just caught ---

/** Right above the keys: the picture, the file or the words that were just taken, and what can be done with them. */
@Composable
internal fun CaughtCard(keyboard: Keyboard, look: KeyLook) {
    val caught = keyboard.caught
    val words = keyboard.caughtWords
    if (caught.isEmpty() && words == null || keyboard.isLocked || keyboard.isStealth || keyboard.isXRay) return
    Column(Modifier.fillMaxWidth().padding(horizontal = look.side + 3.dp, vertical = 3.dp).then(look.pane()).padding(6.dp).testTag("caught")) {
        if (words != null) {
            PanelText(words, look, Modifier.fillMaxWidth().heightIn(max = 96.dp).verticalScroll(rememberScrollState()).padding(4.dp).testTag("caught_words"))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.horizontalScroll(rememberScrollState()).weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    for (one in caught) {
                        val preview by produceState<Bitmap?>(null, one) { value = withContext(Dispatchers.IO) { one.preview(160) } }
                        val frame = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))
                        preview?.let { Image(it.asImageBitmap(), "Picture: ${one.name}", frame, contentScale = ContentScale.Crop) }
                            ?: Box(frame, Alignment.Center) { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, Modifier.size(34.dp), tint = look.tools) }
                    }
                    if (caught.size == 1) PanelText(caught.single().name, look, Modifier.width(150.dp), maxLines = 2)
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(42.dp).padding(top = 3.dp)) {
            val key = Modifier.weight(1f).fillMaxHeight()
            if (words != null) {
                PanelKey("INSERT", look, keyboard::insertCaughtWords, key, isMain = true)
                PanelKey("READ", look, { keyboard.read(words) }, key)
            } else {
                PanelKey("PUT IN", look, keyboard::sendCaught, key, isMain = true)
                PanelKey("SHARE", look, keyboard::shareCaught, key)
                if (caught.any { it.isPicture }) {
                    PanelKey("WORDS", look, keyboard::readCaught, key)
                    PanelKey("PDF", look, { keyboard.use(Tool.Pdf) }, key)
                }
            }
            PanelKey("DROP", look, keyboard::dropCaught, key)
        }
    }
}
