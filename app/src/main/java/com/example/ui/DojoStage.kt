package com.example.ui

import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.avatar.CageView
import com.example.avatar.LipGear
import com.example.avatar.LipSync
import com.example.avatar.MaskLight
import com.example.avatar.Mood
import com.example.avatar.Move
import com.example.avatar.NinjaView
import com.example.avatar.Quip
import com.example.avatar.Shot
import com.example.avatar.StageGuard
import com.example.data.Kennel
import com.example.data.KennelPlace
import com.example.data.Saved
import com.example.ui.theme.Mist
import com.example.ui.theme.SteelEdge
import com.example.voice.GeminiVoice
import com.example.voice.Speaker
import com.example.voice.Talker
import com.example.voice.VoiceSource
import com.example.voice.Voices
import kotlinx.coroutines.launch

/** The living ninja in the Dojo, or what the phone can show instead of him. Swiping turns him around. */
@Composable
fun DojoStage(isSick: Boolean, isAway: Boolean, standIn: @Composable () -> Unit) {
    val context = LocalContext.current
    val kennel = remember { Kennel(context) }
    val isCaged by kennel.changes.collectAsState(kennel.isCaged)
    val guard = remember { StageGuard(context) }
    var isPossible by remember { mutableStateOf(guard.isOpen) }
    if (!isPossible) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.barred(isCaged)) { standIn() }
            if (guard.hasGivenUp) {
                Note("This phone's graphics stopped him twice, so you see his portrait. Nothing else is affected.", Modifier.padding(horizontal = 18.dp))
                TextAction("TRY 3D AGAIN", { guard.tryAgain(); isPossible = guard.isOpen })
            }
        }
        return
    }

    val isSpeaking by remember { Speaker.of(context) }.isSpeaking.collectAsState()
    var turn by remember { mutableFloatStateOf(0f) }
    val frame = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .height(360.dp)
            .clip(frame)
            .background(Brush.radialGradient(listOf(Color(0xFF2B343B), Color(0xFF161B1F))))
            .border(1.2.dp, SteelEdge, frame)
            .barred(isCaged)
            .pointerInput(Unit) { detectHorizontalDragGestures { _, by -> turn = (turn + by * 0.4f).coerceIn(-170f, 170f) } }
            .testTag("dojo_stage"),
    ) {
        if (!isAway) {
            NinjaView(
                shot = if (isCaged) Shot.Full else Shot.Half,
                move = if (isCaged) Move.Bars else if (isSick) Move.Dizzy else if (isSpeaking) Move.Talk else Move.Idle,
                mood = if (isSick) Mood.Startled else if (isCaged) Mood.Sly else Mood.Calm,
                turn = turn,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Puts the glowing bars in front. */
private fun Modifier.barred(isBarred: Boolean) = if (!isBarred) this else drawWithContent {
    drawContent()
    drawIntoCanvas { CageView.draw(it.nativeCanvas, Paint(Paint.ANTI_ALIAS_FLAG), size.width, size.height, density, 1f) }
}

/** The color of the lights on his mask. Each tap shows the next one. */
@Composable
fun MaskLightButton(modifier: Modifier) {
    val context = LocalContext.current
    val saved = remember { MaskLight.saved(context) }
    val light by saved.changes.collectAsState(saved.value)
    ForgedButton("LIGHTS: ${light.label}", SmallSteelForge, { saved.value = light.next }, modifier.testTag("mask_light"))
}

/** The buttons that call him out, and the one that locks him up. */
@Composable
fun SummonButtons(summon: Summon) {
    val context = LocalContext.current
    val kennel = remember { Kennel(context) }
    val isCaged by kennel.changes.collectAsState(kennel.isCaged)
    val place by kennel.place.changes.collectAsState(kennel.place.value)
    val scope = rememberCoroutineScope()

    Label("SUMMON HIM AS")
    Gap(8.dp)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (who in listOf(Talker.Cypher, Talker.Sugartaint, Talker.Vector)) {
            ForgedButton(who.title.uppercase(), if (who == Talker.Sugartaint) CarbonRedForge else CarbonGoldForge, { summon.call(who) }, Modifier.weight(1f).testTag("summon_${who.name}"), enabled = !isCaged)
        }
    }
    Gap(14.dp)
    ForgedButton(
        if (isCaged) "LET HIM OUT OF CAGE 13" else "PUT HIM IN HIS CAGE",
        if (isCaged) GoldPlateForge else HazardForge,
        {
            if (isCaged) {
                kennel.isCaged = false
            } else {
                scope.launch { Voices.of(context).stop() }
                kennel.isCaged = true
            }
        },
        Modifier.fillMaxWidth().testTag("btn_cage"),
    )
    Gap(8.dp)
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(6.dp)) {
        for (each in KennelPlace.entries) Choice(each.label, each == place, { kennel.place.value = each }, Modifier.fillMaxWidth().testTag("kennel_${each.name}"))
    }
    Gap(6.dp)
    Note(
        "In his cage he is silent, shows no messages and goes nowhere, and the keyboard's sounds are off too. The floating ninja can also be caged on the spot: tap him " +
            "three times until he sees stars, then drag him into the cage. A tap on the cage lets him out.",
    )
}

/** Whose voice he has, and how closely his mouth follows it. */
@Composable
fun VoiceCard() {
    val context = LocalContext.current
    val source = remember { Voices.source(context) }
    val now by source.changes.collectAsState(source.value)
    val gear = remember { Saved.choice(context, "lip_gear", LipGear.Auto) }
    val lips by gear.changes.collectAsState(gear.value)
    val scope = rememberCoroutineScope()

    ForgedCard {
        Heading("VOICES")
        Gap(8.dp)
        Body("For the ninja, the crew and everything that is read out loud.")
        Gap(14.dp)
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (each in VoiceSource.entries) Choice(each.label, each == now, { source.value = each }, Modifier.weight(1f).testTag("voice_${each.name}"))
        }
        Gap(8.dp)
        Note(
            if (now == VoiceSource.Phone) {
                "The phone's own voice. Free, without any network, and no word leaves the phone."
            } else {
                "Google reads with your Gemini key, so the words go to Google. Free on Google's free plan. With billing switched on, ten seconds cost about half a cent. Without a key or a network, the phone's voice takes over."
            },
        )
        if (now == VoiceSource.Gemini) for (talker in Talker.entries) VoiceRow(talker)
        Gap(14.dp)
        ForgedButton("HEAR HIM", CarbonGoldForge, { scope.launch { Voices.of(context).run { if (now == VoiceSource.Phone) say(Quip.entries.random()) else say("Omni Ninja, reporting for paperwork.") } } }, Modifier.fillMaxWidth().testTag("voice_try"))
        Gap(18.dp)
        CardDivider()
        Gap(14.dp)
        Label("LIP-SYNC")
        Gap(8.dp)
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (each in LipGear.entries) Choice(each.label, each == lips, { gear.value = each }, Modifier.weight(1f).testTag("lips_${each.name}"))
        }
        Gap(8.dp)
        Note(lips.about + if (lips == LipGear.Auto) " Right now: ${remember(lips) { LipSync(context).gear }.label}." else "")
    }
}

/** Steps through Google's voices, or takes the number of one that the user has made in AI Studio. */
@Composable
private fun VoiceRow(talker: Talker) {
    val context = LocalContext.current
    val saved = remember { Voices.profile(context, talker) }
    val voice by saved.changes.collectAsState(saved.value)
    Gap(12.dp)
    Label(talker.title)
    Gap(5.dp)
    ForgedTextField(voice, { saved.value = it.trim() }, "Voice", Modifier.fillMaxWidth().testTag("voice_of_${talker.name}"))
    Gap(6.dp)
    TwoButtons {
        val names = GeminiVoice.VOICES.keys.toList()
        ForgedButton("NEXT VOICE", SmallSteelForge, { saved.value = names[(names.indexOf(voice) + 1) % names.size] }, Modifier.weight(1f).testTag("voice_next_${talker.name}"))
        ForgedButton("AS IT WAS", SmallSteelForge, { saved.value = talker.voice }, Modifier.weight(1f))
    }
    Gap(4.dp)
    Note(GeminiVoice.VOICES[voice]?.let { "$voice sounds $it." } ?: "A voice of your own from Google AI Studio. Its number starts with voice.", color = Mist)
}
