package com.example.mail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.read.TextPane
import com.example.ui.Badge
import com.example.ui.Body
import com.example.ui.GreenGlassForge
import com.example.ui.RedGlassForge
import com.example.ui.Choice
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GreenPlateForge
import com.example.ui.Heading
import com.example.ui.Label
import com.example.ui.Look
import com.example.ui.Note
import com.example.ui.SmallSteelForge
import com.example.ui.SunkenBox
import com.example.ui.TwoButtons
import com.example.ui.Wear
import com.example.ui.ignoresCoveredTaps
import com.example.ui.shrinkToFit
import com.example.ui.theme.Coral
import com.example.ui.theme.LampRed
import com.example.ui.theme.Mist
import com.example.ui.theme.Night
import com.example.ui.theme.Snow
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import com.example.voice.Talker
import com.example.voice.Voices
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** An email in plain words, or the list of them. @param isGmail false if the user came with a picture */
@Composable
fun MailPage(mail: MailViewModel, isGmail: Boolean, onClose: () -> Unit) {
    val desk = mail.desk
    val isReading = !isGmail || !desk.isEmpty
    val back = { if (isGmail && !desk.isEmpty) desk.clear() else onClose() }
    BackHandler(onBack = back)
    LaunchedEffect(Unit) { desk.lookAround() }

    Wear(Look.Star) {
        Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding().ignoresCoveredTaps()) {
            Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back, Modifier.testTag("mail_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Coral) }
                Heading(if (isReading) "READ AN EMAIL" else "MY GMAIL", Modifier.shrinkToFit())
            }
            if (isReading) LetterPage(mail) else GmailPage(mail)
        }
    }
}

// --- One email ---

@Composable
private fun LetterPage(mail: MailViewModel) {
    val desk = mail.desk
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(14.dp)) {
        val letter = desk.letter
        when {
            desk.isLooking -> ForgedCard { Body("I'm reading the picture, here on the phone. One moment...", Modifier.testTag("mail_looking")) }
            letter != null -> LetterCard(letter, isPicture = desk.picture != null)
            desk.hasNoWords -> ForgedCard {
                Trouble(desk.problem)
                Gap(10.dp)
                Body("An AI can look at the picture itself. Then the whole picture goes out, with everything that is on it. Only do that if you are fine with it.")
            }
            else -> PickAnother(desk)
        }
        if (letter != null || desk.hasNoWords) AskCard(desk)
        desk.digest?.let { DigestCard(it, mail) }
    }
}

/** The picture could not be opened. */
@Composable
private fun PickAnother(desk: MailDesk) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(desk::open) }
    ForgedCard {
        Trouble(desk.problem ?: "There is no picture here any more.")
        Gap(14.dp)
        ForgedButton("PICK A PICTURE", GreenPlateForge, { picker.launch(PickVisualMediaRequest(ImageOnly)) }, Modifier.fillMaxWidth().testTag("mail_pick_another"))
    }
}

