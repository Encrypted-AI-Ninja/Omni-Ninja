package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.files.Chore
import com.example.files.Desk
import com.example.files.Errand
import com.example.files.ForensicOrganizerWorker
import com.example.files.Locked
import com.example.files.PhoneStorage
import com.example.files.Radar
import com.example.files.Run
import com.example.files.Sister
import com.example.files.Stage
import com.example.files.Step
import com.example.files.Wish
import com.example.files.maySeeAllFiles
import com.example.files.summary
import com.example.grab.Catch
import com.example.grab.ManyDownloadsFirst
import com.example.ui.theme.Jade
import com.example.ui.theme.Night
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SteelPit
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The organizer's screen: pick, look at the plan, sort. The work itself goes on without it.
 *
 * @param wish what to do right away, such as the files that another app shares
 */
@Composable
internal fun OrganizerPage(desk: Desk, wish: Wish?, onGranted: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stage by desk.stage.collectAsState()
    val news by desk.news.collectAsState()
    val last by desk.last.collectAsState()
    val radar = remember { Radar(context) }
    // Counts the returns from Android's settings and pickers, after which other things can be true.
    var visit by remember { mutableIntStateOf(0) }
    var isMove by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val locked by desk.quarantine.all.collectAsState(emptyList())
    val parcel by desk.parcel.collectAsState()
    val target by desk.target.changes.collectAsState("")
    var folders by remember { mutableStateOf(emptyList<Sister>()) }
    // After a sorting there are new ones.
    LaunchedEffect(target, visit, stage::class) { if (!desk.isBusy) folders = desk.folders() }

    fun take(files: List<String>) {
        if (files.isEmpty()) return
        if (!ForensicOrganizerWorker.start(context, files) { it.read(files) }) context.say(NOT_NOW)
    }

    val files = rememberLauncherForActivityResult(ManyDownloadsFirst()) { picked ->
        scope.launch {
            val addresses = addressesOf(picked)
            desk.grants.take(addresses)
            take(addresses)
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { picked -> scope.launch { take(addressesOf(picked)) } }

    fun takeDownloads() {
        scope.launch {
            val waiting = radar.look()
            if (waiting.isNullOrEmpty()) context.say(if (waiting == null) "I can't see Downloads yet." else "There is nothing to sort in Downloads.") else take(waiting.map { it.path })
        }
    }

    LaunchedEffect(Unit) { desk.lookBack() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        visit++
        ForensicOrganizerWorker.seen(context)
    }
    LaunchedEffect(wish) {
        if (wish == null) return@LaunchedEffect
        onGranted()
        if (desk.isBusy) return@LaunchedEffect context.say("One after another. I am still at work.")
        when (wish) {
            Wish.Pick -> context.tryToOpen { files.launch(arrayOf("*/*")) }
            Wish.Downloads -> takeDownloads()
            // In the scope of the screen: a wish that was granted ends this effect.
            is Wish.Take -> if (wish.files.isEmpty()) context.say("There was no file in it that I can sort.") else scope.launch { take(addressesOf(wish.files)) }
        }
    }
    LaunchedEffect(stage::class) { list.scrollToItem(0) }

    val start = rememberStarter()
    val plan = (stage as? Stage.Ready)?.plan

    Wear(Look.Glass) {
        Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing).ignoresCoveredTaps()) {
            // The plan stays on the desk: a wrong swipe must not cost the minutes it took to read all files.
            Bar(if (plan != null) "THE PLAN" else "FORENSIC ORGANIZER", onClose)
            LazyColumn(Modifier.weight(1f).testTag("organizer_list"), list, PaddingValues(horizontal = 14.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                news?.let { item("news") { ForgedCard(edge = WarningOrange) { Body(it, Modifier.testTag("organizer_news").semantics { liveRegion = LiveRegionMode.Polite }, color = WarningOrange) } } }
                when (val now = stage) {
                    Stage.Empty -> {
                        last?.let { item("last") { LastCard(desk, it, start) } }
                        item("pick") { PickCard(radar, visit, { context.tryToOpen { files.launch(arrayOf("*/*")) } }, { context.tryToOpen { photos.launch(PickVisualMediaRequest(ImageAndVideo)) } }, ::takeDownloads) }
                        item("target") { TargetCard(desk, visit) }
                        settings(desk, folders, parcel, locked, start)
                    }
                    is Stage.Reading -> item("reading") { ReadingCard(now) }
                    is Stage.Ready -> {
                        plan(desk, now, isMove) { isMove = it }
                        item("target") { TargetCard(desk, visit) }
                        item("more") { MoreCard({ context.tryToOpen { files.launch(arrayOf("*/*")) } }, { context.tryToOpen { photos.launch(PickVisualMediaRequest(ImageAndVideo)) } }) }
                        item("projects") { ProjectsCard(desk) }
                        item("brain") { BrainCard(desk) }
                        item("away") { ForgedCard { SureButton("THROW THIS PLAN AWAY", "Nothing happens to your files. I only forget the plan.", "YES, FORGET THE PLAN", desk::clear, "plan_away") } }
                    }
                    is Stage.Working -> item("working") { WorkingCard(now) }
                    is Stage.Done -> {
                        item("done") { DoneCard(desk, now, last, start) }
                        settings(desk, folders, parcel, locked, start)
                    }
                }
            }
            if (plan != null) SortButton(desk, plan.chosen.size + plan.secrets.size, isMove, visit) { start(plan.items.map { it.from }) { it.sort(isMove) } }
        }
    }
}

/** What is there as long as no plan is open. */
private fun LazyListScope.settings(desk: Desk, folders: List<Sister>, parcel: Catch?, locked: List<Locked>, start: Starter) {
    if (folders.isNotEmpty() || parcel != null) item("send") { SendCard(desk, folders, parcel, start) }
    if (locked.isNotEmpty()) item("quarantine") { QuarantineCard(desk, locked) }
    item("projects") { ProjectsCard(desk) }
    item("brain") { BrainCard(desk) }
}

private const val NOT_NOW = "Android does not let me start right now. Please tap once more."

private fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

private fun Context.tryToOpen(open: () -> Unit) = try {
    open()
} catch (_: ActivityNotFoundException) {
    say("This phone has no app for that.")
}

private suspend fun addressesOf(files: List<Uri>): List<String> = withContext(Dispatchers.IO) { files.map(PhoneStorage::addressOf) }

/** Starts long work on these files, after the question for notifications. Whatever the answer is, the work starts. */
internal typealias Starter = (files: List<String>, work: suspend (Desk) -> Unit) -> Unit

@Composable
private fun rememberStarter(): Starter {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<Pair<List<String>, suspend (Desk) -> Unit>?>(null) }
    fun go(files: List<String>, work: suspend (Desk) -> Unit) {
        if (!ForensicOrganizerWorker.start(context, files, work)) context.say(NOT_NOW)
    }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        waiting?.let { (files, work) -> go(files, work) }
        waiting = null
    }
    return { files, work ->
        val asks = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (asks) {
            waiting = files to work
            question.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            go(files, work)
        }
    }
}

