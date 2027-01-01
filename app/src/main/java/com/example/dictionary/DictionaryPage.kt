package com.example.dictionary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SavedSwitch
import com.example.ui.Body
import com.example.ui.CarbonGoldForge
import com.example.ui.CarbonRedForge
import com.example.ui.CardDivider
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GoldPlateForge
import com.example.ui.Heading
import com.example.ui.Label
import com.example.ui.Look
import com.example.ui.Note
import com.example.ui.SmallSteelForge
import com.example.ui.SunkenBox
import com.example.ui.SwitchRow
import com.example.ui.TwoButtons
import com.example.ui.Wear
import com.example.ui.shrinkToFit
import com.example.ui.theme.Gold
import com.example.ui.theme.Mist
import com.example.ui.theme.Night
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.launch

/** On the keyboard's page: what the dictionary is, how much it knows, and the way to its own page. */
@Composable
fun DictionaryCard() {
    val context = LocalContext.current
    val dictionary = remember { LivingDictionary(context) }
    val book by dictionary.book.collectAsStateWithLifecycle(null)

    ForgedCard {
        Heading("LIVING VOICE DICTIONARY")
        Gap(8.dp)
        Body("Your phone hears some words wrong every time. Correct such a word twice after voice typing, and the keyboard gets it right from then on.")
        book?.let {
            Gap(12.dp)
            val inUse = it.entries.count(Entry::isInUse)
            Label(if (it.entries.isEmpty()) "NOTHING LEARNED YET" else "$inUse OF ${it.entries.size} IN USE", Modifier.testTag("dictionary_count"), if (inUse > 0) SuccessGreen else Mist)
        }
        Gap(14.dp)
        ForgedButton("OPEN THE DICTIONARY", CarbonGoldForge, { context.startActivity(DictionaryActivity.intent(context)) }, Modifier.fillMaxWidth().testTag("dictionary_open"))
    }
}

@Composable
internal fun DictionaryPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dictionary = remember { LivingDictionary(context) }
    val saved by dictionary.book.collectAsStateWithLifecycle(null)
    var search by remember { mutableStateOf("") }

    /** The entry that is being changed. [NEW] for one that is not there yet. */
    var open by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun work(what: suspend () -> Boolean) {
        scope.launch { problem = if (what()) null else LivingDictionary.NOT_SAVED }
    }

    Wear(Look.Gold) {
        Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Gold) }
                Heading("LIVING VOICE DICTIONARY", Modifier.padding(start = 6.dp).shrinkToFit())
            }
            val book = saved ?: return@Column
            val query = Words.plain(search)
            val shown = book.entries.filter { query.isEmpty() || query in it.heard || query in Words.plain(it.meant) || query in it.context }.sortedByDescending { maxOf(it.changed, it.used) }
            LazyColumn(Modifier.weight(1f).testTag("dictionary_page"), contentPadding = PaddingValues(18.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item("switches") { SwitchesCard() }
                item("words") {
                    ForgedCard {
                        Heading("WORDS")
                        Gap(8.dp)
                        Body(if (book.entries.isEmpty()) "Nothing yet. Speak with the microphone on the keyboard and correct what came out wrong. Or add a word yourself." else "${count(book.entries.size, "word")}, and ${book.entries.count(Entry::isInUse)} in use.")
                        problem?.let {
                            Gap(8.dp)
                            Note(it, Modifier.testTag("dictionary_problem"), WarningOrange)
                        }
                        Gap(12.dp)
                        if (open == NEW) {
                            EntryForm(dictionary, null) { open = null }
                        } else {
                            ForgedButton("ADD A WORD", GoldPlateForge, { open = NEW }, Modifier.fillMaxWidth().testTag("dictionary_add"))
                        }
                        if (book.entries.isNotEmpty()) {
                            Gap(12.dp)
                            ForgedTextField(search, { search = it }, "Search", Modifier.fillMaxWidth().testTag("dictionary_search"))
                            if (shown.isEmpty()) {
                                Gap(8.dp)
                                Note("No word fits that.")
                            }
                        }
                    }
                }
                items(shown, { it.id }) { entry ->
                    SunkenBox(Modifier.testTag("entry_${entry.heard}")) {
                        if (open == entry.id) EntryForm(dictionary, entry) { open = null } else EntryRow(entry, { open = entry.id }) { work { dictionary.delete(entry) } }
                    }
                }
                item("noise") { NoiseCard(book, dictionary, ::work) }
                item("sync") { SyncCard(book) }
                if (book.entries.isNotEmpty()) item("clear") { ClearCard { work { dictionary.clear() } } }
            }
        }
    }
}

