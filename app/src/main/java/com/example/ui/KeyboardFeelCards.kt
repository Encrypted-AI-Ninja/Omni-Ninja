package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ime.Haptics
import com.example.ime.KeyFeel
import com.example.ime.KeyFont
import com.example.ime.KeyboardSettings
import com.example.ime.Touch
import com.example.voice.CypherLine
import com.example.voice.CypherLines

/** Which letters stand on the keys, and how large. */
@Composable
internal fun LettersCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    ForgedCard {
        Heading("LETTERS")
        Gap(14.dp)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (font in KeyFont.entries) {
                Choice(font.label, settings.font == font, { change { it.copy(font = font) } }, Modifier.fillMaxWidth().testTag("font_${font.name}"), font.family)
            }
        }
        Gap(8.dp)
        Note("\"Easy to read\" is Atkinson Hyperlegible, made by the Braille Institute. No two of its letters look alike.")
        Gap(16.dp)
        Label("Letters on the keys: ${settings.keyTextSize}%")
        SteelSlider(
            settings.keyTextSize,
            KeyboardSettings.KEY_TEXT_SIZES,
            step = 10,
            { size -> change { it.copy(keyTextSize = size) } },
            Modifier.semantics { contentDescription = "Letters on the keys" }.testTag("slider_key_text"),
        )
        Gap(10.dp)
        Label("Texts above the keys: ${settings.panelTextSize}%")
        SteelSlider(
            settings.panelTextSize,
            KeyboardSettings.PANEL_TEXT_SIZES,
            step = 10,
            { size -> change { it.copy(panelTextSize = size) } },
            Modifier.semantics { contentDescription = "Texts above the keys" }.testTag("slider_panel_text"),
        )
    }
}

/** What the keys sound and feel like. Everything can be tried right here. */
@Composable
internal fun FeelCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    val context = LocalContext.current
    val feel = remember { KeyFeel(context.applicationContext) }
    DisposableEffect(feel) { onDispose { feel.close() } }

    fun changeAndTry(touch: Touch, new: (KeyboardSettings) -> KeyboardSettings) {
        change(new)
        feel.feel(touch, new(settings))
    }

    ForgedCard {
        Heading("SOUND AND TOUCH")
        Gap(14.dp)
        Setting("Key ticks", "A mechanical click with every letter.", settings.keySounds) { changeAndTry(Touch.Letter) { it.copy(keySounds = !it.keySounds) } }
        Setting("Forged steel", "A thud for the space bar and a hammer blow for enter.", settings.steelSounds) { changeAndTry(Touch.Enter) { it.copy(steelSounds = !it.steelSounds) } }
        Setting("Stars and explosions", "For the quick swipe that erases, and for the detonator.", settings.cueSounds) { changeAndTry(Touch.Star) { it.copy(cueSounds = !it.cueSounds) } }
        Setting(
            "Cypher's voice", "Your own recordings: \"Cypher online\" when the board or the ninja comes up and when you open AI, \"Standard activation\" when you open texts, calls or mail, when X-Ray locks and when an answer is sent, and \"Recording active\" before the red recorder starts.", settings.voiceLines,
        ) {
            change { it.copy(voiceLines = !it.voiceLines) }
            CypherLines.of(context).say(CypherLine.Active)
        }
        Label("Volume: ${settings.volume}%")
        SteelSlider(
            settings.volume,
            KeyboardSettings.VOLUMES,
            step = 10,
            { volume -> changeAndTry(Touch.Letter) { it.copy(volume = volume) } },
            Modifier.semantics { contentDescription = "Volume" }.testTag("slider_volume"),
        )
        Gap(14.dp)
        Label("Under the finger")
        Gap(8.dp)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (profile in Haptics.entries) {
                Choice("${profile.label}: ${profile.about}", settings.haptics == profile, { changeAndTry(Touch.Letter) { it.copy(haptics = profile) } }, Modifier.fillMaxWidth().testTag("haptics_${profile.name}"))
            }
        }
        Gap(10.dp)
        Note("All of it stops while the ninja is muted or sits in his cage, while your phone is silent, and while a microphone is open. Cypher's voice is also silent during calls, in incognito mode and in password fields.")
    }
}