@Composable
private fun Bar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF1E2124)).heightIn(min = 58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.testTag("organizer_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Jade) }
        Heading(title, Modifier.padding(horizontal = 6.dp).shrinkToFit().semantics { heading() })
    }
}

@Composable
private fun PickCard(radar: Radar, visit: Int, onFiles: () -> Unit, onPhotos: () -> Unit, onDownloads: () -> Unit) {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<Int?>(null) }
    var maySee by remember { mutableStateOf(radar.maySee) }
    LaunchedEffect(visit) {
        maySee = radar.maySee
        waiting = radar.look()?.size
    }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { maySee = it }

    ForgedCard {
        Heading("SORT MANY FILES")
        Gap(8.dp)
        Body("Pick 50, 60 or more at once. I look at each of them and show you a plan. Nothing happens to your files before you tap SORT NOW.")
        Gap(16.dp)
        ForgedButton("PICK FILES", GreenPlateForge, onFiles, Modifier.fillMaxWidth().testTag("organizer_files"))
        Gap(8.dp)
        Note("In Android's list, hold your finger on the first file. Then tap the others.")
        Gap(14.dp)
        ForgedButton("PICK PHOTOS AND VIDEOS", GreenGlassForge, onPhotos, Modifier.fillMaxWidth().testTag("organizer_photos"), wraps = true)
        Gap(8.dp)
        Note("Android hides the names of photos in there, and I can only copy them. To move them, or to sort by name, use PICK FILES.")
        Gap(14.dp)
        if (maySee) {
            ForgedButton(if (waiting == null) "TAKE ALL OF DOWNLOADS" else "TAKE ALL $waiting FROM DOWNLOADS", GreenGlassForge, onDownloads, Modifier.fillMaxWidth().testTag("organizer_downloads"), enabled = waiting != 0, wraps = true)
        } else {
            ForgedButton(
                "LET ME SEE DOWNLOADS", GreenGlassForge,
                { radar.permissionPage()?.let { page -> context.open { page } } ?: question.launch(Manifest.permission.READ_EXTERNAL_STORAGE) },
                Modifier.fillMaxWidth().testTag("organizer_allow"), wraps = true,
            )
            Gap(8.dp)
            Note(ALL_FILES)
        }
    }
}

