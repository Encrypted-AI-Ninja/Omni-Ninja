package com.example.mail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.grab.Catches
import com.example.ui.Body
import com.example.ui.CardDivider
import com.example.ui.ChromeForge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.GreenChromeForge
import com.example.ui.Heading
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.TickBox
import com.example.ui.open
import com.example.ui.theme.Mist
import com.example.ui.theme.Snow
import kotlinx.coroutines.launch

/** On the Ops tab: the way to an email in plain words, and what the user still has to do because of emails. */
@Composable
fun MailCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snips = remember { Catches(context) }
    val files by snips.all.collectAsState()
    val words by snips.words.collectAsState()
    val isConnected by remember { Mailbox.isConnected(context) }.collectAsState(false)
    val saved = remember { MailTodos(context) }
    val todos by saved.all.collectAsState(emptyList())
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picture -> picture?.let { context.open { MailActivity.picture(context, it) } } }

    ForgedCard(Modifier.testTag("mail_card")) {
        Heading("BLOCK 3: EMAIL CO-PILOT")
        Gap(6.dp)
        Body("Show me an email. I tell you in plain words what it says, what they want from you, by when, and whether it smells like a scam.")
        Gap(16.dp)
        ForgedButton("READ EMAIL SCREENSHOT", GreenChromeForge, { picker.launch(PickVisualMediaRequest(ImageOnly)) }, Modifier.fillMaxWidth().testTag("mail_pick"))
        if (files.any { it.isPicture }) {
            Gap(10.dp)
            ForgedButton("USE MY LAST SNIP", ChromeForge, { context.open { MailActivity.snip(context, isWords = false) } }, Modifier.fillMaxWidth().testTag("mail_snip"))
        }
        if (words != null) {
            Gap(10.dp)
            ForgedButton("USE THE WORDS I SNIPPED", ChromeForge, { context.open { MailActivity.snip(context, isWords = true) } }, Modifier.fillMaxWidth().testTag("mail_snip_words"))
        }
        Gap(8.dp)
        Note("Works without any login, and you can also share a screenshot to \"Read an email\". The words are read here on the phone. Nothing goes out before you say who should explain them.")
        Gap(14.dp)
        ForgedButton(if (isConnected) "OPEN MY GMAIL" else "CONNECT MY GMAIL", ChromeForge, { context.open { MailActivity.gmail(context) } }, Modifier.fillMaxWidth().testTag("mail_gmail"))
        Gap(8.dp)
        Note(if (isConnected) "Gmail is connected. I can only look at it." else "Off until you connect it. It needs a few steps, and I walk you through them.")
        if (todos.isNotEmpty()) {
            Gap(16.dp)
            CardDivider()
            Gap(16.dp)
            Label("FROM YOUR EMAILS")
            Gap(4.dp)
            for (todo in todos) TodoRow(todo) { scope.launch { saved.toggle(todo) } }
            if (todos.any { it.isDone }) {
                Gap(8.dp)
                ForgedButton("CLEAR WHAT IS DONE", ChromeForge, { scope.launch { saved.clearDone() } }, Modifier.fillMaxWidth().testTag("mail_clear_done"))
            }
        }
    }
}

/** One thing to do. A tap anywhere in the row ticks it off. */
@Composable
internal fun TodoRow(todo: Todo, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(todo.isDone, role = Role.Checkbox) { onToggle() }.heightIn(min = 48.dp).padding(vertical = 8.dp).testTag("mail_todo"),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        TickBox(todo.isDone)
        Body(todo.words, Modifier.weight(1f), color = if (todo.isDone) Mist else Snow)
    }
}
