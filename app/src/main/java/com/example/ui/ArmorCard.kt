package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Protection
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.ui.theme.Mist
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** What protects the user's secrets, and the switches for more of it. */
@Composable
fun ArmorCard() {
    val context = LocalContext.current
    val protection by remember { Vault(context).protections }.collectAsState(null)

    ForgedCard(Modifier.ignoresCoveredTaps()) {
        Heading("APP ARMOR")
        Gap(8.dp)
        Body("Your keys, macros, copied texts and memories are encrypted. This guards the key to them:")
        Gap(10.dp)
        when (protection) {
            Protection.Chip -> Badge("GUARDED BY THE SECURITY CHIP", SuccessGreen)
            Protection.Processor -> Badge("GUARDED BY THE PROCESSOR", SuccessGreen)
            Protection.Software -> Badge("GUARDED BY ANDROID ALONE", WarningOrange)
            null -> Badge("NO SECRETS YET", Mist)
        }
        Gap(18.dp)
        SavedSwitchRow(
            remember { SavedSwitch.screenShield(context) },
            "Stealth screen shield",
            "Screenshots, recordings and the list of recent apps show nothing of this app and its keyboard.",
            "switch_screen_shield",
        )
    }
}

/** A [SwitchRow] for a switch that is saved. */
@Composable
fun SavedSwitchRow(switch: SavedSwitch, name: String, about: String, tag: String) {
    val isOn by switch.changes.collectAsState(switch.isOn)
    SwitchRow(name, about, isOn, { switch.isOn = !isOn }, Modifier.testTag(tag))
}
