package com.example.ui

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
import com.example.data.GeminiReply
import com.example.ui.theme.Mist
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** Where the user puts their own Gemini key, which chat and the keyboard need. */
@Composable
fun GeminiKeyCard(viewModel: CompanionViewModel) {
    val hasKey by viewModel.hasGeminiKey.collectAsState()
    val isChecking by viewModel.isCheckingKey.collectAsState()
    val report by viewModel.keyReport.collectAsState()
    var typed by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val browser = LocalUriHandler.current

    ForgedCard(Modifier.ignoresCoveredTaps()) {
        Heading("GEMINI KEY")
        Gap(8.dp)
        Body("The ninja's brain. Chat, scans and the keyboard's AI CORE need your own key from Google.")
        Gap(12.dp)
        when {
            isChecking -> Label("CHECKING THE KEY...", color = Mist)
            hasKey == true -> Label("KEY SAVED", color = SuccessGreen)
            hasKey == false -> Label("NO KEY YET", color = WarningOrange)
        }
        report?.let {
            Gap(5.dp)
            when (it) {
                is GeminiReply.Answer -> Body(it.text, color = SuccessGreen)
                is GeminiReply.Problem -> Body(it.message, color = WarningOrange)
            }
        }
        Gap(14.dp)

        if (hasKey == true) {
            TwoButtons {
                ForgedButton("CHECK KEY", CarbonGoldForge, { viewModel.checkGeminiKey() }, Modifier.weight(1f), enabled = !isChecking)
                ForgedButton("REMOVE KEY", CarbonRedForge, { viewModel.removeGeminiKey() }, Modifier.weight(1f))
            }
        } else {
            ForgedTextField(
                typed,
                { typed = it },
                "Gemini key",
                Modifier.fillMaxWidth().testTag("gemini_key_input"),
                isSecret = true
            )
            Gap(14.dp)
            TwoButtons {
                ForgedButton(
                    if (typed.isBlank()) "PASTE KEY" else "SAVE KEY",
                    CarbonGoldForge,
                    {
                        viewModel.saveGeminiKey(typed.ifBlank { clipboard.getText()?.text.orEmpty() })
                        typed = ""
                    },
                    Modifier.weight(1f)
                )
                // The address is in the text below, for phones without a browser.
                ForgedButton("GET A FREE KEY", SmallSteelForge, { runCatching { browser.openUri("https://$KEY_PAGE") } }, Modifier.weight(1f))
            }
        }
        Gap(14.dp)
        Note(
            "Free at $KEY_PAGE. Your key is encrypted and stays on this phone. " +
                "On Google's free plan, Google may use what you send to improve its products."
        )
    }
}

private const val KEY_PAGE = "aistudio.google.com/apikey"

@Composable
private fun TwoButtons(buttons: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp), content = buttons)
