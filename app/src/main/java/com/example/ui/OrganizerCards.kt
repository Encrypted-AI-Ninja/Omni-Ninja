package com.example.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.debug.Handoff
import com.example.files.Desk
import com.example.files.Locked
import com.example.files.Project
import com.example.files.Projects
import com.example.files.Sister
import com.example.files.Stage
import com.example.grab.Catch
import com.example.grab.Catches
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** The user's projects and the words that point to them. */
@Composable
internal fun ProjectsCard(desk: Desk) {
    val scope = rememberCoroutineScope()
    val all by desk.projects.all.collectAsState(emptyList())
    val stage by desk.stage.collectAsState()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var isNew by rememberSaveable { mutableStateOf(false) }
    var hasChanged by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun work(change: suspend () -> String?) {
        scope.launch {
            problem = change()
            if (problem == null) {
                open = null
                isNew = false
                hasChanged = true
                desk.projectsChanged()
            }
        }
    }

    ForgedCard {
        Heading("YOUR PROJECTS")
        Gap(8.dp)
        Body("A file goes to a project if one of its words is in the name or in the text of the file. Private ones never share a folder with anything else.")
        problem?.let {
            Gap(8.dp)
            Note(it, Modifier.testTag("project_problem"), color = WarningOrange)
        }
        for (project in all) {
            Gap(12.dp)
            ForgedButton(
                project.name + if (project.isSensitive) " (private)" else "", SmallSteelForge,
                {
                    open = project.name.takeIf { it != open }
                    isNew = false
                },
                Modifier.fillMaxWidth().testTag("project_${project.folder}"), wraps = true,
            )
            if (open == project.name) {
                Gap(8.dp)
                ProjectBox(project, { work { desk.projects.save(it, project) } }, { work { desk.projects.delete(project) } })
            }
        }
        Gap(14.dp)
        ForgedButton(if (isNew) "NEVER MIND" else "ADD A PROJECT", GreenGlassForge, { isNew = !isNew; open = null }, Modifier.fillMaxWidth().testTag("project_new"))
        if (isNew) {
            Gap(8.dp)
            ProjectBox(Project("", emptyList(), isSensitive = false), { work { desk.projects.save(it) } }, null)
        }
        if (all.isNotEmpty() && Projects.BUILT_IN.any { one -> all.none { it.folder.equals(one.folder, ignoreCase = true) } }) {
            Gap(9.dp)
            ForgedButton("BRING THE BUILT-IN ONES BACK", SmallSteelForge, { work { desk.projects.bringBack() } }, Modifier.fillMaxWidth().testTag("project_back"), wraps = true)
        }
        if (hasChanged && stage is Stage.Ready) {
            Gap(12.dp)
            Note("You have changed your projects. I can look at the files once more. What you have changed in the plan by hand is lost then.", color = WarningOrange)
            Gap(8.dp)
            val context = LocalContext.current
            val files = (stage as Stage.Ready).plan.items.map { it.from }
            ForgedButton(
                "LOOK AT THEM AGAIN", GreenGlassForge,
                {
                    hasChanged = false
                    com.example.files.ForensicOrganizerWorker.start(context, files) { it.readAgain() }
                },
                Modifier.fillMaxWidth().testTag("project_read_again"), wraps = true,
            )
        }
    }
}

@Composable
private fun ProjectBox(project: Project, onSave: (Project) -> Unit, onDelete: (() -> Unit)?) {
    var name by rememberSaveable(project.name) { mutableStateOf(project.name) }
    var words by rememberSaveable(project.name) { mutableStateOf(project.words.joinToString(", ")) }
    var isPrivate by rememberSaveable(project.name) { mutableStateOf(project.isSensitive) }
    SunkenBox {
        ForgedTextField(name, { name = it }, "Name", Modifier.fillMaxWidth().testTag("project_name"))
        Gap(8.dp)
        ForgedTextField(words, { words = it }, "Words, with commas between them", Modifier.fillMaxWidth().testTag("project_words"))
        Gap(10.dp)
        SwitchRow("Private", "Keeps it apart from everything else. No brain in the cloud is asked about it.", isPrivate, { isPrivate = !isPrivate }, Modifier.testTag("project_private"))
        Gap(10.dp)
        ForgedButton("SAVE", GreenGlassForge, { onSave(project.copy(name = name, words = words.split(',', '\n'), isSensitive = isPrivate)) }, Modifier.fillMaxWidth().testTag("project_save"))
        if (onDelete != null) {
            Gap(9.dp)
            SureButton("DELETE THE PROJECT", "Its files stay where they are. I only forget its name and its words.", "YES, DELETE IT", onDelete, "project_delete")
        }
    }
}

/** Whether a brain in the cloud may help with what is unclear. */
@Composable
internal fun BrainCard(desk: Desk) = ForgedCard {
    SavedSwitchRow(
        desk.asksBrain, "Ask a brain when it is unclear",
        "For files that fit no project, a brain in the cloud sees the name and a few words from the text, never the file. I don't ask about private projects, money, health, the law or your family. Off means that everything stays on this phone.",
        "organizer_brain",
    )
}

