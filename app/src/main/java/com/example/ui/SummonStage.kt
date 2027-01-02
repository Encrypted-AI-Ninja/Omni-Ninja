package com.example.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.avatar.NinjaView
import com.example.avatar.Shot
import com.example.avatar.Smoke
import com.example.avatar.isCalm
import com.example.data.SavedSwitch
import com.example.ui.theme.Coral
import com.example.ui.theme.Jade
import com.example.ui.theme.Night
import com.example.ui.theme.Snow
import com.example.ui.theme.WarningOrange
import com.example.voice.Speaker
import com.example.voice.Talker

/** The ninja from the waist up, as large as the screen. He slides in through the smoke, talks, listens and looks at the user. */
@Composable
fun SummonStage(summon: Summon) {
    val show by summon.show.collectAsState()
    val who = show.who ?: return
    val context = LocalContext.current
    val isSpeaking by remember { Speaker.of(context) }.isSpeaking.collectAsState()
    var typed by rememberSaveable { mutableStateOf("") }
    val listener = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(summon::ask)
    }
    var deaf by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = summon::dismiss)

    Wear(Look.Star) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Color(0xFF27313A), Color(0xFF12171B), Night)))
                .pointerInput(Unit) {} // Keeps taps from reaching the screen behind.
                .testTag("summon_stage"),
        ) {
            NinjaView(Shot.Bust, Modifier.fillMaxSize().padding(top = 70.dp, bottom = 210.dp), mood = show.mood, light = who.light, entrance = who)
            SmokeBomb(who)
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(14.dp), Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Heading(who.title.uppercase(), Modifier.weight(1f).shrinkToFit())
                    MaskLightButton(Modifier)
                    IconButton(summon::dismiss, Modifier.testTag("summon_close")) { Icon(Icons.Filled.Close, "Close", tint = Snow) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    // On a short screen all of this scrolls, so that there is always room for the field below it.
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(9.dp)) {
                        SunkenBox(edge = (if (show.isProblem) WarningOrange else Jade).copy(alpha = 0.5f)) {
                            Column(Modifier.fillMaxWidth().heightIn(min = 44.dp, max = 170.dp).verticalScroll(rememberScrollState())) {
                                Body(if (show.isThinking) "${who.title} is thinking..." else show.words, Modifier.testTag("summon_words"), color = if (show.isProblem) WarningOrange else Snow)
                            }
                        }
                        deaf?.let { Note(it, Modifier.testTag("summon_deaf"), color = WarningOrange) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (wish in Summon.Wish.entries) ForgedButton(wish.label, TinyChromeForge, { summon.wish(wish) }, Modifier.weight(1f).testTag("wish_${wish.name}"), enabled = !show.isThinking, wraps = true)
                        }
                    }
                    val send = {
                        summon.ask(typed)
                        typed = ""
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        ForgedTextField(typed, { typed = it }, "Talk to ${who.title}...", Modifier.weight(1f).testTag("summon_input"), onSend = send)
                        when {
                            isSpeaking || show.isThinking -> IconTile(rememberVectorPainter(Icons.Filled.Stop), "Be quiet", summon::hush, Modifier.testTag("summon_hush"), Coral)
                            typed.isNotBlank() -> IconTile(rememberVectorPainter(Icons.AutoMirrored.Filled.Send), "Send", send, Modifier.testTag("summon_send"), Coral)
                            else -> IconTile(
                                rememberVectorPainter(Icons.Filled.Mic),
                                "Speak",
                                mic@{
                                    // The phone's own speech window may send the sound to Google.
                                    deaf = if (SavedSwitch.offlineMode(context).isOn || SavedSwitch.incognito(context).isOn) "Offline mode or the incognito shield is on. Type, or use the mic on the Ninja Seek keyboard, which can do without the internet on many phones." else null
                                    if (deaf != null) return@mic
                                    val order = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to ${who.title}")
                                    try {
                                        listener.launch(order)
                                    } catch (_: ActivityNotFoundException) {
                                        deaf = "This phone has no speech service for that. The mic on the Ninja Seek keyboard may still work."
                                    }
                                },
                                Modifier.testTag("summon_mic"),
                                Coral,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** He arrives in a cloud of smoke. */
@Composable
private fun SmokeBomb(who: Talker) {
    if (isCalm(LocalContext.current)) return
    val smoke = remember { Smoke() }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(who) {
        smoke.poof()
        var last = 0L
        while (smoke.isVisible) {
            withFrameNanos { now ->
                if (last != 0L) smoke.update((now - last) / 1e9f)
                last = now
                time = now / 1e9f
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        if (time >= 0f && smoke.isVisible) drawIntoCanvas { smoke.draw(it.nativeCanvas, size.width, size.height) }
    }
}
