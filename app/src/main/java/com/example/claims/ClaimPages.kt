package com.example.claims

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.ui.Body
import com.example.ui.CardDivider
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GreenChromeForge
import com.example.ui.IconTile
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SmallChromeForge
import com.example.ui.TickBox
import com.example.ui.theme.Coral
import com.example.ui.theme.Mist
import com.example.ui.theme.Snow
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

internal fun colorOf(status: Status) = when (status) {
    Status.Approved -> SuccessGreen
    Status.Denied, Status.NeedsMore -> WarningOrange
    Status.Closed -> Mist
    else -> Snow
}

/** What is next in a claim, in one sentence. Null if there is nothing to do. */
internal fun nextIn(claim: Claim, today: Day): String? = claim.open.firstOrNull()?.takeUnless { claim.status.isOver }?.let { step -> "Next: ${step.name}." + step.day?.let { " ${Reminders.dueText(it, today)}" }.orEmpty() }

/** All claims. */
@Composable
internal fun ClaimsPage(model: LifeModel, go: (Place) -> Unit, onBack: () -> Unit) {
    val claims by model.claims.collectAsState()
    val damaged by model.damagedClaims.collectAsState()
    val today = rememberToday()
    val all = claims?.sortedWith(compareBy({ it.status.isOver }, { it.open.firstOrNull()?.day ?: Day(Int.MAX_VALUE) }, { it.name.lowercase() }))

    LifeFrame("MY CLAIMS", model.news, onBack) {
        item(key = "tools") {
            ForgedCard {
                Body("One place for each claim: its number, who to call, what comes next, and what has happened so far.")
                Gap(14.dp)
                WideButton("START A CLAIM", "claim_add", GreenChromeForge) { go(Place(LifePage.NewClaim)) }
            }
        }
        if ((damaged ?: 0) > 0) item(key = "damaged") { Note("$damaged of your claims can't be read any more. Something has damaged the file.", color = WarningOrange) }
        if (all == null) item(key = "wait") { Note("One moment...") }
        if (all?.isEmpty() == true) item(key = "empty") { Note("No claims yet.", Modifier.testTag("claims_empty")) }
        items(all.orEmpty(), key = { it.id }) { claim ->
            ForgedCard(Modifier.testTag("claim")) {
                Label(claim.name)
                Gap(4.dp)
                Body(listOf(claim.office, claim.status.label).filter { it.isNotEmpty() }.joinToString(": "), color = colorOf(claim.status))
                nextIn(claim, today)?.let {
                    Gap(6.dp)
                    Body(it)
                }
                val (done, of) = claim.share
                if (of > 0) {
                    Gap(4.dp)
                    Note("$done of $of steps are done.")
                }
                Gap(12.dp)
                WideButton("OPEN IT", "claim_open") { go(Place(LifePage.Claim, claim.id)) }
            }
        }
    }
}

/** Starts a claim with the usual steps. */
@Composable
internal fun NewClaimPage(model: LifeModel, onDone: (String) -> Unit, onBack: () -> Unit) {
    var template by rememberSaveable { mutableStateOf<ClaimTemplate?>(null) }
    var name by rememberSaveable { mutableStateOf("") }

    LifeForm("START A CLAIM", model.news, onBack) {
        ForgedCard {
            Label("What is it about?")
            for (one in ClaimTemplate.entries) {
                Gap(8.dp)
                LongChoice("${one.label}\n${one.about}", one == template, "template_${one.name}") { template = one }
            }
            Gap(12.dp)
            Note("You get a list of the usual steps. You can change all of them. I am no lawyer: your letters and your policy count, not my list.")
            Gap(14.dp)
            ForgedTextField(name, { name = it.take(Bill.LONGEST) }, "Name, such as My back 2026", Modifier.fillMaxWidth().testTag("claim_name"))
            Gap(16.dp)
            WideButton("START", "claim_start", GreenChromeForge, enabled = template != null) {
                template?.let { chosen ->
                    val claim = chosen.claim(name.ifBlank { chosen.label.lowercase().replaceFirstChar(Char::uppercase) }, Day.today())
                    model.addClaim(claim) { onDone(claim.id) }
                }
            }
        }
    }
}

