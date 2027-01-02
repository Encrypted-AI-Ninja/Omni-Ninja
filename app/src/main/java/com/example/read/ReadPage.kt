package com.example.read

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.avatar.MaskLight
import com.example.data.Brain
import com.example.ime.SpinningStar
import com.example.read.Reader.State
import com.example.ui.Body
import com.example.ui.CarbonGoldForge
import com.example.ui.CarbonRedForge
import com.example.ui.CardDivider
import com.example.ui.Choice
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.GoldPlateForge
import com.example.ui.Heading
import com.example.ui.IconTile
import com.example.ui.Label
import com.example.ui.Look
import com.example.ui.Note
import com.example.ui.RedPlateForge
import com.example.ui.SavedSwitchRow
import com.example.ui.SmallSteelForge
import com.example.ui.SunkenBox
import com.example.ui.TextAction
import com.example.ui.Wear
import com.example.ui.ignoresCoveredTaps
import com.example.ui.theme.Gold
import com.example.ui.theme.Snow
import com.example.ui.theme.SteelPit
import com.example.ui.theme.WarningOrange
import com.example.voice.Line
import com.example.voice.VoiceSource
import com.example.voice.Voices

/**
 * The window over the other app: a card at the lower edge, where the thumb is. The button that reads and stops always stays in its place.
 *
 * @param onReplace gets the text that goes back to the other app
 * @param onOpenApp true as its value leads to the keys
 */
@Composable
internal fun ReadPage(reader: Reader, onClose: () -> Unit, onReplace: (String) -> Unit, onOpenApp: (Boolean) -> Unit) {
    val isBusy = reader.reads != null || reader.state is State.Thinking
    val view = LocalView.current
    DisposableEffect(isBusy) {
        // If the screen went off, the voice would go with it.
        view.keepScreenOn = isBusy
        onDispose { view.keepScreenOn = false }
    }

    Wear(Look.Star) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).safeDrawingPadding().padding(8.dp), Alignment.BottomCenter) {
            // The page behind stays in sight, unless there is hardly any room as it is.
            val room = if (maxHeight < 560.dp * LocalDensity.current.fontScale) maxHeight else maxHeight * 0.8f
            ForgedCard(Modifier.widthIn(max = 640.dp).heightIn(max = room).ignoresCoveredTaps().testTag("read_card"), padding = PaddingValues(16.dp, 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Heading("READ & ANALYZE", Modifier.weight(1f))
                    IconTile(rememberVectorPainter(Icons.Filled.Close), "Close", onClose, Modifier.testTag("read_close"), Snow)
                }
                Gap(8.dp)
                if (reader.picked.words.isEmpty()) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Body(Reader.NO_WORDS, Modifier.testTag("read_nothing"))
                        Gap(14.dp)
                        ForgedButton("CLOSE", CarbonGoldForge, onClose, Modifier.fillMaxWidth())
                    }
                    return@ForgedCard
                }
                val middle = Modifier.weight(1f, fill = false).fillMaxWidth()
                when (val state = reader.state) {
                    State.Waiting -> Start(reader, room * 0.45f, onOpenApp, middle)
                    is State.Thinking -> Thinking(state.who, reader::back, middle)
                    is State.Answer -> Answer(reader, state, room * 0.5f, onReplace, middle)
                    is State.Problem -> Problem(state.message, reader, onOpenApp, middle)
                }
                Gap(10.dp)
                reader.notice?.let {
                    Note(it, Modifier.testTag("read_notice").semantics { liveRegion = LiveRegionMode.Polite }, WarningOrange)
                    Gap(8.dp)
                }
                val isReading = reader.reads != null
                ForgedButton(if (isReading) "STOP" else "READ ALOUD", if (isReading) RedPlateForge else GoldPlateForge, reader::readAloud, Modifier.fillMaxWidth().testTag("read_aloud"))
            }
        }
    }
}

