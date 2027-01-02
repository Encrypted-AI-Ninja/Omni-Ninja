package com.example.claims

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.example.ears.Unread
import com.example.ui.Body
import com.example.ui.CardDivider
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GreenChromeForge
import com.example.ui.IconTile
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SavedSwitchRow
import com.example.ui.SmallChromeForge
import com.example.ui.SunkenBox
import com.example.ui.SwitchRow
import com.example.ui.TickBox
import com.example.ui.theme.Coral
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What came in and went out, month by month. */
@Composable
internal fun MoneyPage(model: LifeModel, go: (Place) -> Unit, onBack: () -> Unit) {
    val months by model.months.collectAsState()
    var words by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<Kind?>(null) }
    val all = months
    val isSearching = words.isNotBlank() || kind != null
    val shown by produceState(all, all, words, kind) {
        value = withContext(Dispatchers.Default) {
            if (words.isBlank() && kind == null) all else all?.map { month -> Month(month.first, month.entries.filter { (kind == null || it.kind == kind) && Ledger.fits(it, words) }, month.isWhole) }?.filter { it.entries.isNotEmpty() }
        }
    }
    val unchecked = remember(all) { all.orEmpty().flatMap { it.entries }.filterNot { it.isChecked } }

    LifeFrame("MY MONEY", model.news, onBack) {
        item(key = "tools") {
            ForgedCard {
                Body("Everything here is encrypted and stays on this phone. I don't talk to your bank. You bring in what I should know.")
                Gap(14.dp)
                WideButton("BRING IN A STATEMENT", "money_import", GreenChromeForge) { go(Place(LifePage.Import)) }
                Gap(10.dp)
                WideButton("WRITE ONE DOWN MYSELF", "money_add") { go(Place(LifePage.Entry)) }
                Gap(10.dp)
                WideButton("LISTEN FOR PAYMENTS", "money_listen") { go(Place(LifePage.Listening)) }
            }
        }
        if (all == null) {
            item(key = "wait") { Note("One moment...") }
            return@LifeFrame
        }
        if (unchecked.isNotEmpty()) item(key = "check") { PleaseCheck(model, unchecked, all, go) }
        if (all.isEmpty()) {
            item(key = "empty") { Note("Nothing here yet.", Modifier.testTag("money_empty")) }
            return@LifeFrame
        }
        item(key = "search") {
            ForgedCard {
                ForgedTextField(words, { words = it }, "Search: words, a month, an amount", Modifier.fillMaxWidth().testTag("money_search"))
                Gap(10.dp)
                Choices(listOf(null) + Kind.entries, kind, { it?.label?.uppercase() ?: "ALL KINDS" }, "money_kind") { kind = it }
                if (isSearching) {
                    val found = shown.orEmpty()
                    Gap(12.dp)
                    Label("${found.sumOf { it.entries.size }} found", Modifier.testTag("money_found"))
                    Gap(3.dp)
                    Note("Together ${Money.show(found.sumOf { it.cameIn })} in and ${Money.show(-found.sumOf { it.wentOut })} out.", Modifier.testTag("money_together"))
                }
            }
        }
        for (month in shown.orEmpty()) {
            item(key = "month-${month.first}") { MonthHead(month) }
            items(month.entries, key = { it.id }) { entry ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change or delete") { go(Place(LifePage.Entry, entry.id)) }.finger().padding(horizontal = 6.dp).testTag("entry")) {
                    AmountLine(entry.what, entry.cents, listOfNotNull(entry.day.short, entry.kind.label, if (entry.isChecked) null else "please check").joinToString(", "))
                    Gap(10.dp)
                    CardDivider()
                }
            }
        }
        item(key = "export") { ExportCard(model, all) }
    }
}

