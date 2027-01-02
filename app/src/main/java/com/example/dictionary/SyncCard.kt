package com.example.dictionary

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.Body
import com.example.ui.GreenGlassForge
import com.example.ui.CardDivider
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.GreenPlateForge
import com.example.ui.Heading
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SmallSteelForge
import com.example.ui.SwitchRow
import com.example.ui.theme.Mist
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** Something that the user is told, and whether it is good news. */
private class News(val text: String, val isGood: Boolean)

/** Shares the dictionary with the user's computer, as a file in a folder that is the same on both. */
@Composable
internal fun SyncCard(book: Book) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sync = remember { DictionarySync(context) }
    val isAutomatic by sync.isAutomatic.changes.collectAsStateWithLifecycle(sync.isAutomatic.isOn)
    var names by remember { mutableStateOf(SyncPlace.entries.associateWith(sync::nameOf)) }
    var isBusy by remember { mutableStateOf(false) }
    var news by remember { mutableStateOf(emptyList<News>()) }
    var last by remember { mutableStateOf(sync.lastSync) }
    val hasFolder = names.values.any { it != null }

    ForgedCard {
        Heading("YOUR COMPUTER")
        Gap(8.dp)
        Body("Puts your words into a file that Claude and Gemini on your computer can read and add to. What they add comes back here with the next sync.")
        Gap(8.dp)
        val private = book.entries.count(Entry::isPrivate)
        Note(
            when (private) {
                0 -> "Nothing is held back right now. "
                1 -> "1 word with something private in it stays on this phone. "
                else -> "$private words with something private in them stay on this phone. "
            } +
                "I notice numbers, addresses and keys, but not the names of people. Edit those and keep them on this phone.",
            Modifier.testTag("sync_private"),
        )

        for (place in SyncPlace.entries) {
            val name = names[place]
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder: Uri? ->
                if (folder != null) {
                    news = if (sync.pick(place, folder)) emptyList() else listOf(News("Android does not let me keep that folder. Pick another one.", isGood = false))
                    names = SyncPlace.entries.associateWith(sync::nameOf)
                }
            }
            Gap(16.dp)
            CardDivider()
            Gap(14.dp)
            Label(place.label)
            Gap(3.dp)
            Note(if (name == null) place.about else "Goes into: $name.", Modifier.testTag("sync_folder_${place.name}"), if (name == null) Mist else SuccessGreen)
            Gap(10.dp)
            ForgedButton(
                if (name == null) "PICK THE FOLDER" else "FORGET THE FOLDER", SmallSteelForge,
                {
                    if (name != null) {
                        sync.forget(place)
                        names = SyncPlace.entries.associateWith(sync::nameOf)
                    } else {
                        try {
                            picker.launch(null)
                        } catch (_: ActivityNotFoundException) {
                            news = listOf(News("This phone has no folder picker. Use SHARE instead.", isGood = false))
                        }
                    }
                },
                Modifier.fillMaxWidth().testTag("sync_pick_${place.name}"),
            )
        }
        Gap(12.dp)
        Note("Android does not always offer the folder of a cloud app here, above all not the one of Google Drive. Then pick a folder on the phone that a sync app takes care of, or tap SHARE and choose Drive.")

        Gap(16.dp)
        CardDivider()
        Gap(14.dp)
        SwitchRow("Sync by itself", "A few minutes after the dictionary has changed. Not while offline mode or the incognito shield is on.", isAutomatic, { sync.isAutomatic.isOn = !isAutomatic }, Modifier.testTag("sync_automatic"))
        for (one in news) {
            Gap(10.dp)
            Note(one.text, Modifier.testTag("sync_news"), if (one.isGood) SuccessGreen else WarningOrange)
        }
        if (last > 0) {
            Gap(10.dp)
            Note("Last sync: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last))}")
        }
        Gap(14.dp)
        ForgedButton(
            if (isBusy) "SYNCING..." else "SYNC NOW", GreenPlateForge,
            {
                isBusy = true
                scope.launch {
                    news = when {
                        sync.stop != null -> listOf(News(sync.stop.orEmpty(), isGood = false))
                        else -> sync.sync().map { (place, result) -> say(place, result) }
                    }
                    last = sync.lastSync
                    isBusy = false
                }
            },
            Modifier.fillMaxWidth().testTag("sync_now"), enabled = hasFolder && !isBusy,
        )
        Gap(10.dp)
        ForgedButton(
            "SHARE THE FILE", GreenGlassForge,
            { scope.launch { if (!sync.share()) news = listOf(News("No app on this phone takes that.", isGood = false)) } },
            Modifier.fillMaxWidth().testTag("sync_share"),
        )
    }
}

private fun say(place: SyncPlace, result: SyncResult): News {
    val folder = place.label.lowercase().replaceFirstChar(Char::uppercase).replace("google", "Google")
    return when (result) {
        SyncResult.Written -> News("$folder: done. The file is up to date.", isGood = true)
        SyncResult.Same -> News("$folder: nothing new on either side.", isGood = true)
        SyncResult.Repaired -> News("$folder: the old file was damaged. I kept it under another name and wrote a new one.", isGood = true)
        SyncResult.TooNew -> News("$folder: the file comes from a newer version of this app. Update the app, then sync again.", isGood = false)
        SyncResult.Failed -> News("$folder: it did not take the file. Forget the folder and pick it again, or tap SHARE.", isGood = false)
    }
}
