package com.example.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import com.example.debug.Handoff

/** Takes the question over to the Claude app, which needs no key. It waits there until the user sends it. */
@Composable
fun HandoffButton(question: String) {
    val context = LocalContext.current
    val handoff = remember { Pathways(context).handoff }
    val isOn by handoff.changes.collectAsState(handoff.isOn)
    if (!isOn) return
    Gap(10.dp)
    ForgedButton(
        "ASK THE CLAUDE APP",
        SmallSteelForge,
        {
            val text = if (SavedSwitch.privacy(context).isOn) Scrubber().hide(question) else question
            context.open { Handoff.Claude.ask(context, text) }
        },
        Modifier.fillMaxWidth().testTag("chat_handoff"),
        enabled = question.isNotBlank(),
    )
}
