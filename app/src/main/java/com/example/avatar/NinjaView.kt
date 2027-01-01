package com.example.avatar

import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.R
import com.example.voice.Speaker

/** The ninja in 3D. Until he is there, and on phones that can't show him, a painted one stands in. */
@Composable
fun NinjaView(
    shot: Shot,
    move: Move,
    modifier: Modifier = Modifier,
    mood: Mood = Mood.Calm,
    light: MaskLight = MaskLight.Green,
    turn: Float = 0f,
    @DrawableRes standIn: Int = R.drawable.ninja_floating,
) {
    val context = LocalContext.current
    val speaker = remember { Speaker.of(context) }
    val scene = remember { SceneNotes(speaker) }
    scene.shot = shot
    val saved = remember { MaskLight.saved(context) }
    val chosen by saved.changes.collectAsState(saved.value)
    scene.light = chosen.or(light)
    scene.turn = turn
    val isPossible = remember { Stage.isPossible(context) }
    var state by remember { mutableStateOf(if (isPossible) Stage.State.Loading else Stage.State.Broken) }
    val stage = remember { if (isPossible) Stage(context, scene) { state = it } else null }
    DisposableEffect(stage) { onDispose { stage?.release() } }
    LifecycleStartEffect(stage) {
        stage?.setRunning(true)
        onStopOrDispose { stage?.setRunning(false) }
    }
    LaunchedEffect(stage, state, move) { stage?.play(move) }
    LaunchedEffect(stage, state, mood) { stage?.feel(mood) }

    Box(modifier.semantics { contentDescription = "Omni Ninja" }, Alignment.Center) {
        if (stage != null && state != Stage.State.Broken) AndroidView({ TextureView(it).also(stage::attachTo) }, Modifier.fillMaxSize())
        if (state != Stage.State.Ready) Image(painterResource(standIn), null, Modifier.fillMaxSize())
    }
}

private class SceneNotes(private val speaker: Speaker) : Direction {
    @Volatile override var shot = Shot.Half
    @Volatile override var light = 0
    @Volatile override var turn = 0f

    override fun mouth() = speaker.mouth()
}
