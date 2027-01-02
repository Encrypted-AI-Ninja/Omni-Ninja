package com.example.claims

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Brings a statement into the ledger. First it shows what it has understood. Nothing is saved before the user says so. */
class StatementImport(context: Context, private val scope: CoroutineScope, private val ledger: Ledger) {
    sealed interface State {
        data object Idle : State

        /** @property text what it is doing, in plain words */
        data class Busy(val text: String) : State

        data object Check : State

        data class Done(val added: Ledger.Added) : State

        data class Problem(val message: String) : State
    }

    private val reader = StatementReader(context)
    private var job: Job? = null
    private var pages: List<String>? = null

    var state by mutableStateOf<State>(State.Idle)
        private set

    /** What the file is called. */
    var name by mutableStateOf("")
        private set

    /** Null for a PDF, which has no columns. */
    var table by mutableStateOf<Table?>(null)
        private set

    /** What was understood, and what the user has corrected. */
    var columns by mutableStateOf(Columns())
        private set
    var found by mutableStateOf(emptyList<Found>())
        private set

    /** Lines that could not be read, for the user to look at. */
    var skipped by mutableStateOf(emptyList<String>())
        private set

    /** True if nobody can tell from the file whether the month or the day stands first. */
    var isOrderUnclear by mutableStateOf(false)
        private set

    /** The numbers of the lines that stay out. */
    var leftOut by mutableStateOf(emptySet<Int>())
        private set

    /** The numbers of the lines where the user has changed between in and out. */
    var turned by mutableStateOf(emptySet<Int>())
        private set

    /** What the user has in the list already, by the numbers of the lines. They stay out unless the user wants them twice. */
    var twins by mutableStateOf(emptyMap<Int, Entry>())
        private set

    val chosen get() = found.size - leftOut.size

    /** The line with this number as it would be saved. */
    fun line(number: Int): Found = found[number].let { if (number in turned) it.copy(cents = -it.cents, isSure = true) else it }

    fun open(file: Uri) {
        cancel()
        state = State.Busy("Opening the file...")
        job = scope.launch {
            name = withContext(Dispatchers.IO) { reader.nameOf(file) }
            when (val opened = reader.open(file) { page, of -> scope.launch { if (state is State.Busy) state = State.Busy("Reading page $page of $of...") } }) {
                is Opened.Problem -> state = State.Problem(opened.message)
                is Opened.AsTable -> {
                    table = opened.table
                    read(withContext(Dispatchers.Default) { opened.table.guess() })
                }
                is Opened.AsPages -> {
                    pages = opened.pages
                    read(Columns(order = withContext(Dispatchers.Default) { StatementLines.orderOf(opened.pages) }))
                    if (found.isEmpty()) state = State.Problem("I found no payments on these pages. Ask your bank for the list as CSV, which is easier to read.")
                }
            }
        }
    }

    /** The user says what is in which column. */
    fun correct(new: Columns) {
        job?.cancel()
        columns = new
        job = scope.launch { read(new) }
    }

    private suspend fun read(new: Columns) {
        val table = table
        val (reading, isUnclear) = withContext(Dispatchers.Default) {
            if (table != null) {
                table.read(new) to table.isOrderUnclear(new)
            } else {
                StatementLines.read(pages.orEmpty(), order = new.order).let { all -> if (new.isFlipped) Table.Reading(all.found.map { it.copy(cents = -it.cents) }, all.skipped) else all } to StatementLines.isOrderUnclear(pages.orEmpty())
            }
        }
        val known = ledger.twins(reading.found)
        columns = new
        found = reading.found
        twins = known
        skipped = reading.skipped
        isOrderUnclear = isUnclear
        leftOut = known.keys
        turned = emptySet()
        state = State.Check
    }

    fun leaveOut(number: Int) {
        leftOut = if (number in leftOut) leftOut - number else leftOut + number
    }

    fun turn(number: Int) {
        turned = if (number in turned) turned - number else turned + number
    }

    fun save() {
        if (state != State.Check || chosen == 0) return
        val lines = found.indices.filter { it !in leftOut }.map(::line)
        state = State.Busy("Saving...")
        job = scope.launch {
            val added = ledger.add(lines, name)
            state = if (added != null) State.Done(added) else State.Problem("This phone could not save them. Nothing was added. The list holds up to %,d payments.".format(Ledger.MOST))
            if (added != null) forget()
        }
    }

    /** Throws away what was read. */
    fun cancel() {
        job?.cancel()
        forget()
        state = State.Idle
    }

    private fun forget() {
        table = null
        pages = null
        found = emptyList()
        twins = emptyMap()
        skipped = emptyList()
        leftOut = emptySet()
        turned = emptySet()
    }
}
