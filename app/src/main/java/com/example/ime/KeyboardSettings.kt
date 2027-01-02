package com.example.ime

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import com.example.data.changes
import com.example.ui.theme.Atkinson
import com.example.ui.theme.Gold
import com.example.ui.theme.Inconsolata as InconsolataFont
import com.example.ui.theme.Night
import com.example.ui.theme.Rajdhani as RajdhaniFont
import com.example.ui.theme.RobotoCondensed as RobotoCondensedFont
import com.example.ui.theme.Snow
import com.example.ui.theme.SteelTop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How the keyboard looks and types. */
data class KeyboardSettings(
    val theme: KeyboardTheme = KeyboardTheme.NinjaGlass,
    val letterColor: LetterColor = LetterColor.OfTheme,
    /** In percent. The app behind the keyboard shows through the rest. */
    val solidity: Int = 100,
    /** In dp, without the bar at the bottom of the phone. */
    val height: Int = 350,
    /** How far the keys are raised above the bar at the bottom of the phone, in dp. Never below zero: the last row would sink. */
    val bottomOffsetDp: Int = 0,
    val font: KeyFont = KeyFont.OfTheme,
    /** In percent. */
    val keyTextSize: Int = 100,
    /** In percent, on top of the phone's own text size. */
    val panelTextSize: Int = 100,
    val tallIn: Set<Browser> = setOf(Browser.Brave, Browser.Firefox),
    val autoCapitals: Boolean = true,
    val autoCorrect: Boolean = false,
    val doubleSpacePeriod: Boolean = false,
    val suggestions: Boolean = true,
    val swipePurge: Boolean = true,
    val haptics: Haptics = Haptics.CrispMechanical,
    val keySounds: Boolean = true,
    val steelSounds: Boolean = true,
    val cueSounds: Boolean = true,
    /** "Cypher online": the lines that the user has recorded. */
    val voiceLines: Boolean = true,
    /** In percent. */
    val volume: Int = 50,
    val keepsClips: Boolean = true,
    /** What stands above the keys, from left to right. */
    val strip: List<Tool> = Tool.FIRST,
    val hidden: Set<Tool> = emptySet(),
    /** The strip that the user has put away under MINE. Empty as long as there is none. */
    val ownStrip: List<Tool> = emptyList(),
    /** Two and a half seconds on the space bar blow up what was typed. */
    val detonator: Boolean = true,
    /** The row with the VPN, the unread messages and everything else that is going on. */
    val liveBar: Boolean = true,
    /** The buttons for texts, calls and mail that stand in that row. */
    val comms: Set<Comm> = Comm.entries.toSet(),
    /** Whoever is not in here has the color of the theme. */
    val commColors: Map<Comm, LetterColor> = emptyMap(),
    /** In percent, for all three. Their red numbers are never see-through. */
    val commSolidity: Int = 100,
) {
    /** The color of a button, or the theme's own where nobody could make out the chosen one. */
    fun colorOf(comm: Comm) = commColors[comm]?.color?.takeIf { it.isReadableOn(theme.bottom) } ?: icons

    fun heightIn(app: String) = if (tallIn.any { it.app == app }) maxOf(height, TALL) else height

    /** What fits on a screen this high. Most of a phone that is held sideways would be keyboard otherwise. */
    fun heightOn(screen: Int, app: String) = minOf(heightIn(app), screen * MOST / 100)

    /** How far the keys may be raised on a screen this high: never below Android's bar, and never so high that the text field is gone. */
    fun liftOn(screen: Int, app: String): Int {
        val room = screen * MOST_WITH_LIFT / 100 - heightOn(screen, app)
        return bottomOffsetDp.coerceIn(0, room.coerceAtLeast(0))
    }

    /** The chosen color for the letters, or the theme's own where the chosen one could not be read. */
    val letters get() = letterColor.color?.takeIf { it.isReadableOn(theme.key.compositeOver(theme.bottom)) } ?: theme.letters

    /** The theme's accent color, darker on a light theme so that the icons can be made out. */
    val icons get() = theme.accent.takeIf { it.isReadableOn(theme.bottom) } ?: lerp(theme.accent, theme.letters, 0.4f)

    private fun Color.isReadableOn(back: Color): Boolean {
        val contrast = (luminance() + 0.05f) / (back.luminance() + 0.05f)
        return maxOf(contrast, 1 / contrast) >= 3f
    }

    companion object {
        val HEIGHTS = 280..450
        val SOLIDITIES = 10..100
        val OFFSETS = 0..160
        val KEY_TEXT_SIZES = 70..150
        val PANEL_TEXT_SIZES = 80..180
        val VOLUMES = 10..100
        val COMM_SOLIDITIES = 20..100
        private const val TALL = 450

        /** In percent of the screen. */
        private const val MOST = 55
        private const val MOST_WITH_LIFT = 72
    }
}