@Composable
private fun LetterCard(letter: Letter, isPicture: Boolean) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    ForgedCard {
        if (letter.subject.isNotEmpty()) {
            Heading(letter.subject)
            Gap(6.dp)
            Body("From ${letter.from}")
            if (letter.address.isNotEmpty() && letter.address != letter.from) Note(letter.address)
            if (letter.time > 0) Note(Mail("", "", "", "", letter.time, isUnread = false).date())
        } else {
            Heading("WHAT I COULD READ")
        }
        if (letter.attachments.isNotEmpty()) {
            Gap(8.dp)
            Note("Files that come with it: ${letter.attachments.joinToString()}. I only see their names.", Modifier.testTag("mail_attachments"))
        }
        if (letter.isDamaged) {
            Gap(8.dp)
            Note("A part of this email arrived damaged, so something may be missing.", color = WarningOrange)
        }
        for (clue in letter.clues) {
            Gap(8.dp)
            Note("I noticed: ${clue.words}", color = if (clue.isStrong) WarningOrange else Mist)
        }
        Gap(12.dp)
        SunkenBox {
            if (showsAll) {
                // Only what is in sight is drawn: an endless email would be too tall for Android.
                TextPane(letter.text, Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp).testTag("mail_words"))
            } else {
                Body(if (letter.text.isBlank()) "There are no words in this email." else letter.text.take(FIRST) + if (letter.text.length > FIRST) "..." else "", Modifier.testTag("mail_words"))
            }
        }
        if (letter.text.length > FIRST) {
            Gap(10.dp)
            ForgedButton(if (showsAll) "SHOW LESS" else "SHOW ALL OF IT", SmallSteelForge, { showsAll = !showsAll }, Modifier.fillMaxWidth().testTag("mail_show_all"))
        }
        if (letter.text.isNotBlank()) {
            Gap(10.dp)
            ReadAloud(listOf(if (letter.subject.isEmpty()) "" else "From ${letter.from}. ${letter.subject}.", letter.text).filter { it.isNotEmpty() }.joinToString("\n"), "READ IT TO ME", "mail_read_words")
        }
        if (!isPicture && letter.subject.isNotEmpty()) {
            Gap(8.dp)
            Note("In Gmail it stays as it is, also unread. I can only look.")
        }
    }
}

