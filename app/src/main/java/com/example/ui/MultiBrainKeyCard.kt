package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Brain
import com.example.data.BrainReply
import com.example.ui.theme.Mist
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** Where the user puts their own keys for Gemini and Claude, and what both should know about them. */
@Composable
fun MultiBrainKeyCard(viewModel: CompanionViewModel) {
    ForgedCard(Modifier.ignoresCoveredTaps()) {
        Heading("AI KEYS")
        Gap(8.dp)
        Body("The ninja's brains. Chat, scans and the keyboard's AI CORE need your own key for at least one of them.")
        for (slot in viewModel.keySlots) {
            Gap(18.dp)
            CardDivider()
            Gap(18.dp)
            KeyBox(slot)
        }
        Gap(18.dp)
        CardDivider()
        Gap(18.dp)
        MemoryBox(viewModel)
    }
}

/** Where a key comes from, and what the user should know before using it. */
private class KeyPage(val address: String, val buttonText: String, val note: String)

private fun pageFor(brain: Brain) = when (brain) {
    Brain.Gemini -> KeyPage(
        "aistudio.google.com/apikey",
        "GET A FREE KEY",
        "On Google's free plan, Google may use what you send to improve its products.",
    )
    Brain.Claude -> KeyPage(
        "platform.claude.com/keys/api-keys",
        "GET A KEY",
        "Claude costs money by use: every question, and more for long texts and files. Set a monthly limit there first. " +
            "Without this key, Gemini does all the work.",
    )
}

@Composable
private fun KeyBox(slot: KeySlot) {
    val hasKey by slot.hasKey.collectAsState()
    val isChecking by slot.isChecking.collectAsState()
    val report by slot.report.collectAsState()
    var typed by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val browser = LocalUriHandler.current
    val name = slot.brain.name
    val tag = name.lowercase()
    val page = pageFor(slot.brain)

    Label("${name.uppercase()} KEY")
    Gap(5.dp)
    when {
        isChecking -> Label("CHECKING THE KEY...", color = Mist)
        hasKey == true -> Label("KEY SAVED", Modifier.testTag("${tag}_key_saved"), color = SuccessGreen)
        hasKey == false -> Label("NO KEY YET", Modifier.testTag("${tag}_key_missing"), color = WarningOrange)
    }
    report?.let {
        Gap(5.dp)
        when (it) {
            is BrainReply.Answer -> Body(it.text, color = SuccessGreen)
            is BrainReply.Problem -> Body(it.message, color = WarningOrange)
        }
    }
    Gap(12.dp)

    if (hasKey == true) {
        TwoButtons {
            ForgedButton("CHECK KEY", CarbonGoldForge, slot::check, Modifier.weight(1f).testTag("${tag}_key_check"), enabled = !isChecking)
            ForgedButton("REMOVE KEY", CarbonRedForge, slot::remove, Modifier.weight(1f).testTag("${tag}_key_remove"))
        }
    } else {
        ForgedTextField(typed, { typed = it }, "$name key", Modifier.fillMaxWidth().testTag("${tag}_key_input"), isSecret = true)
        Gap(12.dp)
        TwoButtons {
            ForgedButton(
                if (typed.isBlank()) "PASTE KEY" else "SAVE KEY",
                CarbonGoldForge,
                {
                    slot.save(typed.ifBlank { clipboard.getText()?.text.orEmpty() })
                    typed = ""
                },
                Modifier.weight(1f).testTag("${tag}_key_save"),
            )
            // The address is in the text below, for phones without a browser.
            ForgedButton(page.buttonText, SmallSteelForge, { runCatching { browser.openUri("https://${page.address}") } }, Modifier.weight(1f))
        }
    }
    Gap(12.dp)
    Note("From ${page.address}. Your key is encrypted and stays on this phone. ${page.note}")
}

/** What the AIs should know about the user, brought along in a text file. */
@Composable
private fun MemoryBox(viewModel: CompanionViewModel) {
    val memory by viewModel.memory.collectAsState()
    val problem by viewModel.memoryProblem.collectAsState()
    val clipboard = LocalClipboardManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let(viewModel::importMemory) }

    Label("IMPORT MEMORY")
    Gap(5.dp)
    val words = memory?.split(Regex("\\s+"))?.size
    if (words == null) Label("NO MEMORY YET", color = Mist) else Label("MEMORY SAVED: %,d %s".format(words, if (words == 1) "WORD" else "WORDS"), color = SuccessGreen)
    problem?.let {
        Gap(5.dp)
        Body(it, color = WarningOrange)
    }
    Gap(12.dp)
    TwoButtons {
        // Most phones do not know what kind of file a Markdown file is.
        ForgedButton("PICK A FILE", CarbonGoldForge, { picker.launch(arrayOf("text/*", "application/octet-stream")) }, Modifier.weight(1f).testTag("memory_pick"))
        ForgedButton("PASTE IT", SmallSteelForge, { viewModel.importMemory(clipboard.getText()?.text.orEmpty()) }, Modifier.weight(1f).testTag("memory_paste"))
    }
    if (memory != null) {
        Gap(12.dp)
        ForgedButton("FORGET MEMORY", CarbonRedForge, viewModel::removeMemory, Modifier.fillMaxWidth().testTag("memory_remove"))
    }
    Gap(12.dp)
    Note(
        "Your Soul.md: what the ninja should always know about you. It is encrypted here, and goes along to the AI with chat, scans and " +
            "your own AI CORE prompts. The ready-made buttons of AI CORE leave it at home.",
    )
}

@Composable
internal fun TwoButtons(buttons: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp), content = buttons)
