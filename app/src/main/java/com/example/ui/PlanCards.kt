package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.files.Dates
import com.example.files.Desk
import com.example.files.FileKind
import com.example.files.Group
import com.example.files.Item
import com.example.files.Plan
import com.example.files.Project
import com.example.files.Stage
import com.example.files.sizeOf
import com.example.ui.theme.Gold
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.WarningOrange

/** What goes where. Everything in it can be changed by hand. */
internal fun LazyListScope.plan(desk: Desk, stage: Stage.Ready, isMove: Boolean, onMove: (Boolean) -> Unit) {
    val plan = stage.plan
    item("head") { PlanCard(plan, stage.news, isMove, onMove) }
    if (plan.secrets.isNotEmpty()) item("secrets") { SecretsCard(desk, plan.secrets) }
    for (group in plan.groups) item(group.folder) { GroupCard(desk, plan, group) }
    if (plan.leftOut.isNotEmpty()) item("left out") { LeftOutCard(desk, plan.leftOut) }
}

private fun files(count: Int) = if (count == 1) "1 file" else "$count files"

@Composable
private fun PlanCard(plan: Plan, news: String?, isMove: Boolean, onMove: (Boolean) -> Unit) {
    ForgedCard {
        Heading("${files(plan.chosen.size + plan.secrets.size).uppercase()}, ${plan.groups.size} ${if (plan.groups.size == 1) "FOLDER" else "FOLDERS"}", Modifier.testTag("plan_count"))
        Gap(8.dp)
        Body("This is only a plan. Look through it and change what you like. Then tap SORT NOW." + if (plan.bytes > 0) " Together they are ${sizeOf(plan.bytes)}." else "")
        val unclear = plan.chosen.count { it.project == null }
        if (unclear > 0) {
            Gap(8.dp)
            Note("${files(unclear)} did not clearly belong to a project. I don't guess, so they go to the inbox.", color = WarningOrange)
        }
        val notes = plan.chosen.count { it.notes.isNotEmpty() }
        if (notes > 0) {
            Gap(8.dp)
            Note("${files(notes)} with a note. Look for the orange lines.", color = WarningOrange)
        }
        news?.let {
            Gap(8.dp)
            Note(it, Modifier.testTag("plan_news"), color = WarningOrange)
        }
        Gap(14.dp)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            Choice("COPY: originals stay", !isMove, { onMove(false) }, Modifier.fillMaxWidth().testTag("plan_copy"))
            Choice("MOVE: originals go", isMove, { onMove(true) }, Modifier.fillMaxWidth().testTag("plan_move"))
        }
        if (isMove) {
            Gap(8.dp)
            val stay = plan.chosen.count { !it.mayMove }
            Note(
                "I delete an original only after I have read its copy back and both are the same. You can undo it." +
                    if (stay > 0) " Android does not let me delete $stay of them. Those are only copied." else "",
                Modifier.testTag("plan_move_note"), color = WarningOrange,
            )
        }
    }
}

/** Files with keys in them. They don't go into any folder. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecretsCard(desk: Desk, secrets: List<Item>) = ForgedCard(Modifier.testTag("plan_secrets"), edge = WarningOrange) {
    Heading("SECRETS: ${files(secrets.size).uppercase()}", color = WarningOrange)
    Gap(8.dp)
    Body("SORT NOW puts an encrypted copy into your vault. The open original stays where it is until you have it taken away in the quarantine card.")
    for (item in secrets) {
        Gap(14.dp)
        Label(item.name)
        Gap(3.dp)
        Note("${item.secret}.", color = WarningOrange)
        FlowRow {
            TextAction("IT IS NO SECRET", { desk.change { it.isNoSecret(item) } }, Modifier.testTag("plan_no_secret"))
            TextAction("LEAVE IT OUT", { desk.change { it.leaveOut(listOf(item)) } })
        }
    }
}

@Composable
private fun GroupCard(desk: Desk, plan: Plan, group: Group) {
    var shown by rememberSaveable(group.folder) { mutableIntStateOf(FEW) }
    var isMoving by rememberSaveable(group.folder) { mutableStateOf(false) }
    ForgedCard(Modifier.testTag("group_${group.folder}"), edge = if (group.project == null) WarningOrange else SteelEdge) {
        Heading(group.title, color = if (group.project == null) WarningOrange else Gold)
        Gap(4.dp)
        Note(listOfNotNull(group.date?.let(Dates::say), files(group.items.size), group.items.sumOf { it.size.coerceAtLeast(0) }.takeIf { it > 0 }?.let(::sizeOf)).joinToString(", ") + ".")
        for (item in group.items.take(shown)) {
            Gap(12.dp)
            CardDivider()
            Gap(12.dp)
            ItemRow(desk, plan, item)
        }
        if (group.items.size > shown) {
            Gap(12.dp)
            ForgedButton("SHOW ${minOf(MORE, group.items.size - shown)} MORE OF ${group.items.size}", SmallSteelForge, { shown += MORE }, Modifier.fillMaxWidth().testTag("group_more"), wraps = true)
        }
        if (group.items.size > 1) {
            Gap(12.dp)
            ForgedButton(if (isMoving) "NEVER MIND" else "PUT ALL ${group.items.size} SOMEWHERE ELSE", SmallSteelForge, { isMoving = !isMoving }, Modifier.fillMaxWidth().testTag("group_move"), wraps = true)
            if (isMoving) {
                Gap(10.dp)
                Places(plan.projects, group.project, group.items.any { it.isPrivate }) { place ->
                    isMoving = false
                    desk.change { it.put(group.items, place) }
                }
                Gap(8.dp)
                ForgedButton("LEAVE ALL OF THEM OUT", CarbonRedForge, { desk.change { it.leaveOut(group.items) } }, Modifier.fillMaxWidth().testTag("group_out"), wraps = true)
            }
        }
    }
}

/** How many more files a tap shows. */
private const val MORE = 25

