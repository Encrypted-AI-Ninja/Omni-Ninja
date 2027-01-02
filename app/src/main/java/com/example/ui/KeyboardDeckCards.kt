package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.QuickApp
import com.example.data.QuickApps
import com.example.data.SavedSwitch
import com.example.ears.Unread
import com.example.ime.KeyboardSettings
import com.example.ime.Spot
import com.example.ime.StripPreset
import com.example.ime.Tool
import com.example.ime.drawer
import com.example.ime.move
import com.example.ime.put
import com.example.ime.wear
import com.example.ui.theme.Jade
import com.example.ui.theme.SteelQuiet
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Which tools stand above the keys, in which order, and which ones wait behind the arrow. */
@Composable
internal fun StripCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    ForgedCard {
        Heading("COMMAND STRIP")
        Gap(8.dp)
        Body("The buttons above the keys. Put them in your order, keep the strip short, and leave the rest in the drawer behind the arrow.")
        Gap(14.dp)
        Label("QUICK PRESETS", color = Jade)
        Gap(8.dp)
        for (row in StripPreset.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                for (preset in row) ForgedButton(preset.label, if (settings.strip == preset.tools) GreenGlassForge else SmallSteelForge, { change { it.wear(preset.tools) } }, Modifier.weight(1f).testTag("preset_${preset.name}"))
            }
            Gap(6.dp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val isMine = settings.ownStrip.isNotEmpty() && settings.strip == settings.ownStrip
            ForgedButton("MINE", if (isMine) GreenGlassForge else SmallSteelForge, { change { it.wear(it.ownStrip) } }, Modifier.weight(1f).testTag("preset_mine"), enabled = settings.ownStrip.isNotEmpty())
            ForgedButton("SAVE AS MINE", SmallSteelForge, { change { it.copy(ownStrip = it.strip) } }, Modifier.weight(1f).testTag("preset_save"), enabled = settings.strip.isNotEmpty() && !isMine)
        }
        Gap(16.dp)
        Label("IN THE STRIP", color = Jade)
        settings.strip.forEachIndexed { i, tool ->
            ToolRow(tool) {
                IconButton({ change { it.move(tool, -1) } }, Modifier.testTag("up_${tool.name}"), enabled = i > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Move ${tool.label} to the left", tint = if (i > 0) Jade else SteelQuiet)
                }
                IconButton({ change { it.move(tool, 1) } }, Modifier.testTag("down_${tool.name}"), enabled = i < settings.strip.lastIndex) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Move ${tool.label} to the right", tint = if (i < settings.strip.lastIndex) Jade else SteelQuiet)
                }
                To(tool, Spot.Drawer, "TO THE DRAWER", change)
            }
        }
        if (settings.strip.isEmpty()) Note("The strip is empty. Everything is in the drawer.", Modifier.padding(vertical = 10.dp))
        Gap(16.dp)
        Label("IN THE DRAWER", color = Jade)
        for (tool in settings.drawer) {
            ToolRow(tool) {
                To(tool, Spot.Strip, "TO THE STRIP", change)
                if (tool.mayBeHidden) To(tool, Spot.Hidden, "HIDE", change)
            }
        }
        if (settings.hidden.isNotEmpty()) {
            Gap(16.dp)
            Label("HIDDEN", color = Jade)
            for (tool in Tool.entries.filter { it in settings.hidden }) ToolRow(tool) { To(tool, Spot.Drawer, "BRING IT BACK", change) }
        }
        Gap(12.dp)
        ForgedButton("AS IT WAS", SmallSteelForge, { change { it.copy(strip = Tool.FIRST, hidden = emptySet()) } }, Modifier.fillMaxWidth().testTag("strip_reset"))
    }
}

@Composable
private fun To(tool: Tool, spot: Spot, label: String, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) =
    ForgedButton(label, SmallSteelForge, { change { it.put(tool, spot) } }, Modifier.testTag("${spot.name}_${tool.name}"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolRow(tool: Tool, buttons: @Composable () -> Unit) {
    CardDivider()
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("row_${tool.name}")) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tool.icon, null, Modifier.size(24.dp), tint = Jade)
            Note(tool.about, Modifier.weight(1f))
        }
        Gap(4.dp)
        FlowRow(Modifier.align(Alignment.End), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(6.dp)) { buttons() }
    }
}

