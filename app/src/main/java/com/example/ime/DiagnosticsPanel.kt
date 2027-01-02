package com.example.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Debug
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.Internet
import com.example.data.LocalFacts
import com.example.data.Pathways
import com.example.data.Vault
import com.example.data.Vpn
import com.example.ears.Unread

/** Facts for whoever builds on the keyboard or hunts a bug in it. No text from the field is in them. */
internal suspend fun diagnose(context: Context, keyboard: Keyboard): List<String> {
    val typist = keyboard.typist
    val field = typist?.field
    val memory = Runtime.getRuntime().run { (totalMemory() - freeMemory()) / 1_048_576 }
    return listOf(
        "Ninja Seek ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${if (BuildConfig.DEBUG) "debug" else "release"}",
        "${Build.MANUFACTURER} ${Build.MODEL}, ${LocalFacts(context).line(null)}, API ${Build.VERSION.SDK_INT}",
        "Screen: ${context.resources.configuration.run { "$screenWidthDp x $screenHeightDp dp, density $densityDpi, text x$fontScale" }}",
        "",
        "App of the field: ${field?.app.orEmpty().ifEmpty { "none" }}",
        "Kind: " + listOfNotNull(
            if (field?.isPassword == true) "password" else null, if (field?.isPrivate == true) "private" else null, if (field?.isEmail == true) "email" else null, if (field?.isWebAddress == true) "address" else null,
            if (field?.wantsNumbers == true) "numbers" else null, if (field?.hasWords == true) "words" else null, if (field?.isMultiLine == true) "several lines" else null, if (field?.isBareKeys == true) "bare keys" else null,
        ).joinToString(", ").ifEmpty { "plain" },
        "Enter does: ${field?.enterLabel ?: field?.enterAction ?: "a new line"}",
        "Takes pictures: ${typist?.takes("image/png") == true}",
        "",
        "Internet: ${if (Internet(context).isReachable) "yes" else "no"}, VPN: ${if (Vpn(context).isOn) "on" else "off"}",
        "Cloud: ${Pathways(context).cloudStop?.reason ?: "open"}",
        "Vault: ${Vault(context).protection()?.name ?: "empty"}",
        "Notifications: ${if (Unread.isAllowed(context)) "allowed" else "not allowed"}",
        "Memory: $memory MB for the app, ${Debug.getNativeHeapAllocatedSize() / 1_048_576} MB for its engines",
    )
}

@Composable
internal fun DiagnosticsPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val context = LocalContext.current
    val lines by produceState(emptyList<String>(), keyboard.typist) { value = diagnose(context, keyboard) }
    Column(modifier) {
        PanelText(lines.joinToString("\n"), look, Modifier.weight(1f).fillMaxWidth().padding(3.dp).then(look.pane()).fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp).testTag("diagnostics"))
        PanelKeys {
            PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
            PanelKey("COPY", look, { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnostics", lines.joinToString("\n"))) }, Modifier.weight(1f).fillMaxHeight())
            PanelKey("DEBUG DROP", look, keyboard::makeDebugDrop, Modifier.weight(1.5f).fillMaxHeight())
        }
    }
}