@Composable
private fun MonthHead(month: Month) = SunkenBox {
    Part(month.name.uppercase(), Coral)
    Gap(4.dp)
    Body("${Money.show(month.cameIn)} came in. ${Money.show(-month.wentOut)} went out.", Modifier.testTag("month_sum"))
    Gap(3.dp)
    Note(if (month.left < 0) "${Money.show(-month.left)} more went out than came in." else "${Money.show(month.left)} is left.", color = colorOf(month.left))
    if (!month.isWhole) Note("A part of this month can't be read any more. Bring in its statement again.", color = WarningOrange)
}

/** What an app has told about and nobody has confirmed yet. */
@Composable
private fun PleaseCheck(model: LifeModel, unchecked: List<Entry>, all: List<Month>, go: (Place) -> Unit) = ForgedCard(edge = WarningOrange) {
    val entries = remember(all) { all.flatMap { it.entries } }
    Part("PLEASE CHECK: ${unchecked.size}", WarningOrange)
    Gap(6.dp)
    Note("Your apps told me about these. They count once you say they are right.")
    for (entry in unchecked.take(5)) {
        Gap(12.dp)
        CardDivider()
        Gap(12.dp)
        AmountLine(entry.what, entry.cents, "${entry.day.short}, from ${entry.from}")
        val twin = remember(entries, entry) { Ledger.twinOf(entry, entries) }
        if (twin != null) {
            Gap(6.dp)
            Note("You have the same amount on ${twin.day.short}: ${twin.what}. Probably it is the same payment. Then delete this one.", color = WarningOrange)
        }
        Gap(10.dp)
        WideButton("IT IS RIGHT", "check_yes", GreenChromeForge) { model.confirm(entry) }
        Gap(8.dp)
        WideButton("CHANGE IT", "check_change", SmallChromeForge) { go(Place(LifePage.Entry, entry.id)) }
        Gap(8.dp)
        WideButton("DELETE IT", "check_no", SmallChromeForge) { model.deleteEntry(entry) }
    }
    if (unchecked.size > 5) {
        Gap(12.dp)
        Note("${unchecked.size - 5} more will show up here when you are done with these.")
    }
}

@Composable
private fun ExportCard(model: LifeModel, all: List<Month>) = ForgedCard {
    val context = LocalContext.current
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    val years = remember(all) { all.map { it.first.year }.distinct() }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { file -> file?.let { model.export(it, year) } }
    Part("FOR A TAX HELPER OR A LAWYER")
    Gap(6.dp)
    Body("Saves your list as a CSV file, which every table program can open. You choose the place. The file is not encrypted.")
    if (years.size > 1) {
        Gap(10.dp)
        Choices(listOf(null) + years, year, { it?.toString() ?: "ALL YEARS" }, "export_year") { year = it }
    }
    Gap(12.dp)
    WideButton("SAVE AS A FILE", "money_export") { context.tryOut { saver.launch("Omni Ninja money${year?.let { " $it" }.orEmpty()}.csv") } }
    Gap(18.dp)
    DeleteButton("DELETE THE WHOLE LIST", "Delete all ${all.sumOf { it.entries.size }} payments? This can't be undone. Your bills and claims stay.", "money_clear", model::clearLedger)
}

