package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Brain
import com.example.data.BrainReply
import com.example.data.SlotFour
import com.example.ui.theme.Mist
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** Where the user puts their own keys for the four brains, and what all of them should know about the user. */
@Composable
fun MultiBrainKeyCard(viewModel: CompanionViewModel) {
    ForgedCard(Modifier.ignoresCoveredTaps()) {
        Heading("AI KEYS")
        Gap(8.dp)
        Body("The ninja's crew. Chat, scans and the keyboard's AI CORE need your own key for at least one of them.")
        for (slot in viewModel.keySlots) {
            Gap(18.dp)
            CardDivider()
            Gap(18.dp)
            if (slot.brain == Brain.Custom) SlotFourBox(slot) else KeyBox(slot)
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
        "On Google's free plan, Google may use what you send to improve its products. The key of another app of yours, such as Cypher TTS, " +
            "works here too. When you change it there, copy the new one and tap ROTATE KEY.",
    )
    Brain.Claude -> KeyPage(
        "platform.claude.com/keys/api-keys",
        "GET A KEY",
        "Claude costs money by use: every question, and more for long texts and files. Set a monthly limit there first. " +
            "Without this key, the others do the work.",
    )
    Brain.OpenAi -> KeyPage(
        "platform.openai.com/api-keys",
        "GET A KEY",
        "ChatGPT Plus does not include this. OpenAI bills the key by use: every question, and more for long texts and files. Set a limit there first.",
    )
    Brain.Custom -> KeyPage(SlotFour.Lumo.address, "", "")
}

@Composable
private fun KeyState(slot: KeySlot, saved: String, missing: String) {
    val hasKey by slot.hasKey.collectAsState()
    val isChecking by slot.isChecking.collectAsState()
    val report by slot.report.collectAsState()
    val tag = slot.brain.name.lowercase()
    Label(slot.brain.agent.uppercase())
    Note(slot.brain.maker)
    Gap(5.dp)
    when {
        isChecking -> Label("CHECKING...", color = Mist)
        hasKey == true -> Label(saved, Modifier.testTag("${tag}_key_saved"), color = SuccessGreen)
        hasKey == false -> Label(missing, Modifier.testTag("${tag}_key_missing"), color = WarningOrange)
    }
    report?.let {
        Gap(5.dp)
        when (it) {
            is BrainReply.Answer -> Body(it.text, color = SuccessGreen)
            is BrainReply.Problem -> Body(it.message, color = WarningOrange)
        }
    }
    Gap(12.dp)
}

@Composable
private fun KeyBox(slot: KeySlot) {
    val hasKey by slot.hasKey.collectAsState()
    val isChecking by slot.isChecking.collectAsState()
    var typed by remember { mutableStateOf("") }
    var isRotating by remember { mutableStateOf(false) }
    var hasVisited by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val browser = LocalUriHandler.current
    val tag = slot.brain.name.lowercase()
    val page = pageFor(slot.brain)
    fun take(use: (String) -> Unit) {
        use(typed.ifBlank { clipboard.getText()?.text.orEmpty() })
        typed = ""
        isRotating = false
    }

    val step = when {
        isRotating -> "rotate"
        hasKey != false -> null
        hasVisited -> "paste"
        // One of them is enough to start with.
        slot.brain == Brain.Gemini -> "get"
        else -> null
    }
    val tip = when (step) {
        "rotate" -> "Copy the new key on ${page.address}, come back, and tap PASTE NEW KEY."
        "paste" -> "Is your key copied? Then tap PASTE KEY."
        else -> "Cypher is free to start with. Tap ${page.buttonText}, copy the key there, come back, and tap PASTE KEY."
    }
    GhostTip("key_$tag", step, tip, activity = typed, reach = 9.dp) {
        Column {
            KeyState(slot, "KEY SAVED", "NO KEY YET")
            if (hasKey == true && !isRotating) {
                TwoButtons {
                    ForgedButton("CHECK KEY", CarbonGoldForge, slot::check, Modifier.weight(1f).testTag("${tag}_key_check"), enabled = !isChecking)
                    ForgedButton("ROTATE KEY", SmallSteelForge, { isRotating = true }, Modifier.weight(1f).testTag("${tag}_key_rotate"), enabled = !isChecking)
                }
                Gap(12.dp)
                ForgedButton("REMOVE KEY", CarbonRedForge, slot::remove, Modifier.fillMaxWidth().testTag("${tag}_key_remove"))
            } else {
                ForgedTextField(typed, { typed = it }, "${if (isRotating) "New key" else "Key"} for ${slot.brain.agent}", Modifier.fillMaxWidth().testTag("${tag}_key_input"), isSecret = true)
                Gap(12.dp)
                TwoButtons {
                    ForgedButton(
                        (if (typed.isBlank()) "PASTE" else if (isRotating) "USE" else "SAVE") + (if (isRotating) " NEW KEY" else " KEY"),
                        CarbonGoldForge,
                        { take(if (isRotating) slot::rotate else slot::save) },
                        Modifier.weight(1f).testTag("${tag}_key_save"),
                    )
                    if (isRotating) {
                        ForgedButton("KEEP THE OLD", SmallSteelForge, { isRotating = false }, Modifier.weight(1f))
                    } else {
                        // The address is in the text below, for phones without a browser.
                        ForgedButton(page.buttonText, SmallSteelForge, { hasVisited = true; runCatching { browser.openUri("https://${page.address}") } }, Modifier.weight(1f))
                    }
                }
            }
            Gap(12.dp)
            Note("From ${page.address}. Your key is encrypted and stays on this phone. ${page.note}")
        }
    }
}

/** The fourth brain is whatever the user wants: Lumo, a computer at home, or the phone itself. */
@Composable
private fun SlotFourBox(slot: KeySlot) {
    val hasKey by slot.hasKey.collectAsState()
    val isChecking by slot.isChecking.collectAsState()
    val saved by slot.slotFour.collectAsState()
    var isEditing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    fun fill(with: SlotFour) {
        address = with.address
        model = with.model
        token = ""
        isEditing = true
    }

    KeyState(slot, saved?.let { if (it.isPhone) "THIS PHONE'S OWN AI" else it.model.uppercase() } ?: "FILLED", "EMPTY")
    if (hasKey == true && !isEditing) {
        saved?.takeUnless { it.isPhone }?.let {
            Note(it.address)
            Gap(12.dp)
        }
        TwoButtons {
            ForgedButton("CHECK IT", CarbonGoldForge, slot::check, Modifier.weight(1f).testTag("custom_key_check"), enabled = !isChecking)
            ForgedButton("REPLACE IT", SmallSteelForge, { fill(saved ?: SlotFour.Lumo) }, Modifier.weight(1f).testTag("custom_key_rotate"), enabled = !isChecking)
        }
        Gap(12.dp)
        ForgedButton("EMPTY THE SLOT", CarbonRedForge, slot::remove, Modifier.fillMaxWidth().testTag("custom_key_remove"))
    } else {
        ForgedTextField(address, { address = it }, "Web address", Modifier.fillMaxWidth().testTag("custom_address"))
        Gap(8.dp)
        ForgedTextField(model, { model = it }, "Model", Modifier.fillMaxWidth().testTag("custom_model"))
        Gap(8.dp)
        ForgedTextField(token, { token = it }, "Key, if it needs one", Modifier.fillMaxWidth().testTag("custom_key_input"), isSecret = true)
        Gap(12.dp)
        TwoButtons {
            ForgedButton("PROTON LUMO", SmallSteelForge, { fill(SlotFour.Lumo) }, Modifier.weight(1f).testTag("custom_lumo"))
            ForgedButton("MY COMPUTER", SmallSteelForge, { fill(SlotFour.Home) }, Modifier.weight(1f).testTag("custom_home"))
        }
        Gap(12.dp)
        TwoButtons {
            ForgedButton("THIS PHONE", SmallSteelForge, { slot.usePhone(); isEditing = false }, Modifier.weight(1f).testTag("custom_phone"))
            ForgedButton("SAVE IT", CarbonGoldForge, { slot.save(address, model, token); token = ""; isEditing = false }, Modifier.weight(1f).testTag("custom_key_save"), enabled = address.isNotBlank())
        }
    }
    Gap(12.dp)
    Note(
        "Any AI that speaks OpenAI's language. Proton's Lumo needs a plan with API access and bills by use. Ollama on your own computer and the " +
            "phone's own AI cost nothing. All of it is encrypted and stays on this phone.",
    )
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
        "Your Soul.md: what the ninja should always know about you. It is encrypted here, and goes along to the AI with chat, scans, emails, " +
            "highlighted texts, call notes and your own AI CORE prompts. The ready-made buttons of AI CORE leave it at home.",
    )
}

@Composable
internal fun TwoButtons(buttons: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp), content = buttons)