/** Ninja Glass is the keyboard's own look, Forged Steel the look of the app. The others come from the first Ninja Seek. */
enum class KeyboardTheme(
    val label: String,
    val top: Color,
    val bottom: Color,
    val key: Color,
    val accent: Color,
    val letters: Color,
) {
    NinjaGlass("Ninja Glass", Color(0xFF1C2B2B), Color(0xFF192123), Color(0x11FFFFFF), Color(0xFF78F5A8), Color(0xFF78F5A8)),
    ForgedSteel("Forged Steel", SteelTop, Night, Color(0xFF2B3136), Gold, Snow),
    GlassDark("Glass Dark", Color(0xFF10141D), Color(0xFF07090C), Color(0x3B2C3549), Color(0xFF90CAF9), Color(0xFFE3F2FD)),
    CyberNeon("Cyber Neon", Color(0xFF0F081D), Color(0xFF05010B), Color(0x401D1331), Color(0xFFFF007F), Color(0xFF00FFFF)),
    GhostLight("Ghost Light", Color(0xFFF0F4F8), Color(0xFFD9E2EC), Color(0x40B0C4DE), Color(0xFF4A90E2), Color(0xFF102A43)),
    SolarizedCyber("Solarized Cyber", Color(0xFF1D1B16), Color(0xFF0D0B09), Color(0x404E4431), Color(0xFFFFB300), Color(0xFFFFE082)),
}

enum class LetterColor(val label: String, val color: Color?) {
    OfTheme("The theme's own", null),
    White("White", Color(0xFFFFFFFF)),
    Red("Red", Color(0xFFFF003C)),
    Green("Green", Color(0xFF39FF14)),
    Yellow("Yellow", Color(0xFFE0FF00)),
    Orange("Orange", Color(0xFFFF5E00)),
    Pink("Pink", Color(0xFFFF00FF)),
    Purple("Purple", Color(0xFFB026FF)),
    Blue("Blue", Color(0xFF00E5FF)),
}

/** What the letters on the keys and the texts in the panels look like. */
enum class KeyFont(val label: String, val family: FontFamily?) {
    OfTheme("The theme's own", null),
    Inconsolata("Inconsolata", InconsolataFont),
    Rajdhani("Rajdhani", RajdhaniFont),
    RobotoCondensed("Roboto Condensed", RobotoCondensedFont),
    EasyToRead("Easy to read", Atkinson),
}

/** What a key feels like under the finger. */
enum class Haptics(val label: String, val about: String) {
    CrispMechanical("Crisp Mechanical", "A short, sharp click."),
    HeavyForgeThud("Heavy Forge Thud", "A dull blow, like a hammer on steel."),
    SilentStealth("Silent Stealth", "Nothing moves."),
}

/** Browsers in which the keyboard can be taller. */
enum class Browser(val app: String) {
    Brave("com.brave.browser"),
    Firefox("org.mozilla.firefox"),
    Chrome("com.android.chrome"),
}

/** The settings as they are saved on the phone. The app changes them, and the open keyboard follows. */
class SavedKeyboardSettings(context: Context) {
    private val saved = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    val now: KeyboardSettings get() = read()

    /** Starts with the current settings. */
    val changes: Flow<KeyboardSettings> = saved.changes().map { read() }.distinctUntilChanged()

    fun change(change: (KeyboardSettings) -> KeyboardSettings) {
        val new = change(read())
        saved.edit {
            putString("theme", new.theme.name)
            putString("letterColor", new.letterColor.name)
            putInt("solidity", new.solidity)
            putInt("height", new.height)
            putInt("bottomOffsetDp", new.bottomOffsetDp)
            putString("font", new.font.name)
            putInt("keyTextSize", new.keyTextSize)
            putInt("panelTextSize", new.panelTextSize)
            putStringSet("tallIn", new.tallIn.map { it.name }.toSet())
            putBoolean("autoCapitals", new.autoCapitals)
            putBoolean("autoCorrect", new.autoCorrect)
            putBoolean("doubleSpacePeriod", new.doubleSpacePeriod)
            putBoolean("suggestions", new.suggestions)
            putBoolean("swipePurge", new.swipePurge)
            putString("haptics", new.haptics.name)
            putBoolean("keySounds", new.keySounds)
            putBoolean("steelSounds", new.steelSounds)
            putBoolean("cueSounds", new.cueSounds)
            putBoolean("voiceLines", new.voiceLines)
            putInt("volume", new.volume)
            putBoolean("keepsClips", new.keepsClips)
            putString("strip", new.strip.joinToString(",") { it.name })
            putString("ownStrip", new.ownStrip.joinToString(",") { it.name })
            putStringSet("hidden", new.hidden.map { it.name }.toSet())
            putBoolean("detonator", new.detonator)
            putBoolean("liveBar", new.liveBar)
            putStringSet("comms", new.comms.map { it.name }.toSet())
            putStringSet("commColors", new.commColors.map { (comm, color) -> "${comm.name}=${color.name}" }.toSet())
            putInt("commSolidity", new.commSolidity)
        }
    }

