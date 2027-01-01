package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Pathways
import com.example.debug.DebugDrop
import com.example.debug.DropFolders
import com.example.debug.Handoff
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.text.DateFormat
import java.util.Date

/** Makes the debug drop on demand, and is the way from it to the other apps. */
@Composable
fun DebugCard(viewModel: CompanionViewModel) {
    val context = LocalContext.current
    val handoff = remember { Pathways(context).handoff }
    val canHandOver by handoff.changes.collectAsState(handoff.isOn)
    val drop by viewModel.debugDrop.collectAsState()
    val isChopping by viewModel.isChopping.collectAsState()
    // Whatever the answer is, the drop comes. It only decides about the notification.
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.chopDebugDrop() }

    ForgedCard {
        Heading("DEBUG CHOPPER")
        Gap(8.dp)
        Body(
            "When something breaks: five short text files about the crash, the phone, the workers, the keyboard and the log, plus one zip. " +
                "Keys, mail addresses and numbers that look private are taken out. Read twice before you share, because it knows them only by their form.",
        )
        Gap(14.dp)
        ForgedButton(
            if (isChopping) "CHOPPING..." else "CHOP IT",
            CarbonRedForge,
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) question.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.chopDebugDrop()
            },
            Modifier.fillMaxWidth().testTag("debug_chop"),
            enabled = !isChopping,
        )
        drop?.let {
            Gap(14.dp)
            LatestDrop(it, canHandOver)
        }
        if (canHandOver) {
            Gap(18.dp)
            CardDivider()
            Gap(18.dp)
            Folders(viewModel.dropFolders)
        }
    }
}

@Composable
private fun LatestDrop(drop: DebugDrop.Drop, canHandOver: Boolean) {
    val context = LocalContext.current
    Label("DROP OF ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(drop.time))}", color = SuccessGreen)
    Gap(5.dp)
    if (drop.place != null) Body("It lies in ${drop.place}.") else Body("The phone did not let me save it in a folder. You can still share it.", color = WarningOrange)
    for (handoff in drop.missed) {
        Gap(5.dp)
        Body("The folder for ${handoff.label} did not take the files. Pick it again, or share them.", color = WarningOrange)
    }
    if (!canHandOver) return
    for (handoff in Handoff.entries) {
        Gap(10.dp)
        ForgedButton(
            if (handoff.isInstalled(context)) "SHARE WITH ${handoff.label}" else "SHARE: ${handoff.label} IS NOT HERE",
            SmallSteelForge,
            { context.open { handoff.share(context, drop) } },
            Modifier.fillMaxWidth().testTag("debug_share_${handoff.name}"),
        )
    }
}

@Composable
private fun Folders(folders: DropFolders) {
    Label("DROP FOLDERS")
    Gap(5.dp)
    Body("Pick a folder that another app watches, and each new drop is copied into it by itself. Some cloud apps don't offer theirs here. For those, share instead.")
    for (handoff in Handoff.entries) {
        val inbox = handoff.inbox ?: continue
        var isPicked by remember { mutableStateOf(folders.isPicked(handoff)) }
        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder: Uri? ->
            if (folder != null) {
                folders.pick(handoff, folder)
                isPicked = true
            }
        }
        Gap(14.dp)
        Note(if (isPicked) "${handoff.label}: each drop goes into $inbox." else "${handoff.label}: no folder yet. I make $inbox in the one you pick.")
        Gap(8.dp)
        ForgedButton(
            if (isPicked) "FORGET THE FOLDER" else "PICK A FOLDER",
            SmallSteelForge,
            {
                if (isPicked) {
                    folders.forget(handoff)
                    isPicked = false
                } else {
                    context.tryTo { picker.launch(null) }
                }
            },
            Modifier.fillMaxWidth().testTag("debug_folder_${handoff.name}"),
        )
    }
}

internal fun Context.open(screen: () -> Intent) = tryTo { startActivity(screen()) }

private fun Context.tryTo(open: () -> Unit) {
    try {
        open()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "This phone has no app for that.", Toast.LENGTH_LONG).show()
    }
}
