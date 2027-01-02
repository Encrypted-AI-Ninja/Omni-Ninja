package com.example.claims

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.Brain
import com.example.setDarkContent
import com.example.ui.Body
import com.example.ui.CardDivider
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.GreenChromeForge
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SmallChromeForge
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** The written texts of calls. */
@Composable
internal fun CallsPage(model: LifeModel, go: (Place) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val calls by model.calls.collectAsState()
    val hasFolder by model.hasFolder.collectAsState()
    val clipboard = LocalClipboardManager.current
    var showsHelp by rememberSaveable { mutableStateOf(false) }
    val open = { id: String -> go(Place(LifePage.Call, id)) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked -> picked?.let { model.addCallFile(it, open) } }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { picked -> picked?.let(model::pickFolder) }
    LifecycleResumeEffect(Unit) {
        model.lookForCalls()
        onPauseOrDispose { }
    }

    LifeFrame("MY CALLS", model.news, onBack) {
        item(key = "tools") {
            ForgedCard {
                Body("Your Pixel can write down a call for you. It calls that Call Notes. Bring such a text in here, and I find the dates, the promises and what you have to do. I never record a call myself.")
                Gap(14.dp)
                WideButton("PASTE THE TEXT", "call_paste", GreenChromeForge) { model.addCall(clipboard.getText()?.text.orEmpty(), then = open) }
                Gap(10.dp)
                WideButton("PICK A TEXT FILE", "call_file") { context.tryOut { file.launch(arrayOf("text/*", "application/octet-stream")) } }
                Gap(10.dp)
                WideButton(if (showsHelp) "CLOSE THE HELP" else "HOW DO I GET THE TEXT?", "call_help", SmallChromeForge) { showsHelp = !showsHelp }
                if (showsHelp) {
                    Gap(12.dp)
                    CallHelp()
                }
            }
        }
        item(key = "folder") {
            ForgedCard {
                Part("A FOLDER FOR CALLS")
                Gap(6.dp)
                Body(if (hasFolder == true) "I look into your folder for new texts each time you open this app. Never while it is closed. I only read there, and I change nothing." else "Do you save your calls as text files? Pick their folder, and I take in new ones each time you open this app.")
                Gap(12.dp)
                if (hasFolder == true) WideButton("FORGET THE FOLDER", "call_folder_forget", SmallChromeForge) { model.folder.forget() } else WideButton("PICK A FOLDER", "call_folder", SmallChromeForge) { context.tryOut { tree.launch(null) } }
            }
        }
        if (calls == null) item(key = "wait") { Note("One moment...") }
        if (calls?.isEmpty() == true) item(key = "empty") { Note("No calls yet.", Modifier.testTag("calls_empty")) }
        items(calls.orEmpty(), key = { it.id }) { call ->
            ForgedCard(Modifier.testTag("call")) {
                Label(call.title)
                Gap(4.dp)
                Note(call.day.long + if (call.findings == null) "" else ", looked through")
                Gap(12.dp)
                WideButton("OPEN IT", "call_open") { open(call.id) }
            }
        }
    }
}

/**
 * What Google's own help page says and what it does not: support.google.com/phoneapp/answer/15257579, read on January 1, 2027. It tells
 * that the texts stay on the phone, where to find them, which Pixels have them, and that they can delete themselves. It names no way
 * to share. Reviews of the app saw buttons to copy or send the summary and to send the recording, and none for the whole text.
 */
@Composable
private fun CallHelp() {
    val steps = listOf(
        "1. Switch on Call Notes in the settings of your Phone app. It needs a Pixel 9 or newer, and not every country has it.",
        "2. After a call, tap it in the Phone app's list of calls. There you find a summary, and the full text behind it.",
        "3. The summary can be copied or sent. Send it to Omni Ninja, or copy it and tap PASTE THE TEXT.",
        "4. If your Phone app lets you send or copy the full text, take that one. There is more in it.",
        "Android has no way for me to fetch the notes myself. And your phone may delete them after a while: look into the settings of Call Notes.",
    )
    for ((i, step) in steps.withIndex()) {
        if (i > 0) Gap(8.dp)
        Note(step)
    }
}

