package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.CloudStop
import com.example.data.LocalBrain
import com.example.data.LocalBrain.State
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.data.Team
import com.example.ime.Dictation
import com.example.ui.theme.Gold
import com.example.ui.theme.Mist
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SteelPit
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ways in which the app gets its work done. Each has its own switch, so that it suits every phone. */
@Composable
fun PathwaySettings() {
    val context = LocalContext.current
    val pathways = remember { Pathways(context) }

    ForgedCard {
        Heading("PATHWAYS")
        Gap(8.dp)
        Body("How the ninja gets things done. Switch on what suits you and this phone.")
        Gap(18.dp)
        CloudPathway(pathways)
        NextPathway()
        SavedSwitchRow(
            pathways.handoff,
            "B: Handoff without a key",
            "Chat questions go over to the Claude app with a tap. Debug drops go to the Claude app, Proton Drive or Google Drive, and into the " +
                "drop folders you pick. After a crash, one is made by itself.",
            "switch_pathway_handoff",
        )
        NextPathway()
        LocalPathway(pathways, remember { LocalBrain(context) })
        NextPathway()
        SavedSwitchRow(
            pathways.blackout,
            "D: Blackout survival",
            "Without a network, the phone helps itself: it " +
                (if (remember { Dictation.understandsByItself(context) }) "understands speech on its own" else "tries to understand speech on its own") +
                ", and questions that can't go out are kept in the survival log. Your macros and copied texts never need a network.",
            "switch_pathway_blackout",
        )
        NextPathway()
        SavedSwitchRow(
            remember { SavedSwitch.privacy(context) },
            "Privacy switch",
            "Hides social security numbers, claim numbers, addresses, mail addresses and keys from the AIs, and puts them back into the " +
                "answer. With the Ninja Seek keyboard in use, such texts also leave the phone's clipboard after 45 seconds or when the " +
                "screen goes off. It knows them by their form, so read twice before you send something delicate.",
            "switch_privacy",
        )
    }
}

@Composable
private fun NextPathway() {
    Gap(18.dp)
    CardDivider()
    Gap(18.dp)
}

@Composable
private fun CloudPathway(pathways: Pathways) {
    val stop by pathways.cloudStops.collectAsState(pathways.cloudStop)
    val team by pathways.teams.collectAsState(pathways.team)

    SavedSwitchRow(pathways.cloud, "A: Cloud tag-team", "Gemini and Claude answer, with your own keys.", "switch_pathway_cloud")
    if (stop == CloudStop.OfflineMode) {
        Gap(6.dp)
        Note("Offline mode is on and stops the cloud anyway.", color = WarningOrange)
    }
    Gap(12.dp)
    @Composable
    fun Choice(choice: Team, modifier: Modifier) = Choice(choice.label, choice == team, { pathways.team = choice }, modifier.testTag("team_${choice.name}"))
    // On a narrow phone with large text, three do not fit next to each other.
    if (LocalConfiguration.current.screenWidthDp < 330 * LocalDensity.current.fontScale) {
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (choice in Team.entries) Choice(choice, Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (choice in Team.entries) Choice(choice, Modifier.weight(1f))
        }
    }
    Gap(8.dp)
    Note(
        when (team) {
            Team.TagTeam -> "Gemini does the quick work on the keyboard. Claude does chat, scans and second opinions. With only one key saved, that AI does it all."
            Team.GeminiOnly -> "Everything goes to Gemini. Claude gets nothing."
            Team.ClaudeOnly -> "Everything goes to Claude, the quick work too. Gemini gets nothing."
        },
    )
}

@Composable
internal fun LocalPathway(pathways: Pathways, brain: LocalBrain) {
    val isOn by pathways.local.changes.collectAsState(pathways.local.isOn)
    val state by brain.state.collectAsState()
    val scope = rememberCoroutineScope()
    val isThere = state != State.Missing && state != State.Looking
    LaunchedEffect(brain) {
        brain.look()
        // A download goes on without us. Android does not say how far it is then.
        while (brain.state.value == State.Downloading(null)) {
            delay(5_000)
            brain.look()
        }
    }

    SwitchRow(
        "C: On-device AI",
        "Some newer phones carry an AI of their own. With this on, it does the keyboard's rewrites: free, without any network, and your " +
            "text never leaves the phone. Android wants it in front of the app you are writing in, so the keyboard may step aside for a moment.",
        isOn && isThere,
        { pathways.local.isOn = !isOn },
        Modifier.testTag("switch_pathway_local"),
        isEnabled = isThere,
    )
    Gap(10.dp)
    when (val state = state) {
        State.Looking -> Badge("LOOKING...", Mist)
        State.Missing -> Badge("NOT ON THIS PHONE", WarningOrange)
        State.Silent -> Badge("DOES NOT ANSWER RIGHT NOW", WarningOrange)
        State.Ready -> Badge("READY", SuccessGreen)
        is State.Downloading -> Badge("ON ITS WAY" + state.share?.let { ": ${(it * 100).toInt()}%" }.orEmpty(), Gold)
        is State.CanDownload -> {
            Badge("NEEDS A DOWNLOAD", Gold)
            state.problem?.let {
                Gap(8.dp)
                Note(it, color = WarningOrange)
            }
            Gap(12.dp)
            ForgedButton("DOWNLOAD", CarbonGoldForge, { scope.launch { brain.download() } }, Modifier.fillMaxWidth())
            Gap(8.dp)
            Note("Android fetches it from Google. It is big, so use Wi-Fi.")
        }
    }
}

/** One of a few things to choose from. */
@Composable
private fun Choice(text: String, isChosen: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (isChosen) Gold.copy(alpha = 0.16f) else SteelPit)
            .border(if (isChosen) 2.dp else 1.dp, if (isChosen) Gold else SteelEdge, shape)
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        Alignment.Center,
    ) {
        Note(text, color = if (isChosen) Gold else Mist, textAlign = TextAlign.Center)
    }
}
