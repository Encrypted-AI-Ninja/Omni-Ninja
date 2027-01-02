package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ears.Spotter
import com.example.ui.theme.Jade
import com.example.ui.theme.WarningOrange
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import com.example.voice.OwnTake
import com.example.voice.OwnTakes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The switch for strangers and spam. */
@Composable
internal fun SpotterCard() {
    val context = LocalContext.current
    ForgedCard {
        Heading("STRANGERS AND SPAM")
        Gap(14.dp)
        SavedSwitchRow(
            remember { Spotter.switch(context) },
            "Spot them",
            "Marks texts from numbers that are not in your contacts, and what looks like spam. When your phone marks a call as spam, two buttons above the keys turn it down or take it.",
            "switch_spotter",
        )
        Gap(12.dp)
        Note("It only sees what your notifications show, so it works once you have allowed the messages above the keys. It is a guess: a stranger with a link who is in a hurry. Nothing is blocked or deleted, nobody is looked up, and no call is turned down by itself.")
    }
}

/** Which recording plays at which moment. */
@Composable
internal fun CypherLinesCard() {
    val context = LocalContext.current
    val own = remember { OwnTakes(context) }
    val takes by produceState(emptyList<OwnTake>()) { own.changes.collect { value = withContext(Dispatchers.IO) { own.all() } } }
    val scope = rememberCoroutineScope()
    var news by remember { mutableStateOf<Pair<CypherLine, String>?>(null) }
    // Android may close this page while its file picker is open.
    var asked by rememberSaveable { mutableStateOf<CypherLine?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        val line = asked
        if (file != null && line != null) scope.launch { news = own.add(line, file)?.let { line to it } }
    }

    ForgedCard {
        Heading("CYPHER'S LINES")
        Gap(8.dp)
        Body("You decide what plays when. Pick a short sound file for a moment, and it takes the place of the one in the app. Pick several, and chance decides each time.")
        for (line in CypherLine.entries) {
            val mine = takes.filter { it.line == line }
            Gap(14.dp)
            CardDivider()
            Gap(12.dp)
            Column(Modifier.testTag("line_${line.name}")) {
                Label(line.title)
                Gap(3.dp)
                Note(line.moment)
                Gap(5.dp)
                when {
                    mine.isNotEmpty() -> Note("Plays: ${mine.joinToString { it.name }}", color = Jade)
                    line.sound != null -> Note("Plays: the one in the app")
                    else -> Note("No sound yet, so he stays silent.", color = WarningOrange)
                }
                news?.takeIf { it.first == line }?.let { Note(it.second, Modifier.padding(top = 5.dp).testTag("line_news"), color = WarningOrange) }
                Gap(9.dp)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    ForgedButton("PICK A FILE", GreenGlassForge, { asked = line; news = null; picker.launch(arrayOf("audio/*")) }, Modifier.weight(1.3f).testTag("line_pick_${line.name}"))
                    ForgedButton("HEAR IT", SmallSteelForge, { if (CypherLines.of(context).tryOut(line) == 0L) news = line to SILENT }, Modifier.weight(1f).testTag("line_try_${line.name}"), enabled = mine.isNotEmpty() || line.sound != null)
                }
                if (mine.isNotEmpty()) {
                    Gap(6.dp)
                    ForgedButton(if (line.sound == null) "TAKE IT OUT" else "AS IT WAS", RedGlassForge, { news = null; scope.launch { own.clear(line) } }, Modifier.fillMaxWidth().testTag("line_clear_${line.name}"))
                }
            }
        }
        Gap(14.dp)
        Note("Up to five seconds each. They are copied into the app and stay on this phone. Code Red takes them, too.")
    }
}

private const val SILENT = "Nothing to hear: the phone is silent, the ninja is muted, or Cypher's voice is switched off."