/** Writes a payment down, or changes one. */
@Composable
internal fun EntryPage(model: LifeModel, id: String?, onDone: () -> Unit, onBack: () -> Unit) {
    val months by model.months.collectAsState()
    val old = id?.let { months?.flatMap { month -> month.entries }?.find { it.id == id } }
    if (id != null && old == null) {
        LifeForm("PAYMENT", model.news, onBack) { Note(if (months == null) "One moment..." else "This payment is gone.") }
        return
    }
    var what by rememberText(old?.id, old?.what.orEmpty())
    var amount by rememberText(old?.id, old?.let { Money.plain(Math.abs(it.cents)) }.orEmpty())
    var day by rememberText(old?.id, (old?.day ?: Day.today()).short)
    var isOut by rememberSaveable(old?.id) { mutableStateOf((old?.cents ?: -1) < 0) }
    var kind by rememberSaveable(old?.id) { mutableStateOf(old?.kind) }
    val cents = Money.said(amount)?.let { if (isOut) -Math.abs(it) else Math.abs(it) }
    val onDay = DateReader.said(day, isPast = true)

    LifeForm(if (old == null) "NEW PAYMENT" else "PAYMENT", model.news, onBack) {
        ForgedCard {
            Choices(listOf(true, false), isOut, { if (it) "MONEY WENT OUT" else "MONEY CAME IN" }, "entry_way") { isOut = it }
            Gap(14.dp)
            MoneyField("How much", amount, "entry_amount") { amount = it }
            Gap(14.dp)
            ForgedTextField(what, { what = it.take(Ledger.LONGEST) }, "What for, or from whom", Modifier.fillMaxWidth().testTag("entry_what"))
            Gap(14.dp)
            DayField("When", day, "entry_day", isPast = true) { day = it }
            Gap(16.dp)
            Label("What kind")
            Gap(8.dp)
            Choices(Kind.entries, kind ?: cents?.let { Kind.guess(what, it) }, { it.label.uppercase() }, "entry_kind") { kind = it }
            Gap(18.dp)
            WideButton("SAVE", "entry_save", GreenChromeForge, enabled = cents != null && cents != 0L && onDay != null) {
                if (cents != null && onDay != null) model.saveEntry(old, Found(onDay, what.trim().ifEmpty { Table.NO_WORDS }, cents), kind ?: Kind.guess(what, cents), onDone)
            }
            if (old != null) {
                Gap(8.dp)
                Note("From: ${old.from}")
                Gap(14.dp)
                DeleteButton("DELETE IT", "Delete this payment? This can't be undone.", "entry_delete") { model.deleteEntry(old, onDone) }
            }
        }
    }
}

/** Shows what was understood from a statement, and lets the user correct it before anything is saved. */
@Composable
internal fun ImportPage(model: LifeModel, onDone: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val work = model.statement
    // Every file may be picked: many phones don't know what kind of file a CSV is, and would grey it out.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let(work::open) }
    val pick = { context.tryOut { picker.launch(arrayOf("*/*")) } }
    var editing by remember { mutableStateOf<String?>(null) }

    LifeFrame("BRING IN A STATEMENT", model.news, onBack) {
        when (val state = work.state) {
            StatementImport.State.Idle -> item(key = "start") {
                ForgedCard {
                    Body("Go to your bank's page, download a statement as CSV or as PDF, then pick it here. CSV is the better one: a PDF has to be read like a picture, and that takes time.")
                    Gap(8.dp)
                    Note("It is read on this phone. Nothing is sent. Before I save anything, I show you what I understood.")
                    Gap(14.dp)
                    WideButton("PICK THE FILE", "import_pick", GreenChromeForge) { pick() }
                }
            }
            is StatementImport.State.Busy -> item(key = "busy") {
                ForgedCard {
                    Body(state.text, Modifier.testTag("import_busy"))
                    Gap(14.dp)
                    WideButton("STOP", "import_stop") { work.cancel() }
                }
            }
            is StatementImport.State.Problem -> item(key = "problem") {
                ForgedCard(edge = WarningOrange) {
                    Body(state.message, Modifier.testTag("import_problem"), color = WarningOrange)
                    Gap(14.dp)
                    WideButton("PICK ANOTHER FILE", "import_pick", GreenChromeForge) { pick() }
                }
            }
            is StatementImport.State.Done -> item(key = "done") {
                ForgedCard(edge = SuccessGreen) {
                    val (new, known) = state.added
                    Body(if (new == 1) "One payment was added." else "$new payments were added.", Modifier.testTag("import_done"), color = SuccessGreen)
                    if (known > 0) {
                        Gap(6.dp)
                        Body(if (known == 1) "One was in your list already, so I left it out." else "$known were in your list already, so I left them out.")
                    }
                    Gap(14.dp)
                    WideButton("SHOW MY MONEY", "import_close", GreenChromeForge) { work.cancel(); onDone() }
                    Gap(10.dp)
                    WideButton("PICK ANOTHER FILE", "import_pick") { pick() }
                }
            }
            StatementImport.State.Check -> {
                item(key = "understood") { Understood(work, editing, { editing = it }) }
                if (work.skipped.isNotEmpty()) item(key = "skipped") { Skipped(work.skipped, isPaper = work.table == null) }
                item(key = "how") { Note("A tap on a line leaves it out. The arrows change between in and out.") }
                items(work.found.size, key = { "line-$it" }) { number -> FoundLine(work, number) }
                item(key = "save") { SaveLines(work) }
            }
        }
    }
}