/** What access to all files is for, in plain words. */
internal const val ALL_FILES =
    "Android opens a page with one switch: access to all files. With it I can take everything in Downloads without picking, and put the folders into Documents. I look at nothing else. You can switch it off again at any time."

@Composable
private fun MoreCard(onFiles: () -> Unit, onPhotos: () -> Unit) = ForgedCard {
    Heading("ADD MORE FILES")
    Gap(12.dp)
    ForgedButton("PICK FILES", SmallSteelForge, onFiles, Modifier.fillMaxWidth().testTag("organizer_files"))
    Gap(9.dp)
    ForgedButton("PICK PHOTOS AND VIDEOS", SmallSteelForge, onPhotos, Modifier.fillMaxWidth().testTag("organizer_photos"), wraps = true)
}

@Composable
private fun TargetCard(desk: Desk, visit: Int) {
    val context = LocalContext.current
    val picked by desk.target.changes.collectAsState("")
    var name by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(picked, visit) { name = withContext(Dispatchers.IO) { desk.target.name() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null && !desk.target.pick(folder)) context.say("That app does not let me into the folder for good. Please pick another one.")
    }

    ForgedCard(edge = if (name == null) WarningOrange else SteelEdge) {
        Heading("WHERE THE FOLDERS GO")
        Gap(8.dp)
        Body(name?.let { "$it." } ?: "Pick a folder first. I make the new folders in it.", Modifier.testTag("organizer_target"), color = if (name == null) WarningOrange else Color.White)
        Gap(12.dp)
        ForgedButton(if (name == null) "PICK A FOLDER" else "PICK ANOTHER FOLDER", if (name == null) GreenGlassForge else SmallSteelForge, { context.tryToOpen { picker.launch(null) } }, Modifier.fillMaxWidth().testTag("organizer_pick_target"), wraps = true)
        if (picked.isNotEmpty() && remember(visit) { maySeeAllFiles() }) {
            Gap(9.dp)
            ForgedButton("USE DOCUMENTS", SmallSteelForge, { desk.target.forget() }, Modifier.fillMaxWidth().testTag("organizer_forget_target"))
        }
        Gap(8.dp)
        Note("Android closes Downloads itself and the whole storage to this. A new folder in Documents is a good place. Folders of other apps work too, if they stand in the list.")
    }
}

// --- While it works ---

