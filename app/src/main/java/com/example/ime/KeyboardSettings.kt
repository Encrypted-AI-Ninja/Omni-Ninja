package com.example.ime

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.content.edit
import com.example.data.changes
import com.example.ui.theme.Gold
import com.example.ui.theme.Night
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
    val height: Int = 320,
    val tallIn: Set<Browser> = setOf(Browser.Brave, Browser.Firefox),
    val autoCapitals: Boolean = true,
    val autoCorrect: Boolean = false,
    val doubleSpacePeriod: Boolean = false,
    val suggestions: Boolean = true,
    val swipePurge: Boolean = true,
    val vibration: Boolean = true,
    val keepsClips: Boolean = true,
) {
    fun heightIn(app: String) = if (tallIn.any { it.app == app }) maxOf(height, TALL) else height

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
        private const val TALL = 410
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
            putStringSet("tallIn", new.tallIn.map { it.name }.toSet())
            putBoolean("autoCapitals", new.autoCapitals)
            putBoolean("autoCorrect", new.autoCorrect)
            putBoolean("doubleSpacePeriod", new.doubleSpacePeriod)
            putBoolean("suggestions", new.suggestions)
            putBoolean("swipePurge", new.swipePurge)
            putBoolean("vibration", new.vibration)
            putBoolean("keepsClips", new.keepsClips)
        }
    }

    private fun read(): KeyboardSettings {
        val normal = KeyboardSettings()
        return KeyboardSettings(
            theme = named<KeyboardTheme>(saved.getString("theme", null)) ?: normal.theme,
            letterColor = named<LetterColor>(saved.getString("letterColor", null)) ?: normal.letterColor,
            solidity = saved.getInt("solidity", normal.solidity).coerceIn(KeyboardSettings.SOLIDITIES),
            height = saved.getInt("height", normal.height).coerceIn(KeyboardSettings.HEIGHTS),
            tallIn = saved.getStringSet("tallIn", null)?.mapNotNull { named<Browser>(it) }?.toSet() ?: normal.tallIn,
            autoCapitals = saved.getBoolean("autoCapitals", normal.autoCapitals),
            autoCorrect = saved.getBoolean("autoCorrect", normal.autoCorrect),
            doubleSpacePeriod = saved.getBoolean("doubleSpacePeriod", normal.doubleSpacePeriod),
            suggestions = saved.getBoolean("suggestions", normal.suggestions),
            swipePurge = saved.getBoolean("swipePurge", normal.swipePurge),
            vibration = saved.getBoolean("vibration", normal.vibration),
            keepsClips = saved.getBoolean("keepsClips", normal.keepsClips),
        )
    }

    private inline fun <reified T : Enum<T>> named(name: String?): T? = enumValues<T>().find { it.name == name }
}