private const val NEW = "new"

internal fun count(number: Int, what: String) = if (number == 1) "1 $what" else "$number ${what}s"

@Composable
private fun SwitchesCard() {
    val context = LocalContext.current
    ForgedCard {
        Switch(remember { LivingDictionary.learns(context) }, "Learn from my corrections", "Only after voice typing. Never in passwords and private tabs, with the incognito shield up, while the keyboard is hidden or on a locked phone.", "dictionary_learns")
        Divider()
        Switch(remember { LivingDictionary.applies(context) }, "Put the right words in", "Everyday words only where the words around them fit. The undo button brings back what the phone heard, and that counts against the word.", "dictionary_applies")
        Divider()
        Switch(remember { LivingDictionary.dropsNoise(context) }, "Leave out the TV", "Drops a sentence if it is one of the lines on the noise list and nothing else. The undo button brings it back.", "dictionary_drops_noise")
    }
}

@Composable
private fun Divider() {
    Gap(14.dp)
    CardDivider()
    Gap(14.dp)
}

@Composable
private fun Switch(switch: SavedSwitch, name: String, about: String, tag: String) {
    val isOn by switch.changes.collectAsStateWithLifecycle(switch.isOn)
    SwitchRow(name, about, isOn, { switch.isOn = !isOn }, Modifier.testTag(tag))
}

// --- Words ---

@Composable
private fun EntryRow(entry: Entry, onEdit: () -> Unit, onDelete: () -> Unit) {
    Label(entry.meant)
    Gap(3.dp)
    Body("The phone hears: ${entry.heard}")
    Gap(5.dp)
    Note(stateOf(entry), color = if (entry.isInUse) SuccessGreen else Mist)
    if (entry.isPrivate) {
        Gap(3.dp)
        Note("Stays on this phone.")
    }
    Gap(10.dp)
    TwoButtons {
        ForgedButton("EDIT", SmallSteelForge, onEdit, Modifier.weight(1f).testTag("edit_${entry.heard}"))
        ForgedButton("DELETE", CarbonRedForge, onDelete, Modifier.weight(1f).testTag("delete_${entry.heard}"))
    }
}

/** What the dictionary does with it, and why. */
internal fun stateOf(entry: Entry): String {
    val times = if (entry.confirmed == 0) "" else if (entry.confirmed == 1) " Corrected once." else " Corrected ${entry.confirmed} times."
    return when {
        entry.isResting -> "Resting, because you took it back. Edit and save it if you want it again."
        !entry.isTrusted -> "Still learning. Correct it once more, and I use it."
        entry.isAnywhere -> "In use everywhere.$times"
        entry.context.isNotEmpty() -> "In use near: ${entry.context.replace(" ", ", ")}.$times"
        else -> "An everyday word, and I don't know yet where you mean it. Edit it to tell me."
    }
}