@Composable
private fun SaveLines(work: StatementImport) {
    WideButton(if (work.chosen == 1) "SAVE 1 PAYMENT" else "SAVE ${work.chosen} PAYMENTS", "import_save", GreenChromeForge, enabled = work.chosen > 0, onClick = work::save)
}

/** What is in which column, with the chance to correct it. */
@Composable
private fun Understood(work: StatementImport, editing: String?, onEdit: (String?) -> Unit) = ForgedCard {
    val columns = work.columns
    Part(work.name)
    Gap(6.dp)
    Body(if (work.found.size == 1) "I found 1 payment. Is it right?" else "I found ${work.found.size} payments. Are they right?", Modifier.testTag("import_count"))
    val table = work.table
    if (table != null) {
        Gap(12.dp)
        Note("Tap a line to correct it.")
        @Composable
        fun Role(name: String, key: String, column: Int?, set: (Int?) -> Columns) {
            Gap(8.dp)
            SunkenBox(Modifier.clickable(role = Role.Button, onClickLabel = "Correct") { onEdit(if (editing == key) null else key) }.testTag("column_$key")) {
                Note(name)
                Body(column?.let(table::nameOf) ?: "Not in this file")
            }
            if (editing == key) {
                Gap(6.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (one in listOf(null) + (0 until table.width)) {
                        LongChoice(one?.let(table::nameOf) ?: "Not in this file", one == column, "pick_${key}_$one") { work.correct(set(one)); onEdit(null) }
                    }
                }
            }
        }
        Role("The day", "date", columns.date) { columns.copy(date = it) }
        Role("What it was", "what", columns.what) { columns.copy(what = it) }
        Role("The amount", "amount", columns.amount) { columns.copy(amount = it, out = null, into = null) }
        if (columns.amount == null) {
            Role("Money out", "out", columns.out) { columns.copy(out = it) }
            Role("Money in", "in", columns.into) { columns.copy(into = it) }
        }
    }
    Gap(14.dp)
    if (work.isOrderUnclear) {
        Body("I can't tell whether the month or the day stands first. Look at a date below and choose.", color = WarningOrange)
        Gap(8.dp)
    }
    Choices(DateOrder.entries, columns.order, { it.label }, "import_order") { work.correct(columns.copy(order = it)) }
    Gap(14.dp)
    SwitchRow(
        "Turn in and out around", "On a credit card list, what you spent often has no minus. If all the money seems to come in, switch this on.", columns.isFlipped,
        { work.correct(columns.copy(isFlipped = !columns.isFlipped)) }, Modifier.testTag("import_flip"),
    )
    if (work.found.any { !it.isSure }) {
        Gap(12.dp)
        Note("Some lines don't say whether the money came in or went out. I guessed there. They are marked.", color = WarningOrange)
    }
    if (work.twins.isNotEmpty()) {
        Gap(12.dp)
        Note(if (work.twins.size == 1) "One of them seems to be in your list already, so I took its tick away." else "${work.twins.size} of them seem to be in your list already, so I took their ticks away.", Modifier.testTag("import_twins"), color = WarningOrange)
    }
    Gap(14.dp)
    SaveLines(work)
}

