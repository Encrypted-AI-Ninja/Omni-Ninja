package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.grab.Catch
import com.example.grab.Catches
import com.example.ui.theme.WarningOrange
import com.example.voice.Memo
import com.example.voice.Memos
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What was recorded with the red button on the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemosCard() {
    val context = LocalContext.current
    val memos = remember { Memos(context) }
    val all by memos.all.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var sure by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    // Code Red takes the memo, and with it the button that stops it.
    LaunchedEffect(all) { if (playing != null && all.none { it.id == playing }) job?.cancel() }

    fun trying(work: suspend () -> Unit) = scope.launch {
        problem = null
        try {
            work()
        } catch (_: IOException) {
            problem = "This memo can't be read any more."
        }
    }

    ForgedCard {
        Heading("VOICE MEMOS")
        Gap(8.dp)
        Body("Recorded with the red button on the Ninja Seek keyboard, uncompressed and encrypted on this phone. The screen stays on while you record. Closing the keyboard ends the memo.")
        problem?.let {
            Gap(8.dp)
            Note(it, color = WarningOrange)
        }
        if (all.isEmpty()) {
            Gap(10.dp)
            Note("Nothing recorded yet.")
        }
        for (memo in all) {
            Gap(10.dp)
            CardDivider()
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("memo_${memo.id}")) {
                Label(memo.name)
                Note("${memo.length / 60_000} min ${memo.length / 1_000 % 60} sec")
                Gap(8.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isPlaying = playing == memo.id
                    ForgedButton(if (isPlaying) "STOP" else "PLAY", CarbonGoldForge, {
                        job?.cancel()
                        playing = null
                        if (!isPlaying) {
                            playing = memo.id
                            job = trying { try { memos.play(memo) } finally { if (playing == memo.id) playing = null } }
                        }
                    }, Modifier.testTag("memo_play"))
                    ForgedButton("SHARE", SmallSteelForge, { trying { share(context, memos, memo) } }, Modifier.testTag("memo_share"))
                    ForgedButton(if (sure == memo.id) "TAP AGAIN TO DELETE" else "DELETE", CarbonRedForge, {
                        if (sure == memo.id) {
                            if (isPlaying) job?.cancel()
                            scope.launch { memos.delete(memo) }
                        } else {
                            sure = memo.id
                        }
                    }, Modifier.testTag("memo_delete"))
                }
            }
        }
        if (all.isNotEmpty()) {
            Gap(10.dp)
            Note("SHARE makes an ordinary sound file that is not encrypted any more.")
        }
    }
}

private suspend fun share(context: Context, memos: Memos, memo: Memo) {
    val catches = Catches(context)
    val file = withContext(Dispatchers.IO) { catches.place("Voice memo ${memo.name}.wav").also { file -> file.outputStream().buffered().use { memos.export(memo, it) } } }
    Catches.share(context, listOf(Catch(file, catches.uriOf(file), "audio/wav")))
}