    private fun read(): KeyboardSettings {
        val normal = KeyboardSettings()
        return KeyboardSettings(
            theme = named<KeyboardTheme>(saved.getString("theme", null)) ?: normal.theme,
            letterColor = named<LetterColor>(saved.getString("letterColor", null)) ?: normal.letterColor,
            solidity = saved.getInt("solidity", normal.solidity).coerceIn(KeyboardSettings.SOLIDITIES),
            height = saved.getInt("height", normal.height).coerceIn(KeyboardSettings.HEIGHTS),
            bottomOffsetDp = saved.getInt("bottomOffsetDp", normal.bottomOffsetDp).coerceIn(KeyboardSettings.OFFSETS),
            font = named<KeyFont>(saved.getString("font", null)) ?: normal.font,
            keyTextSize = saved.getInt("keyTextSize", normal.keyTextSize).coerceIn(KeyboardSettings.KEY_TEXT_SIZES),
            panelTextSize = saved.getInt("panelTextSize", normal.panelTextSize).coerceIn(KeyboardSettings.PANEL_TEXT_SIZES),
            tallIn = saved.getStringSet("tallIn", null)?.mapNotNull { named<Browser>(it) }?.toSet() ?: normal.tallIn,
            autoCapitals = saved.getBoolean("autoCapitals", normal.autoCapitals),
            autoCorrect = saved.getBoolean("autoCorrect", normal.autoCorrect),
            doubleSpacePeriod = saved.getBoolean("doubleSpacePeriod", normal.doubleSpacePeriod),
            suggestions = saved.getBoolean("suggestions", normal.suggestions),
            swipePurge = saved.getBoolean("swipePurge", normal.swipePurge),
            haptics = named<Haptics>(saved.getString("haptics", null)) ?: if (saved.getBoolean(OLD_VIBRATION, true)) normal.haptics else Haptics.SilentStealth,
            keySounds = saved.getBoolean("keySounds", normal.keySounds),
            steelSounds = saved.getBoolean("steelSounds", normal.steelSounds),
            cueSounds = saved.getBoolean("cueSounds", normal.cueSounds),
            voiceLines = saved.getBoolean("voiceLines", normal.voiceLines),
            volume = saved.getInt("volume", normal.volume).coerceIn(KeyboardSettings.VOLUMES),
            keepsClips = saved.getBoolean("keepsClips", normal.keepsClips),
            strip = saved.getString("strip", null)?.split(",")?.mapNotNull { named<Tool>(it) }?.distinct()?.takeIf { it != Tool.OLD_FIRST } ?: normal.strip,
            ownStrip = saved.getString("ownStrip", null)?.split(",")?.mapNotNull { named<Tool>(it) }?.distinct() ?: normal.ownStrip,
            hidden = saved.getStringSet("hidden", null)?.mapNotNull { named<Tool>(it) }?.filter { it.mayBeHidden }?.toSet() ?: normal.hidden,
            detonator = saved.getBoolean("detonator", normal.detonator),
            liveBar = saved.getBoolean("liveBar", normal.liveBar),
            comms = saved.getStringSet("comms", null)?.mapNotNull { named<Comm>(it) }?.toSet() ?: normal.comms,
            commColors = saved.getStringSet("commColors", null)?.mapNotNull(::readColor)?.toMap() ?: normal.commColors,
            commSolidity = saved.getInt("commSolidity", normal.commSolidity).coerceIn(KeyboardSettings.COMM_SOLIDITIES),
        )
    }

    private fun readColor(saved: String): Pair<Comm, LetterColor>? {
        val (comm, color) = saved.split("=").takeIf { it.size == 2 } ?: return null
        return (named<Comm>(comm) ?: return null) to (named<LetterColor>(color) ?: return null)
    }

    private inline fun <reified T : Enum<T>> named(name: String?): T? = enumValues<T>().find { it.name == name }

    private companion object {
        /** The switch that there was before the haptic profiles. */
        const val OLD_VIBRATION = "vibration"
    }
}