/** What protects the user while they type, and what tells them what is going on. */
@Composable
internal fun StealthCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    val context = LocalContext.current
    val incognito = remember { SavedSwitch.incognito(context) }
    val isUp by produceState(incognito.isOn) { incognito.changes.collect { value = it } }
    ForgedCard {
        Heading("SHIELD AND STEALTH")
        Gap(14.dp)
        Setting("Incognito shield", "In every app: nothing is remembered, learned or kept from the clipboard, and no AI in the cloud is asked. It stays up until you take it down.", isUp) { incognito.isOn = !isUp }
        Setting("Detonator", "Hold the space bar for two and a half seconds to blow up the whole text in the field, the last copy, also in CLIPS, and everything that was just caught. Nothing brings it back. Let go early and nothing happens.", settings.detonator) {
            change { it.copy(detonator = !it.detonator) }
        }
        Setting("Live bar", "A narrow row above the keys with the buttons for texts, calls and mail, the VPN and whatever else is going on.", settings.liveBar) {
            change { it.copy(liveBar = !it.liveBar) }
        }
    }
}

/** The switch for the unread counter is one of Android's own. */
@Composable
internal fun MessagesCard() {
    val context = LocalContext.current
    val isAllowed = lookAgain { Unread.isAllowed(context) }
    ForgedCard {
        Heading("MESSAGES ABOVE THE KEYS")
        Gap(8.dp)
        Body("Counts your unread texts, Messenger, Gmail, Proton Mail and missed calls, and lets you answer a text without leaving the app you are in. Your messaging app sends the answer, so this app needs no right to send texts.")
        Gap(12.dp)
        Label(if (isAllowed) "SWITCHED ON" else "SWITCHED OFF", color = if (isAllowed) SuccessGreen else SteelQuiet)
        Gap(6.dp)
        Note("For this, Android has to let the app see your notifications. They stay in the phone's memory and go to nobody, also when they are read to you. Only if you switched on LISTEN FOR PAYMENTS in your money list, amounts and names are saved there, encrypted. That stops too if you take this back.")
        Gap(14.dp)
        ForgedButton(if (isAllowed) "TAKE IT BACK" else "ALLOW IT", if (isAllowed) SmallSteelForge else GreenPlateForge, { context.open { Unread.permissionPage(context) } }, Modifier.fillMaxWidth().testTag("messages_allow"))
    }
}

/** The apps in the drawer. */
@Composable
internal fun QuickAppsCard() {
    val context = LocalContext.current
    val quick = remember { QuickApps(context) }
    var chosen by remember { mutableStateOf(quick.chosen) }
    var isOpen by remember { mutableStateOf(false) }
    val all by produceState<List<QuickApp>?>(null, isOpen) { if (isOpen && value == null) value = withContext(Dispatchers.Default) { quick.all() } }
    ForgedCard {
        Heading("APPS BEHIND THE ARROW")
        Gap(8.dp)
        Body("Your browsers, the VPN and up to ${QuickApps.MOST} apps, one tap away from every text field.")
        Gap(14.dp)
        ForgedButton(if (isOpen) "CLOSE THE LIST" else "CHOOSE APPS", GreenGlassForge, { isOpen = !isOpen }, Modifier.fillMaxWidth().testTag("apps_choose"))
        if (!isOpen) return@ForgedCard
        Gap(8.dp)
        val apps = all ?: return@ForgedCard Note("One moment...")
        val there = apps.map { it.id }.toSet()
        for (app in apps) {
            val isIn = app.id in chosen
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(isIn, enabled = isIn || chosen.count { it in there } < QuickApps.MOST, role = Role.Checkbox) {
                    chosen = if (isIn) chosen - app.id else chosen.filter { it in there } + app.id
                    quick.chosen = chosen
                }.testTag("app_${app.id}"),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                TickBox(isIn)
                Image(remember(app) { app.icon.toBitmap(72, 72).asImageBitmap() }, null, Modifier.size(30.dp))
                Body(app.name, Modifier.weight(1f))
            }
        }
    }
}
