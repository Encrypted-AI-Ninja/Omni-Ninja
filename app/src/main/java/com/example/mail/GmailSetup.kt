package com.example.mail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.Saved
import com.example.ui.Body
import com.example.ui.GreenGlassForge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.GhostTip
import com.example.ui.GreenPlateForge
import com.example.ui.Heading
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SmallSteelForge
import com.example.ui.SunkenBox
import com.example.ui.TwoButtons
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** The steps before the first CONNECT. Google wants to know this app first, in a project that belongs to the user. */
private enum class SetupStep(val title: String, val about: String, val page: String?, val tip: String) {
    Project(
        "MAKE YOUR OWN GOOGLE PROJECT",
        "Open Google's page for personal apps, and sign in with the Google account whose email I should read. Where it asks for the application type, pick Android. " +
            "Leave the page open and come back here.",
        "console.cloud.google.com/auth/overview/personal",
        "Next: tap OPEN GOOGLE'S PAGE and pick Android there. Then come back and tap NEXT.",
    ),
    Names(
        "TELL GOOGLE WHO I AM",
        "Copy these two, go back to Google's page in your browser, and put them into its boxes. They have to match letter by letter. Agree to the terms and tap Continue there. Google then shows you a client ID. You don't need it here.",
        null,
        "Next: copy the name, paste it on Google's page, and do the same with the fingerprint.",
    ),
    Gmail(
        "SWITCH GMAIL ON",
        "Open the page of the Gmail API. Look at the top of the page: it has to show the project that you just made. Then tap Enable.",
        "console.cloud.google.com/apis/library/gmail.googleapis.com",
        "Next: open the page, check the project's name at the top, and tap Enable.",
    ),
    Connect(
        "CONNECT",
        "Google can need from five minutes to a few hours until it knows me. Then tap CONNECT. Google's own window opens, and there you allow me to look at your email.",
        null,
        "Ready? Tap CONNECT. If Google says no, wait a little and tap it again.",
    ),
}

/** Leads through the set-up, one step at a time, and remembers how far the user got. */
@Composable
internal fun GmailSetup(box: Mailbox) {
    val context = LocalContext.current
    val saved = remember { Saved.number(context, "gmail_setup_step", 0) }
    val number by saved.changes.collectAsState(saved.value)
    val step = SetupStep.entries[number.coerceIn(SetupStep.entries.indices)]
    val browser = LocalUriHandler.current
    var knowsMore by remember { mutableStateOf(false) }

    GhostTip("gmail_setup", step.name.takeUnless { box.isBusy }, step.tip) {
        ForgedCard(Modifier.testTag("gmail_setup")) {
            Heading("CONNECT YOUR GMAIL")
            Gap(8.dp)
            Body("You do this once. It goes straight from this phone to Google, and nobody else stands in between. I can only look: not send, not delete, not change anything.")
            Gap(16.dp)
            Note("Step ${step.ordinal + 1} of ${SetupStep.entries.size}", Modifier.testTag("gmail_step"))
            Label(step.title)
            Gap(6.dp)
            Body(step.about)
            Gap(12.dp)
            if (step == SetupStep.Names) {
                ToCopy("Package name", AppId.name(context), "package")
                Gap(10.dp)
                ToCopy("SHA-1 fingerprint", remember { AppId.fingerprint(context) }, "fingerprint")
                Gap(12.dp)
            }
            step.page?.let { page ->
                // The address stands below, for phones without a browser.
                ForgedButton("OPEN GOOGLE'S PAGE", GreenPlateForge, { runCatching { browser.openUri("https://$page") } }, Modifier.fillMaxWidth().testTag("gmail_open_page"))
                Gap(6.dp)
                Note(page)
                Gap(12.dp)
            }
            if (step == SetupStep.Connect) {
                ForgedButton(if (box.isBusy) "ONE MOMENT..." else "CONNECT", GreenPlateForge, box::connect, Modifier.fillMaxWidth().testTag("gmail_connect"), enabled = !box.isBusy)
                Gap(12.dp)
            }
            TwoButtons {
                ForgedButton("BACK", SmallSteelForge, { saved.value = step.ordinal - 1 }, Modifier.weight(1f).testTag("gmail_step_back"), enabled = step.ordinal > 0)
                if (step != SetupStep.Connect) ForgedButton("NEXT", GreenGlassForge, { saved.value = step.ordinal + 1 }, Modifier.weight(1f).testTag("gmail_step_next"))
            }
            Gap(14.dp)
            ForgedButton(if (knowsMore) "SHOW LESS" else "GOOD TO KNOW", SmallSteelForge, { knowsMore = !knowsMore }, Modifier.fillMaxWidth().testTag("gmail_more"))
            if (knowsMore) {
                Gap(10.dp)
                Column(Modifier.testTag("gmail_facts")) {
                    for (fact in FACTS) {
                        Note(fact)
                        Gap(8.dp)
                    }
                }
            }
        }
    }
}

/** What Google's own pages say about it. Looked up on January 1, 2027. */
private val FACTS = listOf(
    "Google's personal mode is made for exactly this: an app that only you use. Google does not have to check the app, and the right does not run out after a week. " +
        "It only works for the one Google account that made the project, and it can't be changed later.",
    "Google starts every new project on its free Standard Tier and never sends a bill for that. Don't sign up for the paid Scaled Tier. I don't need it.",
    "If your project is set to External and stays in testing, it works too, but with a catch. You have to put your own address on its list of test users, " +
        "Google warns you that it has not checked the app, and after seven days the right ends. Then you tap CONNECT again, every week.",
    "If you ever install a version of this app that was built on another computer, the fingerprint can be a different one. Then Google says no until you put the new fingerprint into your project.",
    "I never see your password. The key that Google gives me works for about an hour and is never written down. With DISCONNECT, I forget everything and Google takes the right back.",
)

/** Something that has to be copied letter by letter. */
@Composable
private fun ToCopy(name: String, text: String?, tag: String) {
    val clipboard = LocalClipboardManager.current
    var isCopied by remember { mutableStateOf(false) }
    SunkenBox {
        Note(name)
        Gap(3.dp)
        Body(text ?: "This phone does not tell.", Modifier.testTag("gmail_$tag"), color = if (text == null) WarningOrange else SuccessGreen)
        Gap(8.dp)
        ForgedButton(
            if (isCopied) "COPIED" else "COPY",
            GreenGlassForge,
            {
                clipboard.setText(AnnotatedString(text.orEmpty()))
                isCopied = true
            },
            Modifier.fillMaxWidth().testTag("gmail_copy_$tag"),
            enabled = text != null,
        )
    }
}
