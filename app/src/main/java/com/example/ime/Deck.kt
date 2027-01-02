package com.example.ime

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Everything that the strip above the keys can hold. What the user does not want there waits in the drawer behind the arrow, or is
 * hidden.
 *
 * @property label under the icon in the drawer
 * @property about what it does, for the settings and for those who listen to the screen
 */
enum class Tool(val label: String, val about: String) {
    Undo("UNDO", "Undo"),
    Redo("REDO", "Redo"),
    Clipboard("CLIPS", "Clipboard"),
    Voice("VOICE", "Voice typing"),
    Ai("AI CORE", "AI CORE"),
    XRay("X-RAY", "X-Ray: hold to look through the keyboard, tap twice to keep it"),
    Attach("ATTACH", "Attach one file"),
    Photos("PHOTOS", "Attach a picture from your photos"),
    Review("PROOFREAD", "Proofread every paragraph"),
    Messages("MESSAGES", "Unread messages and quick replies"),
    ReadAloud("READ ALOUD", "Read the text aloud"),
    Camera("CAMERA", "Take a picture"),
    Snip("SNIP", "Cut out a piece of the screen"),
    GrabText("GRAB TEXT", "Read the text in a piece of the screen"),
    Batch("BATCH", "Sort many files at once"),
    Recorder("RECORD", "Record a voice memo into the vault"),
    Speaker("SPEAKER", "Switch the loudspeaker of a call"),
    Incognito("INCOGNITO", "Incognito shield"),
    Vpn("VPN", "VPN shield"),
    Pdf("SAVE PDF", "Save the text as a PDF"),
    Diagnostics("DIAGNOSE", "Developer diagnostics"),
    Settings("SETTINGS", "Keyboard settings"),
    Keyboards("KEYBOARDS", "Other keyboards"),
    ;

    /** So that nobody locks themselves out. */
    val mayBeHidden get() = this != Settings

    val icon: ImageVector
        get() = when (this) {
            Undo -> Icons.AutoMirrored.Filled.Undo
            Redo -> Icons.AutoMirrored.Filled.Redo
            Clipboard -> Icons.Filled.ContentPaste
            Voice -> Icons.Filled.Mic
            Ai -> Icons.Filled.AutoAwesome
            XRay -> KeyIcons.XRay
            Attach -> Icons.Filled.Add
            Photos -> Icons.Filled.PhotoLibrary
            Review -> Icons.Filled.Spellcheck
            Messages -> Icons.Filled.Forum
            ReadAloud -> Icons.AutoMirrored.Filled.VolumeUp
            Camera -> Icons.Filled.PhotoCamera
            Snip -> Icons.Filled.Screenshot
            GrabText -> Icons.Filled.DocumentScanner
            Batch -> KeyIcons.Batch
            Recorder -> Icons.Filled.FiberManualRecord
            Speaker -> Icons.Filled.Campaign
            Incognito -> KeyIcons.Incognito
            Vpn -> Icons.Filled.VpnLock
            Pdf -> Icons.Filled.PictureAsPdf
            Diagnostics -> Icons.Filled.BugReport
            Settings -> Icons.Filled.Settings
            Keyboards -> Icons.Filled.Language
        }

    companion object {
        /** What stands in the strip at first. */
        val FIRST = listOf(Undo, Redo, Clipboard, Voice, ReadAloud, Ai, XRay)

        /** The same before there was reading aloud. Every other setting wrote it down, too, so it is nobody's choice. */
        internal val OLD_FIRST = listOf(Undo, Redo, Clipboard, Voice, Ai, XRay, Attach)
    }
}

/** A whole strip for one kind of work. */
enum class StripPreset(val label: String, val tools: List<Tool>) {
    Tactical("TACTICAL", listOf(Tool.Undo, Tool.Redo, Tool.Clipboard, Tool.Voice, Tool.ReadAloud, Tool.Ai, Tool.XRay)),
    Chat("CHAT", listOf(Tool.Undo, Tool.Voice, Tool.ReadAloud, Tool.Ai, Tool.Messages, Tool.Photos, Tool.Review)),
    Pictures("PICTURES", listOf(Tool.Camera, Tool.Snip, Tool.GrabText, Tool.Ai, Tool.Photos, Tool.Attach, Tool.Pdf)),
    Private("PRIVATE", listOf(Tool.Undo, Tool.Clipboard, Tool.Ai, Tool.Incognito, Tool.XRay, Tool.Vpn, Tool.Recorder)),
}

/** What is already hidden stays hidden, unless the preset needs it. */
fun KeyboardSettings.wear(tools: List<Tool>) = copy(strip = tools, hidden = hidden - tools.toSet())

/** Where a tool is. */
enum class Spot(val label: String) { Strip("STRIP"), Drawer("DRAWER"), Hidden("HIDDEN") }

/** What waits behind the arrow. */
val KeyboardSettings.drawer: List<Tool> get() = Tool.entries.filter { it !in strip && it !in hidden }

fun KeyboardSettings.spotOf(tool: Tool) = if (tool in strip) Spot.Strip else if (tool in hidden) Spot.Hidden else Spot.Drawer

/** Puts a tool somewhere else. A new one in the strip stands at its end. */
fun KeyboardSettings.put(tool: Tool, spot: Spot): KeyboardSettings {
    val target = if (spot == Spot.Hidden && !tool.mayBeHidden) Spot.Drawer else spot
    return copy(
        strip = if (target == Spot.Strip) (if (tool in strip) strip else strip + tool) else strip - tool,
        hidden = if (target == Spot.Hidden) hidden + tool else hidden - tool,
    )
}

/** Moves a tool in the strip by so many places to the right. */
fun KeyboardSettings.move(tool: Tool, by: Int): KeyboardSettings {
    val from = strip.indexOf(tool)
    if (from < 0) return this
    val to = (from + by).coerceIn(strip.indices)
    return copy(strip = (strip - tool).toMutableList().apply { add(to, tool) })
}