/** A single call, and what an AI has found in it. */
@Composable
internal fun CallPage(model: LifeModel, id: String?, go: (Place) -> Unit, onGone: () -> Unit, onBack: () -> Unit) {
    val calls by model.calls.collectAsState()
    val claims by model.claims.collectAsState()
    val call = calls?.find { it.id == id }
    if (call == null) {
        LifeForm("CALL", model.news, onBack) { Note(if (calls == null) "One moment..." else "This call is gone.") }
        return
    }
    val open = claims.orEmpty().filterNot { it.status.isOver }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    // With a single claim there is nothing to ask.
    val claim = open.find { it.id == (chosen ?: call.claim) } ?: open.singleOrNull()

    LifeForm(call.title, model.news, onBack) {
        LookCard(model, call)
        call.findings?.let { findings ->
            FoundCard(model, call, findings, open, claim, onChoose = { chosen = it.id }) { go(Place(LifePage.NewClaim)) }
        }
        TextCard(call)
        ForgedCard {
            DayOfCall(model, call)
            Gap(16.dp)
            DeleteButton("DELETE THIS CALL", "Delete this text and what I found in it? It stays in your Phone app, if it is still there.", "call_delete") { model.deleteCall(call.id, onGone) }
        }
    }
}

@Composable
private fun LookCard(model: LifeModel, call: CallNote) = ForgedCard {
    val brains by produceState(emptyList<Brain>()) { value = model.readers() }
    var brain by rememberSaveable { mutableStateOf<Brain?>(null) }
    val isReading = model.readingCall == call.id
    Body(if (call.findings == null) "Shall an AI look for dates, promises and things to do?" else "You can let another AI look again.")
    Gap(6.dp)
    Note("The text of the call goes to that AI, in the cloud. With the privacy switch on, claim numbers and addresses are hidden first.")
    if (brains.size > 1) {
        Gap(10.dp)
        Choices(listOf(null) + brains, brain, { it?.agent?.uppercase() ?: "AUTO" }, "call_brain") { brain = it }
    }
    Gap(12.dp)
    WideButton(if (isReading) "READING..." else if (call.findings == null) "FIND WHAT MATTERS" else "LOOK AGAIN", "call_read", GreenChromeForge, enabled = model.readingCall == null) { model.read(call, brain) }
}

@Composable
private fun FoundCard(model: LifeModel, call: CallNote, findings: Findings, claims: List<Claim>, claim: Claim?, onChoose: (Claim) -> Unit, onNewClaim: () -> Unit) = ForgedCard(edge = SuccessGreen) {
    Part("WHAT ${findings.by.uppercase()} FOUND", SuccessGreen)
    Gap(4.dp)
    Note("An AI can be wrong. Compare it with the text before you rely on a date.")
    if (findings.rest.isNotEmpty()) {
        Gap(10.dp)
        Body(findings.rest, Modifier.testTag("findings_rest"))
        return@ForgedCard
    }
    if (findings.who.isNotEmpty()) {
        Gap(10.dp)
        Body("Who: ${findings.who}")
    }
    if (findings.time.isNotEmpty()) {
        Gap(4.dp)
        Body("When: ${findings.time}")
    }
    val hasItems = findings.deadlines.isNotEmpty() || findings.promises.isNotEmpty() || findings.todos.isNotEmpty()
    if (hasItems) {
        Gap(12.dp)
        CardDivider()
        Gap(12.dp)
        when {
            claims.isEmpty() -> {
                Body("Start a claim first. Then a tap puts these into its steps.")
                Gap(10.dp)
                WideButton("START A CLAIM", "call_new_claim", SmallChromeForge, onClick = onNewClaim)
            }
            claims.size == 1 -> Note("A tap puts it into your claim ${claims.single().name}.")
            else -> {
                Body("Which claim is it about?")
                for (one in claims) {
                    Gap(6.dp)
                    LongChoice(one.name, one.id == claim?.id, "call_claim_${claims.indexOf(one)}") { onChoose(one) }
                }
            }
        }
    }
    @Composable
    fun Group(title: String, all: List<Finding>, tag: String, prefix: String = "") {
        if (all.isEmpty()) return
        Gap(14.dp)
        Part(title)
        for ((i, one) in all.withIndex()) {
            Gap(8.dp)
            Body(one.text)
            one.day?.let { Note(it.long, color = WarningOrange) }
            Gap(6.dp)
            if (one.isAdded) Note("It is in your claim.", color = SuccessGreen) else if (claim != null) WideButton("ADD TO THE CLAIM", "add_${tag}_$i", SmallChromeForge) { model.addToClaim(call, one, claim.id, prefix) }
        }
    }
    Group("DEADLINES", findings.deadlines, "deadline")
    Group("THEY PROMISED", findings.promises, "promise", "They promised: ")
    Group("FOR YOU TO DO", findings.todos, "todo")
    if (findings.numbers.isNotEmpty()) {
        Gap(14.dp)
        Part("NUMBERS")
        for (number in findings.numbers) {
            Gap(4.dp)
            Body(number)
        }
    }
}