/** A single claim with everything that belongs to it. */
@Composable
internal fun ClaimPage(model: LifeModel, id: String?, onGone: () -> Unit, onBack: () -> Unit) {
    val claims by model.claims.collectAsState()
    val claim = claims?.find { it.id == id }
    if (claim == null) {
        LifeForm("CLAIM", model.news, onBack) { Note(if (claims == null) "One moment..." else "This claim is gone.") }
        return
    }
    val today = rememberToday()
    fun change(done: String? = null, change: (Claim) -> Claim) = model.changeClaim(claim.id, done, change = change)

    LifeForm(claim.name, model.news, onBack) {
        StatusCard(claim) { new -> change { it.moveTo(new, Day.today()) } }
        for (step in claim.waiting) LastDayCard(step) { day -> change("It is in your list. I will remind you.") { it.with(step.copy(day = day)) } }
        if (claim.steps.any { it.day != null && it.done == null }) ReminderPermission()
        StepsCard(claim, today, ::change)
        ContactCard(claim, ::change)
        NotesCard(claim, { text, then -> model.changeClaim(claim.id, then = then) { it.happened(Day.today(), text) } }, ::change)
        ForgedCard { DeleteButton("DELETE THIS CLAIM", "Delete ${claim.name} with all its notes? This can't be undone.", "claim_delete") { model.deleteClaim(claim.id, onGone) } }
    }
}

@Composable
private fun StatusCard(claim: Claim, onChange: (Status) -> Unit) = ForgedCard {
    var isOpen by remember { mutableStateOf(false) }
    Part("WHERE IT STANDS")
    Gap(6.dp)
    Body(claim.status.label, Modifier.testTag("claim_status"), color = colorOf(claim.status))
    Gap(10.dp)
    if (!isOpen) {
        WideButton("IT HAS CHANGED", "status_change", SmallChromeForge) { isOpen = true }
    } else {
        for (status in Status.entries) {
            LongChoice(status.label, status == claim.status, "status_${status.name}") {
                onChange(status)
                isOpen = false
            }
            Gap(6.dp)
        }
    }
}

/** Works out the last day for an appeal from the date on the letter. The user decides. */
@Composable
private fun LastDayCard(step: Step, onTake: (Day) -> Unit) = ForgedCard(edge = WarningOrange) {
    var onLetter by rememberText(step.id, "")
    val date = DateReader.said(onLetter, isPast = true)
    val last = date?.let { ClaimTemplate.lastDay(it, step.within) }
    Part("UNTIL WHEN?", WarningOrange)
    Gap(6.dp)
    Body(step.name)
    Gap(6.dp)
    Body(ClaimTemplate.because(step.within), Modifier.testTag("last_day_because"))
    Gap(12.dp)
    DayField("Date printed on the letter", onLetter, "letter_date", isPast = true) { onLetter = it }
    if (last != null) {
        Gap(12.dp)
        Label("Send it by ${last.long}.", Modifier.testTag("last_day"), color = WarningOrange)
    }
    Gap(12.dp)
    WideButton("PUT IT IN MY LIST", "last_day_take", GreenChromeForge, enabled = last != null) { last?.let(onTake) }
    Gap(8.dp)
    Note("If your letter names another day, open that step below and write down the day from the letter. If it was a yes, just leave this.")
}