@Composable
private fun Skipped(lines: List<String>, isPaper: Boolean) = ForgedCard {
    var showsAll by remember { mutableStateOf(false) }
    Body(if (lines.size == 1) "I left out 1 line." else "I left out ${lines.size} lines.", Modifier.testTag("import_skipped"))
    Gap(4.dp)
    Note(if (isPaper) "There is an amount in them, but something is hard to read, such as the day. If it is a payment, add it yourself." else "There is no day or no amount, as with sums. If it is a payment, add it yourself.")
    for (line in if (showsAll) lines.take(200) else lines.take(3)) {
        Gap(6.dp)
        Note(line)
    }
    if (lines.size > 3 && !showsAll) {
        Gap(10.dp)
        WideButton("SHOW THEM ALL", "import_skipped_all", SmallChromeForge) { showsAll = true }
    }
}

/** One payment from the statement. A tap leaves it out, and the arrows turn in and out around. */
@Composable
private fun FoundLine(work: StatementImport, number: Int) {
    val line = work.line(number)
    val isIn = number !in work.leftOut
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toggleable(isIn, role = Role.Checkbox) { work.leaveOut(number) }.finger().testTag("line_$number"),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                TickBox(isIn)
                Column(Modifier.weight(1f)) {
                    AmountLine(line.what, line.cents, if (line.isSure) line.day.short else "${line.day.short}, I guessed in or out")
                    work.twins[number]?.let { Note("You have this one already: ${it.what}, ${it.day.short}.", Modifier.testTag("twin_$number"), color = WarningOrange) }
                }
            }
            IconTile(rememberVectorPainter(Icons.Filled.SwapVert), if (line.cents < 0) "It came in: ${line.what}" else "It went out: ${line.what}", { work.turn(number) }, Modifier.testTag("turn_$number"), tint = Coral)
        }
        Gap(8.dp)
        CardDivider()
    }
}

/** Lets the user decide whether, and to which apps, this app may listen. */
@Composable
internal fun ListeningPage(model: LifeModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val switch = remember { Payments.switch(context) }
    val isOn by switch.changes.collectAsState(switch.isOn)
    val apps by model.paymentApps.collectAsState()
    var isAllowed by remember { mutableStateOf(Unread.isAllowed(context)) }
    val page = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isAllowed = Unread.isAllowed(context) }

    LifeForm("LISTEN FOR PAYMENTS", model.news, onBack) {
        ForgedCard {
            SavedSwitchRow(
                switch, "Listen for payments",
                "When your bank or your pay app shows a notification about a payment, I write down the amount and the name. Nothing else of it is kept. Messages with codes are ignored.",
                "switch_hear_payments",
            )
            if (isOn && !isAllowed) {
                Gap(14.dp)
                Body("Android has to allow it, too. Switch on \"Ninja Seek unread counter\" on the next page.", color = WarningOrange)
                Gap(10.dp)
                WideButton("OPEN ANDROID'S PAGE", "listening_allow") { context.tryOut { page.launch(Unread.permissionPage(context)) } }
            }
        }
        if (isOn) ForgedCard {
            Part("WHICH APPS")
            Gap(6.dp)
            val known = apps.orEmpty().toSortedMap(compareBy { Payments.nameOf(context, it).lowercase() + it })
            if (known.isEmpty()) {
                Body("None yet. Once an app shows a notification that looks like a payment, it stands here, and you can tick it. I start to write down after that.", Modifier.testTag("listening_none"))
            } else {
                Body("These apps have shown something like a payment. Tick the ones I may listen to.")
                for ((app, isTicked) in known) {
                    Gap(8.dp)
                    Row(
                        Modifier.fillMaxWidth().toggleable(isTicked, role = Role.Checkbox) { model.tickApp(app, !isTicked) }.finger().testTag("app_$app"),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        TickBox(isTicked)
                        Body(Payments.nameOf(context, app), Modifier.weight(1f))
                    }
                }
            }
            Gap(12.dp)
            Note("Each payment waits under \"Please check\" until you say that it is right.")
        }
    }
}