@Composable
private fun ReadingCard(stage: Stage.Reading) = ForgedCard {
    Heading("LOOKING AT YOUR FILES")
    Gap(10.dp)
    Body("File ${(stage.done + 1).coerceAtMost(stage.of)} of ${stage.of}", Modifier.testTag("organizer_progress"))
    Gap(10.dp)
    Track(stage.done.toFloat() / stage.of.coerceAtLeast(1))
    Gap(10.dp)
    Note("I read the words in pictures and papers here on the phone. That takes a few seconds for each. You can close the screen.")
    StopButton()
}

@Composable
private fun WorkingCard(stage: Stage.Working) = ForgedCard {
    Heading(stage.chore.label)
    Gap(10.dp)
    stage.progress.run { Body(if (of == 0) "Getting ready..." else "File ${(done + 1).coerceAtMost(of)} of $of", Modifier.testTag("organizer_progress")) }
    Gap(10.dp)
    Track(stage.progress.share)
    Gap(10.dp)
    Note("You can close the screen or use another app. The notification shows how far I am.")
    StopButton()
}

@Composable
private fun StopButton() {
    val context = LocalContext.current
    Gap(14.dp)
    ForgedButton("STOP", RedGlassForge, { ForensicOrganizerWorker.stop(context) }, Modifier.fillMaxWidth().testTag("organizer_stop"))
}

@Composable
private fun Track(share: Float) {
    Box(
        Modifier.fillMaxWidth().height(14.dp).background(SteelPit).semantics {
            contentDescription = "How far it is"
            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(share, 0f..1f)
        },
    ) { Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(14.dp).background(Jade)) }
}

// --- Afterwards ---

/** A sorting from an earlier time: it can go on or be undone. */
@Composable
private fun LastCard(desk: Desk, run: Run, start: Starter) {
    val scope = rememberCoroutineScope()
    val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(run.time))
    val done = run.errands.count { it.isSafe || it.step == Step.Locked }
    ForgedCard(edge = if (run.isDone) SteelEdge else WarningOrange) {
        Heading(if (run.isDone) "YOUR LAST SORTING" else "A SORTING WAS INTERRUPTED", color = if (run.isDone) Jade else WarningOrange)
        Gap(8.dp)
        Body(if (run.isDone) "$done files on $time." else "$done of ${run.errands.size} files are done. Nothing is lost.", Modifier.testTag("organizer_last"))
        if (!run.isDone) {
            Gap(12.dp)
            ForgedButton("GO ON", GreenPlateForge, { start(run.errands.map { it.from }) { it.goOn() } }, Modifier.fillMaxWidth().testTag("organizer_go_on"))
        }
        Gap(10.dp)
        UndoButton(run, start)
        Gap(10.dp)
        ForgedButton(if (run.isDone) "IT IS FINE AS IT IS" else "LEAVE IT AS IT IS", SmallSteelForge, { scope.launch { desk.forgetLast() } }, Modifier.fillMaxWidth().testTag("organizer_forget"), wraps = true)
        Gap(8.dp)
        Note("I can undo only the last sorting. After that tap, or with the next sorting, this one is final.")
    }
}

@Composable
private fun UndoButton(run: Run, start: Starter) = SureButton(
    "UNDO IT",
    if (run.errands.any { it.isOriginalGone }) "I bring the originals back and take the sorted ones away. Files that you have changed since then stay." else "I take the copies away. Your originals are where they always were.",
    "YES, UNDO IT", { start(emptyList()) { it.undo() } }, "organizer_undo", GreenGlassForge,
)