@Composable
private fun AskCard(desk: MailDesk) {
    ForgedCard {
        Heading("WHO SHOULD EXPLAIN IT?")
        Gap(10.dp)
        if (desk.choices.isEmpty()) {
            Note("There is no key for an AI yet. Put one into the Tactical tab, under AI KEYS.", color = WarningOrange)
        } else {
            // On a narrow phone with large text, two do not fit next to each other.
            val columns = if (LocalConfiguration.current.screenWidthDp < 300 * LocalDensity.current.fontScale) 1 else 2
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                for (row in (listOf(null) + desk.choices).chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        for (brain in row) Choice(brain?.agent?.uppercase() ?: "AUTO", desk.chosen == brain, { desk.choose(brain) }, Modifier.weight(1f).testTag("mail_brain_${brain?.name ?: "auto"}"))
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Gap(14.dp)
        val busy = desk.busy
        if (busy != null) {
            Body("$busy is reading...", Modifier.testTag("mail_busy").semantics { liveRegion = LiveRegionMode.Polite })
            Gap(10.dp)
            ForgedButton("STOP", RedGlassForge, desk::stop, Modifier.fillMaxWidth().testTag("mail_stop"))
        } else {
            val hasWords = desk.letter != null
            if (hasWords) ForgedButton("EXPLAIN IT TO ME", GreenPlateForge, { desk.ask() }, Modifier.fillMaxWidth().testTag("mail_explain"))
            if (desk.picture != null) {
                if (hasWords) Gap(10.dp)
                ForgedButton(if (hasWords) "WORDS ARE WRONG? SEND THE PICTURE" else "SEND THE PICTURE", if (hasWords) SmallSteelForge else GreenPlateForge, { desk.ask(withPicture = true) }, Modifier.fillMaxWidth().testTag("mail_send_picture"))
            }
            if (hasWords) {
                desk.problem?.let {
                    Gap(10.dp)
                    Trouble(it)
                }
            }
        }
    }
}

@Composable
private fun DigestCard(digest: Digest, mail: MailViewModel) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var isCopied by remember(digest) { mutableStateOf(false) }
    var isKept by remember(digest) { mutableStateOf<Boolean?>(null) }

    @Composable
    fun Part(title: String, text: String) {
        if (text.isEmpty()) return
        Gap(14.dp)
        Label(title, color = Coral)
        Gap(4.dp)
        Body(text)
    }
    ForgedCard(Modifier.testTag("mail_digest")) {
        Heading("IN PLAIN WORDS")
        Note("From ${digest.by}. An AI can be wrong: for money and dates, look into the email yourself.")
        if (digest.isCut) Note(Digest.CUT, Modifier.testTag("mail_cut"), color = WarningOrange)
        Part("IN SHORT", digest.summary)
        Part("WHAT THEY WANT FROM YOU", digest.wants)
        Part("BY WHEN", digest.due)

        Gap(14.dp)
        Label("IS IT A SCAM?", color = Coral)
        Gap(6.dp)
        val (word: String, color: Color) = when (digest.scam) {
            Scam.No -> "LOOKS HONEST" to SuccessGreen
            Scam.Maybe -> "CAREFUL" to WarningOrange
            Scam.Yes -> "LOOKS LIKE A SCAM" to LampRed
            Scam.Unknown -> "NOT CHECKED" to WarningOrange
        }
        Badge(word, color, Modifier.testTag("mail_scam"))
        for (sign in digest.signs) {
            Gap(6.dp)
            Note("- $sign", color = Snow)
        }
        Gap(8.dp)
        Note(if (digest.scam == Scam.No) "Even so: better use the company's own app or website, and not the links in the email." else Digest.ADVICE, Modifier.testTag("mail_advice"), color = if (digest.scam == Scam.No) Mist else color)

        if (digest.todos.isNotEmpty()) {
            Gap(14.dp)
            Label("WHAT YOU HAVE TO DO", color = Coral)
            Gap(4.dp)
            for (todo in digest.todos) TodoRow(todo) { mail.desk.toggle(todo) }
        }

        Gap(16.dp)
        ReadAloud(digest.whole(), "READ ALOUD", "mail_read_digest")
        Gap(10.dp)
        ForgedButton(
            if (isCopied) "COPIED" else "COPY",
            GreenGlassForge,
            {
                clipboard.setText(AnnotatedString(digest.whole()))
                isCopied = true
            },
            Modifier.fillMaxWidth().testTag("mail_copy"),
        )
        if (digest.todos.isNotEmpty()) {
            Gap(10.dp)
            ForgedButton(if (isKept == true) "KEPT" else "KEEP THE TO-DO LIST", GreenGlassForge, { scope.launch { isKept = mail.todos.keep(digest.todos) } }, Modifier.fillMaxWidth().testTag("mail_keep"), enabled = isKept != true)
            Gap(6.dp)
            Note(if (isKept == false) "This phone could not save it." else "A kept list is encrypted and waits for you on the Ops tab.", color = if (isKept == false) WarningOrange else Mist)
        }
    }
}

/** Says it with the voice that the user has chosen for reading. A second tap stops it. */
@Composable
private fun ReadAloud(words: String, label: String, tag: String) {
    val context = LocalContext.current
    val voices = remember { Voices.of(context) }
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf<Job?>(null) }
    var isMute by remember { mutableStateOf(false) }
    var isOnCall by remember { mutableStateOf(false) }
    val view = LocalView.current
    fun stop() {
        voices.stop()
        reading?.cancel()
        reading = null
    }
    DisposableEffect(Unit) { onDispose { if (reading != null) voices.stop() } }
    // Nobody wants to hear a private email out of a pocket.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (reading != null) stop() }
    val isReading = reading != null
    DisposableEffect(isReading) {
        // If the screen went off, the voice would go with it. There are two of these buttons, and the quiet one has no say.
        if (isReading) view.keepScreenOn = true
        onDispose { if (isReading) view.keepScreenOn = false }
    }

    ForgedButton(
        if (reading != null) "STOP READING" else label,
        GreenGlassForge,
        {
            if (reading != null) {
                stop()
            } else if (voices.isOnCall) {
                isOnCall = true
            } else {
                isMute = false
                isOnCall = false
                reading = scope.launch {
                    isMute = !voices.say(words, Talker.Reader)
                    reading = null
                }
            }
        },
        Modifier.fillMaxWidth().testTag(tag),
    )
    if (isOnCall) {
        Gap(6.dp)
        Note("You are on a call, and the others would hear it. Tap $label afterwards.", Modifier.testTag("mail_on_call"), color = WarningOrange)
    }
    if (isMute) {
        Gap(6.dp)
        Note("This phone has no voice right now. Look in Android's settings for text-to-speech.", color = WarningOrange)
    }
}

// --- Gmail ---