/** What was picked, and what can be done with it. */
@Composable
private fun Start(reader: Reader, paneHeight: Dp, onOpenApp: (Boolean) -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        PickedText(reader.picked.words, paneHeight)
        if (reader.picked.isOnlyAddress || reader.picked.isCutOff) {
            Gap(10.dp)
            Note(if (reader.picked.isCutOff) Reader.CUT_OFF else Reader.ONLY_ADDRESS, Modifier.testTag("read_about_text"), WarningOrange)
        }
        Gap(14.dp)
        reader.advice?.let { advice ->
            Note(advice.words, Modifier.testTag("read_advice").semantics { liveRegion = LiveRegionMode.Polite }, WarningOrange)
            Gap(10.dp)
            ForgedButton(if (advice.needsKey) "ADD A KEY" else "OPEN OMNI NINJA", CarbonGoldForge, { onOpenApp(advice.needsKey) }, Modifier.fillMaxWidth().testTag("read_open_app"))
            Gap(14.dp)
        }
        val canAsk = reader.advice?.needsKey != true
        for (task in Task.entries) {
            ForgedButton(task.label, CarbonGoldForge, { reader.ask(task) }, Modifier.fillMaxWidth().testTag("read_${task.name}"), enabled = canAsk)
            Gap(8.dp)
        }
        if (reader.choices.isNotEmpty()) {
            Gap(6.dp)
            Brains(reader)
        }
        Gap(14.dp)
        CardDivider()
        Gap(14.dp)
        val context = LocalContext.current
        val goesOut = remember { Voices.source(context).value == VoiceSource.Gemini }
        SavedSwitchRow(
            remember { Reader.byItself(context) },
            "Read by itself",
            "Starts to read as soon as this window opens, and when an answer is there." + if (goesOut) " You have picked Google's voice, so the words go to Google for it." else "",
            "switch_read_by_itself",
        )
    }
}

/** Folded up at first. A long text is a list of pieces, because a single one of that length would be too tall for Android. */
@Composable
private fun PickedText(words: String, paneHeight: Dp) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    // With large letters there is less room for it above the buttons.
    val preview = (PREVIEW / LocalDensity.current.fontScale.coerceAtLeast(1f)).toInt()
    val isLong = words.length > preview
    SunkenBox {
        Note("You picked %,d %s".format(words.length, if (words.length == 1) "letter" else "letters"))
        Gap(4.dp)
        if (isOpen && isLong) {
            TextPane(words, Modifier.heightIn(max = paneHeight).testTag("read_picked"))
        } else {
            Body(if (isLong) words.take(preview).replace(SPACES, " ").trim() + "…" else words, Modifier.testTag("read_picked"))
        }
        if (isLong) TextAction(if (isOpen) "SHOW LESS" else "SHOW ALL OF IT", { isOpen = !isOpen }, Modifier.align(Alignment.End).testTag("read_open"))
    }
}