@Composable
private fun StepsCard(claim: Claim, today: Day, change: (String?, (Claim) -> Claim) -> Unit) = ForgedCard {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val (done, of) = claim.share
    Part("STEPS")
    Gap(4.dp)
    Note(if (of == 0) "No steps yet." else "$done of $of are done. Tap a step to tick it. Tap the pen for a deadline.")
    for (step in claim.steps) {
        Gap(10.dp)
        CardDivider()
        Gap(6.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toggleable(step.done != null, role = Role.Checkbox) { change(null) { all -> all.tick(all.steps.find { it.id == step.id } ?: step, today) } }.finger().testTag("step"),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                TickBox(step.done != null)
                Column(Modifier.weight(1f)) {
                    Body(step.name, color = if (step.done != null) Mist else Snow)
                    if (step.done != null) Note("Done on ${step.done.short}", color = SuccessGreen)
                    if (step.done == null && step.day != null) Note(Reminders.dueText(step.day, today), color = if (step.day - today <= step.daysBefore) WarningOrange else SuccessGreen)
                    if (step.done == null && step.about != null) Note(step.about)
                }
            }
            IconTile(rememberVectorPainter(Icons.Filled.Edit), "Change: ${step.name}", { editing = if (editing == step.id) null else step.id }, Modifier.testTag("step_edit"), tint = Coral)
        }
        if (editing == step.id) {
            StepForm(step, onSave = { new -> change("Saved.") { it.with(new) }; editing = null }, onDelete = { change("Deleted.") { all -> all.copy(steps = all.steps.filterNot { it.id == step.id }) }; editing = null }) { editing = null }
        }
    }
    Gap(14.dp)
    CardDivider()
    Gap(12.dp)
    if (editing == NEW) {
        StepForm(null, onSave = { new -> change("Saved.") { it.with(new) }; editing = null }, onDelete = null) { editing = null }
    } else {
        WideButton("ADD A STEP OR A DEADLINE", "step_add") { editing = NEW }
    }
}

private const val NEW = "new"

/** Changes a step. One that is done has a day on which it happened, and the others have one until when. */
@Composable
private fun StepForm(step: Step?, onSave: (Step) -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    val isDone = step?.done != null
    var name by rememberText(step?.id, step?.name.orEmpty())
    var day by rememberText(step?.id, (if (isDone) step?.done else step?.day)?.short.orEmpty())
    var before by rememberSaveable(step?.id) { mutableStateOf(step?.daysBefore ?: 7) }
    val until = DateReader.said(day, isPast = isDone)
    Gap(8.dp)
    ForgedTextField(name, { name = it.take(Step.LONGEST) }, "What has to be done", Modifier.fillMaxWidth().testTag("step_name"))
    Gap(12.dp)
    DayField(if (isDone) "On which day" else "Until when", day, "step_day", isPast = isDone, isOptional = !isDone) { day = it }
    if (!isDone && until != null) {
        Gap(12.dp)
        Label("Remind me")
        Gap(8.dp)
        Choices(Bill.REMINDERS, before, ::beforeText, "step_before") { before = it }
    }
    Gap(14.dp)
    WideButton("SAVE", "step_save", GreenChromeForge, enabled = name.isNotBlank() && (until != null || !isDone && day.isBlank())) {
        val base = step ?: Step(Step.newId(), name)
        onSave(if (isDone) base.copy(name = name, done = until) else base.copy(name = name, day = until, daysBefore = before))
    }
    Gap(8.dp)
    WideButton("CANCEL", "step_cancel", SmallChromeForge, onClick = onCancel)
    if (onDelete != null) {
        Gap(8.dp)
        DeleteButton("DELETE THIS STEP", "Delete this step?", "step_delete", onDelete)
    }
}