@Composable
private fun ItemRow(desk: Desk, plan: Plan, item: Item) {
    var isOpen by rememberSaveable(item.from) { mutableStateOf(false) }
    @Composable
    fun About(modifier: Modifier) = Column(modifier) {
        Label(item.newName)
        Gap(3.dp)
        Note(item.why)
        for (note in item.notes) Note(note, color = WarningOrange)
    }

    @Composable
    fun Change() = TextAction(if (isOpen) "CLOSE" else "CHANGE", { isOpen = !isOpen }, Modifier.semantics { contentDescription = (if (isOpen) "Close " else "Change ") + item.newName }.testTag("item_change"))
    // With large letters, both next to each other would leave a word for each line.
    if (LocalConfiguration.current.screenWidthDp < 300 * LocalDensity.current.fontScale) {
        About(Modifier.fillMaxWidth())
        Change()
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            About(Modifier.weight(1f))
            Change()
        }
    }
    if (!isOpen) return
    var name by rememberSaveable(item.from) { mutableStateOf(item.newName) }
    var day by rememberSaveable(item.from) { mutableStateOf(item.date) }
    Gap(10.dp)
    SunkenBox {
        Places(plan.projects, item.project, item.isPrivate) { place -> desk.change { it.put(listOf(item), place) } }
        if (item.isPrivate) {
            Gap(8.dp)
            Note("This file looks private, so it only goes to private projects.")
            Gap(8.dp)
            ForgedButton("IT IS NOT PRIVATE", SmallSteelForge, { desk.change { it.isNotPrivate(item) } }, Modifier.fillMaxWidth().testTag("item_not_private"), wraps = true)
        }
        Gap(12.dp)
        ForgedTextField(name, { name = it }, "Name of the file", Modifier.fillMaxWidth().testTag("item_name"))
        Gap(8.dp)
        ForgedTextField(day, { day = it }, "Day", Modifier.fillMaxWidth().testTag("item_day"))
        if (Dates.read(day) == null) Note("That is no day yet. Write it like 2027-01-31.", color = WarningOrange)
        if (name != item.newName || day != item.date) {
            Gap(8.dp)
            // Not while the user is still writing: with another day, the file moves to another card.
            ForgedButton(
                "USE THIS NAME AND DAY", CarbonGoldForge, { desk.change { it.rename(item, name).date(item, Dates.read(day) ?: item.date) } },
                Modifier.fillMaxWidth().testTag("item_save"), enabled = name.isNotBlank() && Dates.read(day) != null, wraps = true,
            )
        }
        if (item.kind == FileKind.Photos || item.kind == FileKind.Screenshots) {
            Gap(10.dp)
            ForgedButton(if (item.kind == FileKind.Photos) "IT IS A SCREENSHOT" else "IT IS A PHOTO", SmallSteelForge, { desk.change { it.switchPicture(item) } }, Modifier.fillMaxWidth().testTag("item_picture"), wraps = true)
        }
        Gap(10.dp)
        ForgedButton("LEAVE IT OUT", CarbonRedForge, { desk.change { it.leaveOut(listOf(item)) } }, Modifier.fillMaxWidth().testTag("item_out"))
    }
}

/** All projects, and the inbox. Private files are only offered private places. */
@Composable
private fun Places(projects: List<Project>, chosen: String?, isPrivate: Boolean, onChoose: (Project?) -> Unit) {
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(7.dp)) {
        for (project in projects.filter { it.isSensitive || !isPrivate }) {
            Choice(project.name + if (project.isSensitive) " (private)" else "", chosen == project.name, { onChoose(project) }, Modifier.fillMaxWidth().testTag("place_${project.folder}"))
        }
        Choice("Inbox to check", chosen == null, { onChoose(null) }, Modifier.fillMaxWidth().testTag("place_inbox"))
    }
}

@Composable
private fun LeftOutCard(desk: Desk, items: List<Item>) = ForgedCard {
    Heading("LEFT OUT: ${files(items.size).uppercase()}")
    Gap(8.dp)
    Note(items.take(FEW).joinToString(", ") { it.name } + if (items.size > FEW) " and ${items.size - FEW} more." else ".", color = Color.White)
    Gap(12.dp)
    ForgedButton("TAKE THEM BACK IN", SmallSteelForge, { desk.change { it.leaveOut(items, isOut = false) } }, Modifier.fillMaxWidth().testTag("plan_back_in"), wraps = true)
}