/** Who answers: one brain, or whoever the team sends. */
@Composable
private fun Brains(reader: Reader) {
    Label("WHO ANSWERS")
    Gap(8.dp)
    BoxWithConstraints {
        val columns = (maxWidth / (112.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 5)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (row in (listOf<Brain?>(null) + reader.choices).chunked(columns)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for (brain in row) {
                        Choice(brain?.agent?.uppercase() ?: "AUTO", reader.chosen == brain, { reader.choose(brain) }, Modifier.weight(1f).testTag("read_brain_${brain?.name ?: "auto"}"))
                    }
                    // Keeps the last row in line with the ones above.
                    repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    Gap(8.dp)
    Note(
        when {
            reader.chosen != null -> "${reader.chosen?.agent} is ${reader.chosen?.maker}. The text goes there when you tap."
            reader.isPhoneInCharge -> "The phone's own AI answers. The text does not leave the phone."
            else -> "The team decides who answers. The text goes there when you tap."
        },
    )
}

@Composable
private fun Thinking(who: String?, onCancel: () -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        SpinningStar(R.drawable.star_six, null, Modifier.padding(top = 10.dp).size(72.dp))
        Gap(12.dp)
        Body("${who ?: "The AI"} is thinking.", Modifier.fillMaxWidth().testTag("read_thinking").semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center)
        Gap(14.dp)
        ForgedButton("CANCEL", CarbonRedForge, onCancel, Modifier.fillMaxWidth().testTag("read_cancel"))
    }
}

@Composable
private fun Problem(message: String, reader: Reader, onOpenApp: (Boolean) -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        Body(message, Modifier.testTag("read_problem").semantics { liveRegion = LiveRegionMode.Polite }, WarningOrange)
        ForgedButton("TRY AGAIN", CarbonGoldForge, reader::askAgain, Modifier.fillMaxWidth().testTag("read_again"))
        ForgedButton("OPEN OMNI NINJA", CarbonGoldForge, { onOpenApp(false) }, Modifier.fillMaxWidth())
        ForgedButton("BACK", SmallSteelForge, reader::back, Modifier.fillMaxWidth().testTag("read_back"))
    }
}

@Composable
private fun Answer(reader: Reader, answer: State.Answer, paneHeight: Dp, onReplace: (String) -> Unit, modifier: Modifier) {
    val clipboard = LocalClipboardManager.current
    var isCopied by remember(answer) { mutableStateOf(false) }
    var isSure by remember(answer) { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        val title = if (answer.opinions > 1) "${ORDINALS[(answer.opinions - 2).coerceAtMost(2)]} OPINION" else answer.task.title
        Label("$title FROM ${answer.who.uppercase()}", Modifier.testTag("read_title").semantics { liveRegion = LiveRegionMode.Polite }, Gold)
        SunkenBox {
            val pane = Modifier.heightIn(max = paneHeight).testTag("read_answer")
            if (answer.lines == null) TextPane(answer.words, pane) else Conversation(answer.lines, reader.line, pane)
        }
        ForgedButton(if (isCopied) "COPIED" else "COPY", CarbonGoldForge, { clipboard.setText(AnnotatedString(answer.words)); isCopied = true }, Modifier.fillMaxWidth().testTag("read_copy"))
        // A conversation takes nobody's place.
        if (reader.picked.mayReplace && answer.lines == null) {
            ForgedButton(
                if (isSure) "TAP AGAIN: YOUR TEXT GOES" else "REPLACE THE TEXT",
                if (isSure) CarbonRedForge else CarbonGoldForge,
                {
                    if (isSure) {
                        // The only way back.
                        clipboard.setText(AnnotatedString(reader.picked.words))
                        onReplace(reader.picked.inPlace(answer.words))
                    } else {
                        isSure = true
                    }
                },
                Modifier.fillMaxWidth().testTag("read_replace"),
            )
            if (isSure) Note("This takes the place of what you wrote. Your own text goes to the clipboard.", color = WarningOrange)
        }
        answer.checker?.let {
            ForgedButton("ANOTHER OPINION FROM ${it.agent.uppercase()}", CarbonGoldForge, reader::askForOpinion, Modifier.fillMaxWidth().testTag("read_opinion"), wraps = true)
        }
        ForgedButton("ASK SOMETHING ELSE", SmallSteelForge, reader::back, Modifier.fillMaxWidth().testTag("read_back"))
    }
}

/** A text of any length. Only what is in sight is drawn. */
@Composable
internal fun TextPane(words: String, modifier: Modifier) {
    val pieces = remember(words) { pieces(words) }
    LazyColumn(modifier.fillMaxWidth()) { items(pieces) { Body(it, Modifier.fillMaxWidth()) } }
}

/** Who says what. The line that is spoken lights up, and stays in sight. */
@Composable
private fun Conversation(lines: List<Line>, now: Int?, modifier: Modifier, list: LazyListState = rememberLazyListState()) {
    LaunchedEffect(now) { if (now != null) list.animateScrollToItem(now) }
    LazyColumn(modifier.fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(lines) { i, line ->
            val color = Color(MaskLight.Auto.or(line.by.light))
            val shape = RoundedCornerShape(6.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { selected = i == now }
                    .testTag("read_line_$i")
                    .background(if (i == now) color.copy(alpha = 0.16f) else SteelPit, shape)
                    .border(1.dp, if (i == now) color else Color.Transparent, shape)
                    .padding(8.dp),
            ) {
                Note(line.by.title.uppercase(), color = color)
                Body(line.words)
            }
        }
    }
}

/** The lines of a text. Very long ones are cut between two words. */
internal fun pieces(text: String): List<String> = text.lines().flatMap { line ->
    generateSequence(line to "") { (rest, _) ->
        if (rest.isEmpty()) return@generateSequence null
        val at = if (rest.length <= LONGEST) rest.length else rest.lastIndexOf(' ', LONGEST).takeIf { it > 0 } ?: LONGEST
        rest.drop(at).trimStart() to rest.take(at)
    }.drop(1).map { it.second }.toList().ifEmpty { listOf("") }
}

private val ORDINALS = listOf("SECOND", "THIRD", "FOURTH")
private val SPACES = Regex("\\s+")

/** In letters. */
private const val PREVIEW = 180
private const val LONGEST = 2_000