/** Who it is with. The phone number leads to the phone's own keypad, and the user presses the green button there. */
@Composable
private fun ContactCard(claim: Claim, change: (String?, (Claim) -> Claim) -> Unit) = ForgedCard {
    val context = LocalContext.current
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Part("WHO AND WHICH NUMBER")
    Gap(6.dp)
    if (!isOpen) {
        Body("With: ${claim.office.ifEmpty { "not written down yet" }}")
        Body("Claim number: ${claim.number.ifEmpty { "not written down yet" }}", Modifier.testTag("claim_number_shown"))
        Body("Phone: ${claim.phone.ifEmpty { "not written down yet" }}")
        if (claim.phone.any(Char::isDigit)) {
            Gap(10.dp)
            WideButton("CALL THEM", "claim_call", GreenChromeForge) { context.tryOut { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", claim.phone, null))) } }
        }
        Gap(10.dp)
        WideButton("CHANGE IT", "contact_edit", SmallChromeForge) { isOpen = true }
        return@ForgedCard
    }
    var name by rememberText(claim.id, claim.name)
    var office by rememberText(claim.id, claim.office)
    var number by rememberText(claim.id, claim.number)
    var phone by rememberText(claim.id, claim.phone)
    ForgedTextField(name, { name = it.take(Bill.LONGEST) }, "Name of the claim", Modifier.fillMaxWidth().testTag("contact_name"))
    Gap(10.dp)
    ForgedTextField(office, { office = it.take(Bill.LONGEST) }, "Company or office", Modifier.fillMaxWidth().testTag("contact_office"))
    Gap(8.dp)
    Choices(OFFICES, office, { it.uppercase() }, "office") { office = it }
    Gap(10.dp)
    ForgedTextField(number, { number = it.take(60) }, "Claim number", Modifier.fillMaxWidth().testTag("contact_number"))
    Gap(10.dp)
    ForgedTextField(phone, { phone = it.take(40) }, "Phone number", Modifier.fillMaxWidth().testTag("contact_phone"))
    Gap(12.dp)
    WideButton("SAVE", "contact_save", GreenChromeForge, enabled = name.isNotBlank()) {
        change("Saved.") { it.copy(name = name.trim(), office = office.trim(), number = number.trim(), phone = phone.trim()) }
        isOpen = false
    }
    Gap(8.dp)
    WideButton("CANCEL", "contact_cancel", SmallChromeForge) { isOpen = false }
}

private val OFFICES = listOf("Aflac", "Travelers", "Social Security")

/** What the user wants to remember, and what has happened. */
@Composable
private fun NotesCard(claim: Claim, onHappened: (String, then: () -> Unit) -> Unit, change: (String?, (Claim) -> Claim) -> Unit) = ForgedCard {
    var typed by rememberSaveable { mutableStateOf("") }
    var showsAll by remember { mutableStateOf(false) }
    Part("WHAT HAPPENED")
    Gap(4.dp)
    Note("Write down each call and each letter. Who said what, and when? That can decide a claim.")
    Gap(10.dp)
    ForgedTextField(typed, { typed = it.take(Claim.LONGEST_EVENT) }, "What happened today", Modifier.fillMaxWidth().testTag("event_text"))
    if (typed.length == Claim.LONGEST_EVENT) Note("That is as much as fits into one. Write it down, then go on with the rest.", color = WarningOrange)
    Gap(10.dp)
    WideButton("WRITE IT DOWN", "event_add", GreenChromeForge, enabled = typed.isNotBlank()) {
        val text = typed
        // It goes only after it was saved.
        onHappened(text) { if (typed == text) typed = "" }
    }
    val events = claim.history.asReversed()
    for (event in if (showsAll) events else events.take(5)) {
        Gap(10.dp)
        Note(event.day.short)
        Body(event.text)
    }
    if (events.size > 5 && !showsAll) {
        Gap(10.dp)
        WideButton("SHOW ALL ${events.size}", "events_all", SmallChromeForge) { showsAll = true }
    }
    Gap(16.dp)
    CardDivider()
    Gap(12.dp)
    Part("NOTES")
    Gap(8.dp)
    var notes by rememberText(claim.id, claim.notes)
    ForgedTextField(notes, { notes = it.take(Claim.LONGEST_NOTES) }, "Anything else", Modifier.fillMaxWidth().testTag("claim_notes"))
    if (notes != claim.notes) {
        Gap(10.dp)
        WideButton("SAVE THE NOTES", "notes_save", GreenChromeForge) { change("Saved.") { it.copy(notes = notes) } }
    }
}
