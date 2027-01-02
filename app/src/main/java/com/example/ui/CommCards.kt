package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ime.Comm
import com.example.ime.KeyboardSettings
import com.example.ime.LetterColor
import com.example.ime.QuickAnswers
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/** The buttons for texts, calls and mail: which ones are there, and what they look like. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommsCard(settings: KeyboardSettings, change: ((KeyboardSettings) -> KeyboardSettings) -> Unit) {
    ForgedCard {
        Heading("TEXTS, CALLS AND MAIL")
        Gap(8.dp)
        Body("Three buttons on top of the board, with a bright red number when something waits. Tap one to read and answer, swipe a message away to clear it, or snooze them all for an hour.")
        Gap(14.dp)
        for (comm in Comm.entries) {
            val isThere = comm in settings.comms
            Setting(comm.label, comm.about, isThere) { change { it.copy(comms = if (isThere) it.comms - comm else it.comms + comm) } }
            if (!isThere) continue
            val chosen = settings.commColors[comm] ?: LetterColor.OfTheme
            Note("Color: ${chosen.label}")
            FlowRow(Modifier.selectableGroup().testTag("colors_${comm.name}")) {
                for (color in LetterColor.entries) {
                    Swatch(color, settings.theme, chosen == color, "${color.label}: ${comm.label}") {
                        change { it.copy(commColors = if (color == LetterColor.OfTheme) it.commColors - comm else it.commColors + (comm to color)) }
                    }
                }
            }
            if (chosen.color != null && settings.colorOf(comm) != chosen.color) {
                Note("Nobody could see this color on this theme, so the button keeps the theme's own.", color = WarningOrange)
            }
            Gap(12.dp)
        }
        CardDivider()
        Gap(14.dp)
        Label("All three: ${settings.commSolidity}% solid")
        SteelSlider(
            settings.commSolidity,
            KeyboardSettings.COMM_SOLIDITIES,
            step = 10,
            { solidity -> change { it.copy(commSolidity = solidity) } },
            Modifier.semantics { contentDescription = "How solid the three buttons are" }.testTag("slider_comms"),
        )
        Gap(8.dp)
        Note("The red numbers stay bright, whatever you choose. The buttons stand in the live bar, so they go away with it.")
    }
}

/** The two answers that are always ready. */
@Composable
internal fun QuickAnswersCard() {
    val context = LocalContext.current
    val saved = remember { QuickAnswers(context) }
    var answers by remember { mutableStateOf<List<String>?>(null) }
    val edits = remember { Channel<List<String>>(Channel.CONFLATED) }
    var isSaved by remember { mutableStateOf(true) }

    // After the start, only Code Red changes them from outside.
    LaunchedEffect(Unit) { saved.saved.collect { if (answers == null || it == null) answers = it ?: QuickAnswers.FIRST } }
    // Goes on after the page has closed, until the last edit is saved.
    LaunchedEffect(Unit) { withContext(NonCancellable) { for (edit in edits) isSaved = saved.save(edit) } }
    DisposableEffect(Unit) { onDispose { edits.close() } }

    ForgedCard {
        Heading("QUICK ANSWERS")
        Gap(8.dp)
        Body("Two short answers that wait above the keys when you reply to a text. Hold the button for texts, and the first one is already written. You only tap SEND.")
        val shown = answers ?: return@ForgedCard
        shown.forEachIndexed { i, answer ->
            Gap(10.dp)
            ForgedTextField(
                answer,
                { new ->
                    val edited = shown.toMutableList().apply { set(i, new) }
                    answers = edited
                    edits.trySend(edited)
                },
                "Answer ${i + 1}",
                Modifier.fillMaxWidth().testTag("quick_answer_$i"),
            )
        }
        if (!isSaved) Note("This phone could not save your answers.", Modifier.padding(top = 10.dp), color = WarningOrange)
        Gap(12.dp)
        Note("Encrypted on this phone. Nothing is ever sent by itself.")
    }
}