@Composable
private fun DoneCard(desk: Desk, stage: Stage.Done, last: Run?, start: Starter) {
    val run = stage.run
    val troubles = run.errands.filter { it.problem != null }
    ForgedCard(edge = if (stage.problem != null || troubles.isNotEmpty()) WarningOrange else SuccessGreen) {
        Heading(if (stage.chore == Chore.Undo) (if (stage.problem == null) "YOUR FILES ARE BACK" else "NOT EVERYTHING IS BACK") else if (run.isDone) "DONE" else "NOT FINISHED", color = if (stage.problem == null) SuccessGreen else WarningOrange)
        Gap(8.dp)
        Body(summary(stage), Modifier.testTag("organizer_summary").semantics { liveRegion = LiveRegionMode.Polite })
        if (troubles.isNotEmpty()) {
            Gap(12.dp)
            Troubles(troubles)
        }
        if (last != null && !last.isDone) {
            Gap(12.dp)
            ForgedButton("GO ON", GreenPlateForge, { start(last.errands.map { it.from }) { it.goOn() } }, Modifier.fillMaxWidth().testTag("organizer_go_on"))
        }
        Gap(12.dp)
        ForgedButton("SORT MORE FILES", GreenGlassForge, desk::clear, Modifier.fillMaxWidth().testTag("organizer_again"), wraps = true)
        if (last != null) {
            Gap(10.dp)
            UndoButton(last, start)
        }
        val open = last?.errands.orEmpty().count { it.isSafe && !it.isOriginalGone }
        if (last != null && last.isDone && open > 0) {
            Gap(10.dp)
            SureButton(
                if (last.isMove) "TRY AGAIN TO TAKE $open ORIGINALS AWAY" else "TAKE THE ${if (open == 1) "ORIGINAL" else "$open ORIGINALS"} AWAY",
                "I compare each copy with its original once more and then delete the original. You can still undo it.",
                "YES, DELETE THE ORIGINALS", { start(last.errands.map { it.from }) { it.clearOriginals() } }, "organizer_clear",
            )
        }
    }
}

@Composable
private fun Troubles(all: List<Errand>) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    SunkenBox(Modifier.testTag("organizer_troubles")) {
        for ((i, errand) in (if (showsAll) all else all.take(FEW)).withIndex()) {
            if (i > 0) Gap(10.dp)
            Note(errand.name, color = Color.White)
            Note(errand.problem.orEmpty(), color = WarningOrange)
        }
        if (all.size > FEW && !showsAll) TextAction("SHOW ALL ${all.size}", { showsAll = true })
    }
}

/** How many lines of a list are shown at first. */
internal const val FEW = 4

@Composable
private fun SortButton(desk: Desk, count: Int, isMove: Boolean, visit: Int, onSort: () -> Unit) {
    val picked by desk.target.changes.collectAsState("")
    val hasTarget = remember(picked, visit) { desk.target.address != null }
    Box(Modifier.fillMaxWidth().background(Color(0xFF1E2124)).padding(horizontal = 14.dp, vertical = 8.dp)) {
        ForgedButton(
            when {
                !hasTarget -> "PICK A FOLDER FIRST"
                count == 0 -> "NO FILE IS CHOSEN"
                else -> "SORT NOW: ${if (isMove) "MOVE" else "COPY"} ${if (count == 1) "1 FILE" else "$count FILES"}"
            },
            if (isMove) RedPlateForge else GreenPlateForge, onSort, Modifier.fillMaxWidth().testTag("organizer_sort"), enabled = hasTarget && count > 0, wraps = true,
        )
    }
}

/** For what the user may regret: the first tap asks, and the second one does it. */
@Composable
internal fun SureButton(label: String, question: String, yes: String, onYes: () -> Unit, tag: String, forge: Forge = RedGlassForge) {
    var asks by remember { mutableStateOf(false) }
    if (!asks) {
        ForgedButton(label, forge, { asks = true }, Modifier.fillMaxWidth().testTag(tag), wraps = true)
        return
    }
    SunkenBox(edge = WarningOrange) {
        Body(question, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Gap(12.dp)
        ForgedButton(
            yes, RedGlassForge,
            {
                asks = false
                onYes()
            },
            Modifier.fillMaxWidth().testTag("${tag}_yes"), wraps = true,
        )
        Gap(9.dp)
        ForgedButton("NO", SmallSteelForge, { asks = false }, Modifier.fillMaxWidth().testTag("${tag}_no"))
    }
}
