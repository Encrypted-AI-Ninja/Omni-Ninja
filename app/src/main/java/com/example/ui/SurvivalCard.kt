package com.example.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Internet
import com.example.data.SurvivalLog.Entry
import com.example.data.SurvivalLog.Kind
import com.example.ui.theme.Mist
import com.example.ui.theme.Snow
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.text.DateFormat
import java.util.Date

/** What happened without a network, and a place for the user's own notes. */
@Composable
fun SurvivalCard(viewModel: CompanionViewModel) {
    val context = LocalContext.current
    val internet = remember { Internet(context) }
    val isReachable by internet.changes.collectAsState(internet.isReachable)
    val entries by viewModel.survivalEntries.collectAsState()
    var typed by rememberSaveable { mutableStateOf("") }
    var showsAll by rememberSaveable { mutableStateOf(false) }

    ForgedCard {
        Heading("SURVIVAL LOG")
        Gap(8.dp)
        Body("Your notes, when the network went and came back, and the questions that found no way out. Encrypted, and only on this phone.")
        Gap(10.dp)
        if (isReachable) Badge("NETWORK IS UP", SuccessGreen) else Badge("NO NETWORK", WarningOrange)
        Gap(12.dp)
        ForgedTextField(typed, { typed = it }, "Your note", Modifier.fillMaxWidth().testTag("survival_input"))
        Gap(12.dp)
        TwoButtons {
            ForgedButton(
                "LOG IT",
                CarbonGoldForge,
                {
                    viewModel.logNote(typed)
                    typed = ""
                },
                Modifier.weight(1f).testTag("survival_add"),
                enabled = typed.isNotBlank(),
            )
            ForgedButton(
                "CLEAR LOG",
                CarbonRedForge,
                viewModel::clearSurvivalLog,
                Modifier.weight(1f).testTag("survival_clear"),
                enabled = !entries.isNullOrEmpty(),
            )
        }
        val all = entries.orEmpty()
        for (entry in if (showsAll) all else all.take(FIRST)) {
            Gap(14.dp)
            LogLine(entry)
        }
        if (all.size > FIRST) {
            Gap(14.dp)
            ForgedButton(if (showsAll) "SHOW LESS" else "SHOW ALL ${all.size}", SmallSteelForge, { showsAll = !showsAll }, Modifier.fillMaxWidth().testTag("survival_all"))
        }
    }
}

@Composable
private fun LogLine(entry: Entry) {
    val (title: String, color: Color) = when (entry.kind) {
        Kind.Lost -> "NETWORK LOST" to WarningOrange
        Kind.Back -> "NETWORK BACK" to SuccessGreen
        Kind.Unsent -> "NOT SENT" to WarningOrange
        Kind.Note -> "NOTE" to Snow
    }
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.time))
    Note("$time  $title", color = if (entry.kind == Kind.Note) Mist else color)
    if (entry.text.isNotEmpty()) Body(entry.text)
}

/** How many entries are shown at first. */
private const val FIRST = 5