@Composable
private fun EntryForm(dictionary: LivingDictionary, entry: Entry?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var heard by remember { mutableStateOf(entry?.heard.orEmpty()) }
    var meant by remember { mutableStateOf(entry?.meant.orEmpty()) }
    var context by remember { mutableStateOf(entry?.context.orEmpty()) }
    var isAnywhere by remember { mutableStateOf(entry?.isAnywhere ?: true) }
    var staysHere by remember { mutableStateOf(entry?.staysHere ?: false) }
    var problem by remember { mutableStateOf<String?>(null) }

    ForgedTextField(heard, { heard = it }, "The phone hears", Modifier.fillMaxWidth().testTag("entry_heard"))
    Gap(8.dp)
    ForgedTextField(meant, { meant = it }, "It should be", Modifier.fillMaxWidth().testTag("entry_meant"))
    Gap(12.dp)
    SwitchRow("Everywhere", "Switch it off for a word that you also use in its own sense.", isAnywhere, { isAnywhere = !isAnywhere }, Modifier.testTag("entry_anywhere"))
    if (!isAnywhere) {
        Gap(8.dp)
        ForgedTextField(context, { context = it }, "Only near", Modifier.fillMaxWidth().testTag("entry_context"))
    }
    Gap(12.dp)
    SwitchRow("Keep it on this phone", "For names and everything else that is nobody's business. It is left out of the file for your computer.", staysHere, { staysHere = !staysHere }, Modifier.testTag("entry_stays"))
    problem?.let {
        Gap(8.dp)
        Note(it, Modifier.testTag("entry_problem"), WarningOrange)
    }
    Gap(12.dp)
    TwoButtons {
        ForgedButton("SAVE", CarbonGoldForge, {
            scope.launch {
                problem = dictionary.save(heard, meant, if (isAnywhere) "" else context, isAnywhere, staysHere, entry)
                if (problem == null) onClose()
            }
        }, Modifier.weight(1f).testTag("entry_save"))
        ForgedButton("CANCEL", SmallSteelForge, onClose, Modifier.weight(1f).testTag("entry_cancel"))
    }
}

// --- Noise ---

@Composable
private fun NoiseCard(book: Book, dictionary: LivingDictionary, work: (suspend () -> Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var line by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    ForgedCard {
        Heading("NOISE LIST")
        Gap(8.dp)
        Body("What the TV says, and you never do. I also add a line by myself when you have thrown out the same sentence three times.")
        for (noise in book.noise.sortedBy { it.line }) {
            Gap(12.dp)
            CardDivider()
            Gap(10.dp)
            SwitchRow(noise.line, if (noise.isOn) "Left out." else "Written down like everything else.", noise.isOn, { work { dictionary.switchNoise(noise.line, !noise.isOn) } }, Modifier.testTag("noise_${noise.line}"))
            Gap(6.dp)
            ForgedButton("DELETE THIS LINE", SmallSteelForge, { work { dictionary.deleteNoise(noise) } }, Modifier.fillMaxWidth().testTag("noise_delete_${noise.line}"))
        }
        Gap(16.dp)
        ForgedTextField(line, { line = it }, "Another line", Modifier.fillMaxWidth().testTag("noise_line"))
        problem?.let {
            Gap(8.dp)
            Note(it, Modifier.testTag("noise_problem"), WarningOrange)
        }
        Gap(10.dp)
        ForgedButton("ADD THE LINE", CarbonGoldForge, {
            scope.launch {
                problem = dictionary.addNoise(line)
                if (problem == null) line = ""
            }
        }, Modifier.fillMaxWidth().testTag("noise_add"))
    }
}

// --- All of it ---

@Composable
private fun ClearCard(onClear: () -> Unit) {
    var isSure by remember { mutableStateOf(false) }
    ForgedCard {
        Body(if (isSure) "All words are gone after the next tap. With the next sync, they also go from the file for your computer." else "Forget all words and start over. The noise list stays.")
        Gap(14.dp)
        ForgedButton(if (isSure) "YES, FORGET ALL WORDS" else "FORGET ALL WORDS", CarbonRedForge, { if (isSure) onClear() else isSure = true }, Modifier.fillMaxWidth().testTag("dictionary_clear"), wraps = true)
        if (isSure) {
            Gap(10.dp)
            ForgedButton("NO, KEEP THEM", SmallSteelForge, { isSure = false }, Modifier.fillMaxWidth().testTag("dictionary_keep"))
        }
    }
}