@Composable
private fun TextCard(call: CallNote) = ForgedCard {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    Part("THE TEXT")
    Gap(8.dp)
    val isLong = call.text.length > SHORT
    Body(if (isLong && !showsAll) call.text.take(SHORT) + "..." else call.text.take(20_000), Modifier.testTag("call_text"))
    if (isLong) {
        Gap(10.dp)
        WideButton(if (showsAll) "SHOW LESS" else "SHOW ALL OF IT", "call_text_all", SmallChromeForge) { showsAll = !showsAll }
    }
    if (showsAll && call.text.length > 20_000) Note("The rest is kept, but it is too long to show here.")
}

private const val SHORT = 600

/** "Friday" in a call means another day if the call was on another one. */
@Composable
private fun DayOfCall(model: LifeModel, call: CallNote) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Body("The call was on ${call.day.long}.")
    Gap(8.dp)
    if (!isOpen) {
        WideButton("IT WAS ANOTHER DAY", "call_day_edit", SmallChromeForge) { isOpen = true }
        return
    }
    var day by rememberText(call.id, call.day.short)
    val said = DateReader.said(day, isPast = true)
    DayField("Day of the call", day, "call_day", isPast = true) { day = it }
    if (call.findings != null) Note("What I found in it was counted from the other day, so I take it away. Let me look again after that.", color = WarningOrange)
    Gap(10.dp)
    WideButton("SAVE", "call_day_save", GreenChromeForge, enabled = said != null) {
        said?.let { new -> model.changeCall(call.id) { if (it.day == new) it else it.copy(day = new, findings = null) } }
        isOpen = false
    }
}

/** "Keep as call note" in the share menu of other apps. */
class ShareCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setDarkContent { SharePage(viewModel { LifeModel(application) }, intent, ::finish) }
    }
}

@Composable
internal fun SharePage(model: LifeModel, intent: Intent, onClose: () -> Unit) {
    val context = LocalContext.current
    val title = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE)
    var isLooking by remember { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(intent) {
        text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)?.let { readLetters(context, it) }.orEmpty()
        isLooking = false
    }
    LifeForm("KEEP THIS CALL?", model.news, onClose) {
        ForgedCard {
            when {
                isLooking -> Note("One moment...")
                text.isBlank() -> Body("There is no text in what you sent me. In the Phone app, send the summary, or copy the text and paste it in Omni Ninja.", Modifier.testTag("share_empty"), color = WarningOrange)
                else -> {
                    Body("I keep it encrypted on this phone. Nothing is sent anywhere.")
                    Gap(14.dp)
                    WideButton("KEEP IT", "share_keep", GreenChromeForge) {
                        model.addCall(text, title) { id ->
                            context.startActivity(LifeActivity.intent(context, LifePage.Calls, id))
                            onClose()
                        }
                    }
                }
            }
            Gap(10.dp)
            WideButton("CLOSE", "share_close", SmallChromeForge, onClick = onClose)
        }
        if (text.isNotBlank()) ForgedCard { Body(text.take(SHORT * 2), Modifier.testTag("share_text")) }
    }
}