/** The way from a finished folder to a drive in the cloud. */
@Composable
internal fun SendCard(desk: Desk, folders: List<Sister>, zip: Catch?, start: Starter) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var showsAll by rememberSaveable { mutableStateOf(false) }

    ForgedCard {
        Heading("SEND A FOLDER")
        Gap(8.dp)
        Body("Android does not show me the folders inside of Google Drive or Proton Drive. So I hand one finished folder at a time over to them, and no loose file gets lost there.")
        if (zip != null) {
            Gap(14.dp)
            Label("${zip.name} is ready.", Modifier.testTag("send_ready"), color = SuccessGreen)
            Gap(8.dp)
            Drives { app ->
                send(context, listOf(zip), app)
                desk.parcelIsSent()
            }
        }
        for (folder in if (showsAll) folders else folders.take(FEW)) {
            Gap(12.dp)
            ForgedButton(folder.title, SmallSteelForge, { open = folder.folder.takeIf { it != open } }, Modifier.fillMaxWidth().testTag("send_${folder.folder}"), wraps = true)
            if (open == folder.folder) {
                Gap(8.dp)
                SunkenBox {
                    if (folder.isPrivate) {
                        Note("This folder is private. Send it only to a drive that nobody else can open.", Modifier.testTag("send_private"), color = WarningOrange)
                        Gap(10.dp)
                    }
                    ForgedButton("PACK IT INTO ONE ZIP", GreenGlassForge, { open = null; start(emptyList()) { it.pack(folder) } }, Modifier.fillMaxWidth().testTag("send_zip"), wraps = true)
                    Gap(6.dp)
                    Note("The best way: it arrives as one file with the name of this folder.")
                    Gap(12.dp)
                    Label("Or send the files one by one")
                    Gap(4.dp)
                    Note("The drive asks where to put them. Make a folder there first, or they lie around loose.")
                    Gap(8.dp)
                    Drives { app -> scope.launch { desk.filesOf(folder).let { files -> if (files.isEmpty()) Toast.makeText(context, "That folder is empty.", Toast.LENGTH_LONG).show() else send(context, files, app) } } }
                }
            }
        }
        if (folders.size > FEW) {
            Gap(12.dp)
            ForgedButton(if (showsAll) "SHOW LESS" else "SHOW ALL ${folders.size} FOLDERS", SmallSteelForge, { showsAll = !showsAll }, Modifier.fillMaxWidth().testTag("send_all"), wraps = true)
        }
    }
}

@Composable
private fun Drives(onSend: (String?) -> Unit) {
    for (drive in listOf(Handoff.ProtonDrive, Handoff.GoogleDrive)) {
        ForgedButton(drive.label, GreenGlassForge, { onSend(drive.app) }, Modifier.fillMaxWidth().testTag("send_to_${drive.name}"))
        Gap(9.dp)
    }
    ForgedButton("ANOTHER APP", SmallSteelForge, { onSend(null) }, Modifier.fillMaxWidth().testTag("send_to_other"))
}

private fun send(context: Context, files: List<Catch>, app: String?) {
    val isSent = try {
        Catches.share(context, files, app)
    } catch (_: RuntimeException) {
        false // Too many for one message, or the other app takes none.
    }
    if (!isSent) Toast.makeText(context, "That did not work. Please send it as a zip.", Toast.LENGTH_LONG).show()
}

/** Files with secrets, locked up in the vault. */
@Composable
internal fun QuarantineCard(desk: Desk, all: List<Locked>) {
    ForgedCard(Modifier.testTag("quarantine"), edge = WarningOrange) {
        Heading("QUARANTINE", color = WarningOrange)
        Gap(8.dp)
        Body("These files hold secrets. I keep them encrypted, and only this phone can open them. They do not move to a new phone. Take them out before you change phones or remove this app.")
        for (locked in all) {
            Gap(14.dp)
            CardDivider()
            Gap(14.dp)
            LockedFile(desk, locked)
        }
    }
}

@Composable
private fun LockedFile(desk: Desk, locked: Locked) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var news by remember(locked.id) { mutableStateOf<String?>(null) }
    val place = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Catches.typeOf(locked.name))) { place ->
        if (place != null) scope.launch { news = desk.quarantine.restore(locked, place.toString()) }
    }
    Label(locked.name)
    Gap(3.dp)
    Note("${locked.why}. Locked up on ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(locked.time))}.")
    news?.let { Note(it, Modifier.testTag("quarantine_news"), color = WarningOrange) }
    if (locked.isOriginalThere) {
        Gap(4.dp)
        Note("The open original still lies where it was. Anybody who has your phone can read it.", color = WarningOrange)
        Gap(9.dp)
        SureButton("TAKE THE OPEN ORIGINAL AWAY", "I compare it with the locked copy once more and then delete the original.", "YES, DELETE THE ORIGINAL", { scope.launch { news = desk.quarantine.removeOriginal(locked) } }, "quarantine_original")
    }
    Gap(9.dp)
    ForgedButton(
        "TAKE IT OUT AGAIN", SmallSteelForge,
        {
            try {
                place.launch(locked.name)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "This phone has no app for that.", Toast.LENGTH_LONG).show()
            }
        },
        Modifier.fillMaxWidth().testTag("quarantine_restore"), wraps = true,
    )
    Gap(9.dp)
    SureButton(
        "DELETE IT FOR GOOD",
        if (locked.isOriginalThere) "I delete the locked copy. The open original stays where it is." else "This is the only copy that I know of. Nobody can bring it back.",
        "YES, DELETE IT", { scope.launch { desk.quarantine.delete(locked) } }, "quarantine_delete",
    )
}