@Composable
private fun GmailPage(mail: MailViewModel) {
    val box = mail.box
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { box.finish(it.data) }
    LaunchedEffect(box.window) {
        val window = box.window ?: return@LaunchedEffect
        box.windowIsOpen()
        google.launch(IntentSenderRequest.Builder(window.intentSender).build())
    }
    LaunchedEffect(box.address) {
        if (box.address != null && box.mails == null && !box.isBusy) box.unread()
    }
    if (!box.isKnown) return

    LazyColumn(Modifier.fillMaxSize().testTag("gmail_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (box.address == null) {
            if (box.problem != null || box.news != null) item { ForgedCard { News(box) } }
            item { GmailSetup(box) }
            return@LazyColumn
        }
        item { SearchCard(box) }
        items(box.mails.orEmpty(), { it.id }) { one -> MailRow(one) { box.open(one, mail.desk::open) } }
        item {
            when {
                box.isBusy -> Body("One moment...", Modifier.testTag("gmail_busy"))
                box.mails?.isEmpty() == true -> Body(if (box.searched.isEmpty()) "Nothing unread. Enjoy the quiet." else "I found nothing for \"${box.searched}\".", Modifier.testTag("gmail_empty"))
                box.hasMore -> ForgedButton("SHOW OLDER ONES", SmallSteelForge, box::more, Modifier.fillMaxWidth().testTag("gmail_older"))
            }
        }
    }
}

@Composable
private fun News(box: Mailbox) {
    box.news?.let { Body(it, Modifier.testTag("gmail_news"), color = SuccessGreen) }
    box.problem?.let { Trouble(it) }
}

@Composable
private fun SearchCard(box: Mailbox) {
    var words by rememberSaveable { mutableStateOf("") }
    ForgedCard {
        Label("CONNECTED", color = SuccessGreen)
        box.address?.takeIf { it.isNotEmpty() }?.let { Note(it) }
        if (box.news != null || box.problem != null) {
            Gap(10.dp)
            News(box)
        }
        if (box.isSignedOut) {
            Gap(10.dp)
            ForgedButton("CONNECT", GreenPlateForge, box::connect, Modifier.fillMaxWidth().testTag("gmail_connect"), enabled = !box.isBusy)
        }
        Gap(12.dp)
        ForgedTextField(words, { words = it }, "Search, such as insurance", Modifier.fillMaxWidth().testTag("gmail_search_input"))
        Gap(10.dp)
        TwoButtons {
            ForgedButton("SEARCH", GreenGlassForge, { box.search(words) }, Modifier.weight(1f).testTag("gmail_search"), enabled = words.isNotBlank())
            ForgedButton(
                "UNREAD",
                GreenGlassForge,
                {
                    words = ""
                    box.unread()
                },
                Modifier.weight(1f).testTag("gmail_unread"),
            )
        }
        Gap(10.dp)
        ForgedButton("DISCONNECT", RedGlassForge, box::disconnect, Modifier.fillMaxWidth().testTag("gmail_disconnect"))
    }
}

@Composable
private fun MailRow(mail: Mail, onOpen: () -> Unit) {
    SunkenBox(Modifier.clickable(role = Role.Button, onClickLabel = "Read it", onClick = onOpen).heightIn(min = 48.dp).testTag("gmail_mail"), edge = if (mail.isUnread) Coral.copy(alpha = 0.6f) else SteelEdge) {
        Label(mail.from, color = if (mail.isUnread) Coral else Snow)
        Body(mail.subject)
        if (mail.preview.isNotEmpty()) Note(mail.preview)
        Note(listOf(mail.date(), if (mail.isUnread) "unread" else "").filter { it.isNotEmpty() }.joinToString(", "))
    }
}

/** Why something did not work. */
@Composable
private fun Trouble(text: String?) {
    if (text != null) Body(text, Modifier.testTag("mail_problem").semantics { liveRegion = LiveRegionMode.Polite }, color = WarningOrange)
}

/** In letters. So much of an email stands there at first. */
private const val FIRST = 600
