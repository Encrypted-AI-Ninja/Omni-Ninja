package com.example.ui

import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.R
import com.example.data.SavedSwitch
import com.example.ui.theme.Coral
import com.example.ui.theme.Night
import com.example.ui.theme.Snow
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.WarningOrange

/** After a jump the player may report a place just before the scene. */
private const val LEEWAY = 80

private val SPEEDS = listOf(1f, 0.5f, 2f)

@Composable
fun CinematicSequenceOverlay(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val reel = remember { Reel(context) }
    val films by reel.changes.collectAsState(reel.clips)
    val isWanted = rememberSaveable { mutableStateOf(true) }
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val number = chosen.coerceIn(films.indices)
    // Each film keeps its own place. That of the one that is running survives a turn of the phone.
    val position = rememberSaveable(number) { mutableIntStateOf(0) }
    val film = films[number]
    fun show(next: Int) {
        chosen = next
        isWanted.value = true
    }
    val clip = remember(film.source) {
        ClipPlayer(context, film.source, position, isWanted, hasSound = !SavedSwitch.ninjaMuted(context).isOn) { if (number < films.lastIndex) show(number + 1) }
    }
    DisposableEffect(clip) { onDispose(clip::release) }
    LifecycleStartEffect(clip) {
        clip.isOnScreen = true
        onStopOrDispose { clip.isOnScreen = false }
    }
    LaunchedEffect(clip) { clip.follow() }
    BackHandler(onBack = onDismiss)

    val scene = film.scenes.indexOfLast { it.start <= clip.position + LEEWAY }.coerceAtLeast(0)
    val controls: @Composable (columns: Int, gap: Dp) -> Unit = { columns, gap ->
        Controls(clip, film.scenes, scene, columns, gap) { if (scene < film.scenes.lastIndex) clip.jumpTo(film.scenes[scene + 1].start) else if (films.size == 1) clip.jumpTo(0) else show((number + 1) % films.size) }
        Films(reel, films, number, ::show)
    }

    Wear(Look.Star) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Night)
                .pointerInput(Unit) {} // Keeps taps from reaching the screen behind
                .testTag("cinematic_overlay_container")
                .safeDrawingPadding()
                .padding(12.dp)
        ) {
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { key(film.source) { Picture(clip) } }
                    Column(Modifier.width(212.dp)) {
                        ClipButtons(clip, onDismiss, Modifier.align(Alignment.End))
                        Column(Modifier.verticalScroll(rememberScrollState())) { controls(1, 10.dp) }
                    }
                }
            } else {
                Art(R.drawable.star_six, AbsoluteAlignment.BottomRight, 190.dp, alpha = 0.16f, x = 50.dp, y = 45.dp)
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(painterResource(R.drawable.ic_clapper), contentDescription = null, tint = Coral, modifier = Modifier.size(20.dp))
                        Box(Modifier.weight(1f)) { Heading("CUTSCENE", Modifier.shrinkToFit()) }
                        ClipButtons(clip, onDismiss)
                    }
                    Gap(8.dp)
                    key(film.source) { Picture(clip) }
                    Column(Modifier.verticalScroll(rememberScrollState())) { controls(2, 16.dp) }
                }
            }
        }
    }
}

@Composable
private fun Picture(clip: ClipPlayer) {
    val frame = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .aspectRatio(16f / 9f)
            .clip(frame)
            .background(Color.Black)
            .border(1.2.dp, SteelEdge, frame)
            .clickable(onClickLabel = if (clip.isWanted) "pause" else "play", onClick = clip::toggle)
            .semantics { contentDescription = "Cutscene" }
            .testTag("cutscene_clip"),
        Alignment.Center,
    ) {
        if (clip.isBroken) {
            Body("This phone can't play the clip.", Modifier.padding(16.dp), textAlign = TextAlign.Center)
            return@Box
        }
        AndroidView({ TextureView(it).apply { surfaceTextureListener = clip } }, Modifier.fillMaxSize())
        if (!clip.isWanted) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Snow.copy(alpha = 0.85f), modifier = Modifier.size(72.dp))
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.5f))) {
            Box(Modifier.fillMaxWidth((clip.position / clip.length).coerceIn(0f, 1f)).fillMaxHeight().background(Coral))
        }
    }
}

@Composable
private fun ClipButtons(clip: ClipPlayer, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier) {
        if (clip.hasSound) {
            ClipButton(Icons.AutoMirrored.Filled.VolumeUp, "Sound off", clip::toggleSound)
        } else {
            ClipButton(Icons.AutoMirrored.Filled.VolumeOff, "Sound on", clip::toggleSound)
        }
        if (clip.isWanted) {
            ClipButton(Icons.Filled.Pause, "Pause", clip::pause, Modifier.testTag("btn_cinematic_play_pause"))
        } else {
            ClipButton(Icons.Filled.PlayArrow, "Play", clip::play, Modifier.testTag("btn_cinematic_play_pause"))
        }
        ClipButton(Icons.Filled.Close, "Close", onClose, Modifier.testTag("btn_close_cinematic"))
    }
}

@Composable
private fun ClipButton(icon: ImageVector, name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier) { Icon(icon, name, tint = Snow) }
}

/** What happens in the scene, and the buttons for the scenes and the speed. */
@Composable
private fun Controls(clip: ClipPlayer, scenes: List<Scene>, scene: Int, columns: Int, gap: Dp, onNext: () -> Unit) {
    Gap(gap)
    SunkenBox(Modifier.heightIn(min = 102.dp)) {
        Heading("SCENE ${scene + 1}: ${scenes[scene].title}")
        Gap(6.dp)
        Body(scenes[scene].story)
    }
    Gap(gap)
    scenes.indices.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (each in row) {
                ForgedButton(
                    "${each + 1}: ${scenes[each].button}",
                    if (each == scene) HotChromeForge else SmallChromeForge,
                    { clip.jumpTo(scenes[each].start) },
                    Modifier.weight(1f).semantics { selected = each == scene },
                )
            }
        }
    }
    Gap(gap)
    listOf<@Composable (Modifier) -> Unit>(
        { ForgedButton("${clip.speed}x SPEED", SmallSteelForge, { clip.changeSpeed(SPEEDS[(SPEEDS.indexOf(clip.speed) + 1) % SPEEDS.size]) }, it) },
        { ForgedButton("NEXT SCENE", SmallSteelForge, onNext, it) },
    ).chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { it(Modifier.weight(1f)) } }
    }
}

/** The list of films, which the user can add to. */
@Composable
private fun Films(reel: Reel, films: List<Clip>, number: Int, onShow: (Int) -> Unit) {
    var problem by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { film ->
        if (film != null) problem = if (reel.add(film)) null else "The phone won't let me keep that one. Pick it from Downloads or Gallery files."
    }
    Gap(14.dp)
    Heading("THE REEL")
    Gap(8.dp)
    films.forEachIndexed { i, film ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ForgedButton(
                "CLIP ${i + 1}: ${film.title}",
                if (i == number) HotChromeForge else SmallChromeForge,
                { onShow(i) },
                Modifier.weight(1f).testTag("film_$i").semantics { selected = i == number },
            )
            if (film.isOwn) ForgedButton("TAKE OUT", SmallSteelForge, { reel.remove(film) }, Modifier.testTag("film_out_$i"))
        }
    }
    ForgedButton("ADD A CLIP OF YOUR OWN", SmallSteelForge, { picker.launch(arrayOf("video/*")) }, Modifier.fillMaxWidth().testTag("film_add"))
    problem?.let { Body(it, color = WarningOrange) }
}
