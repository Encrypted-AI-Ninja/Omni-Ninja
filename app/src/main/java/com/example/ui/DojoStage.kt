package com.example.ui

import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.avatar.ActionClip
import com.example.avatar.ActionClips
import com.example.avatar.CageView
import com.example.avatar.LipGear
import com.example.avatar.LipSync
import com.example.avatar.MaskLight
import com.example.avatar.Mood
import com.example.avatar.NinjaStyle
import com.example.avatar.NinjaView
import com.example.avatar.Quip
import com.example.avatar.Shot
import com.example.data.Kennel
import com.example.data.KennelPlace
import com.example.data.Saved
import com.example.read.Reader
import com.example.ui.theme.Coral
import com.example.ui.theme.Jade
import com.example.ui.theme.Mist
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.WarningOrange
import com.example.voice.GeminiVoice
import com.example.voice.Talker
import com.example.voice.VoiceSource
import com.example.voice.Voices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The living ninja in the Dojo. */
@Composable
fun DojoStage(isSick: Boolean, isAway: Boolean, hasSash: Boolean) {
    val context = LocalContext.current
    val kennel = remember { Kennel(context) }
    val isCaged by kennel.changes.collectAsState(kennel.isCaged)
    val frame = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .height(360.dp)
            .clip(frame)
            .background(Brush.radialGradient(listOf(Color(0xFF2B343B), Color(0xFF13181B))))
            .border(if (isSick) 4.dp else 1.2.dp, if (isSick) WarningOrange else SteelEdge, frame)
            .then(if (isSick) Modifier else Modifier.redLight())
            .barred(isCaged)
            .testTag("dojo_stage"),
        Alignment.Center,
    ) {
        if (isAway) {
            Heading("BOUNDS", color = Coral)
        } else {
            NinjaView(Shot.Bust, Modifier.fillMaxSize().padding(top = 10.dp), mood = if (isSick) Mood.Kind else if (isCaged) Mood.Sly else Mood.Calm, hasSash = hasSash)
        }
    }
}

/** Who he is: the one with the wild hair, or the one in the hood. */
@Composable
fun StyleChoice() {
    val context = LocalContext.current
    val saved = remember { NinjaStyle.saved(context) }
    val style by saved.changes.collectAsState(saved.value)
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
        for (each in NinjaStyle.entries) {
            val isChosen = each == style
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(isChosen, role = Role.RadioButton) { saved.value = each }
                    .testTag("style_${each.name}")
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(painterResource(each.portrait), null, Modifier.fillMaxWidth().widthIn(max = 150.dp).aspectRatio(1f).alpha(if (isChosen) 1f else 0.45f))
                Gap(8.dp)
                Label(each.label, Modifier.shrinkToFit(), color = if (isChosen) Jade else Mist)
            }
        }
    }
    Gap(6.dp)
    Note(style.about)
}

/** Clips that the user has made, for example with Google Flow. They play while he roams. */
@Composable
fun ClipsCard() {
    val context = LocalContext.current
    val clips = remember { ActionClips(context) }
    val all by produceState(emptyList<ActionClip>()) { clips.changes.collect { value = withContext(Dispatchers.IO) { clips.all() } } }
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let { scope.launch { problem = clips.add(it) } } }
    ForgedCard {
        Heading("HIS OWN MOVES")
        Gap(8.dp)
        Body("Drop in short clips, and he plays them while he roams over your screen. A film should stand on plain green: I take the green out. A moving webp or gif can be see-through already.")
        problem?.let {
            Gap(8.dp)
            Note(it, Modifier.testTag("clip_problem"), color = WarningOrange)
        }
        for (clip in all) {
            Gap(10.dp)
            CardDivider()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("clip_${clip.name}"), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Body(clip.name, Modifier.weight(1f))
                ForgedButton(if (sure == clip.file.name) "REALLY?" else "REMOVE", RedGlassForge, { if (sure == clip.file.name) scope.launch { clips.remove(clip) } else sure = clip.file.name }, Modifier.testTag("clip_remove"))
            }
        }
        Gap(14.dp)
        ForgedButton("ADD A CLIP", GreenGlassForge, { problem = null; picker.launch(arrayOf("video/*", "image/webp", "image/gif")) }, Modifier.fillMaxWidth().testTag("clip_add"))
        Gap(8.dp)
        Note("Clips stay on this phone and play without sound.")
    }
}

/** A thin red light along the top and down both sides of the picture. */
private fun Modifier.redLight() = drawWithContent {
    drawContent()
    val line = 3.dp.toPx()
    val red = Color(0xFFF4544F)
    drawRect(Brush.horizontalGradient(listOf(red.copy(alpha = 0f), red, red.copy(alpha = 0f))), size = Size(size.width, line))
    val down = Brush.verticalGradient(0f to red.copy(alpha = 0f), 0.25f to red, 1f to red.copy(alpha = 0f))
    drawRect(down, size = Size(line, size.height))
    drawRect(down, Offset(size.width - line, 0f), Size(line, size.height))
}

/** Puts the glowing bars in front. */
private fun Modifier.barred(isBarred: Boolean) = if (!isBarred) this else drawWithContent {
    drawContent()
    drawIntoCanvas { CageView.draw(it.nativeCanvas, Paint(Paint.ANTI_ALIAS_FLAG), size.width, size.height, density, 1f) }
}

/** The color of his eyes and of his voice. Each tap shows the next one. */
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
            ForgedButton(who.title.uppercase(), NeonForge, { summon.call(who) }, Modifier.weight(1f).testTag("summon_${who.name}"), enabled = !isCaged)
        }
    }
    Gap(14.dp)
    ForgedButton(
        if (isCaged) "LET HIM OUT OF CAGE 13" else "PUT HIM IN HIS CAGE",
        if (isCaged) GreenPlateForge else HazardForge,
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
                "Google reads with your Gemini key, so the words go to Google. Free on Google's free plan. With billing switched on, ten seconds cost about half a cent. Without a key or a network, the phone's voice takes over. " +
                    "Your messages and the jokes of the floating ninja are always read by the phone itself."
            },
        )
        if (now == VoiceSource.Gemini) for (talker in Talker.entries) VoiceRow(talker)
        Gap(14.dp)
        SavedSwitchRow(remember { Reader.byItself(context) }, "Read by itself", "Highlight words in any app and pick Omni Ninja in the little menu: with this on, he starts to read right away.", "switch_read_by_itself")
        Gap(14.dp)
        ForgedButton("HEAR HIM", GreenGlassForge, { scope.launch { Voices.of(context).run { if (now == VoiceSource.Phone) say(Quip.entries.random()) else say("Omni Ninja, reporting for paperwork.") } } }, Modifier.fillMaxWidth().testTag("voice_try"))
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
