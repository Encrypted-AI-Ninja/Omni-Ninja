package com.example.claims

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Brain
import com.example.data.Brains
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the pages for money, bills, claims and calls show and do. Lives as long as they are open, also while the phone is turned. */
class LifeModel @JvmOverloads constructor(application: Application, private val brains: Brains = Brains(application)) : AndroidViewModel(application) {
    private val ledger = Ledger(application)
    private val billList = Bills(application)
    private val claimList = Claims(application)
    private val callList = Calls(application)
    private val apps = PaymentApps(application)
    val folder = CallFolder(application)
    val statement = StatementImport(application, viewModelScope, ledger)

    private fun <T> Flow<T>.shown(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // All of these are null while the phone is still looking.
    val months: StateFlow<List<Month>?> = ledger.months.shown()
    val bills: StateFlow<List<Bill>?> = billList.all.shown()
    val claims: StateFlow<List<Claim>?> = claimList.all.shown()
    val calls: StateFlow<List<CallNote>?> = callList.all.shown()
    val paymentApps: StateFlow<Map<String, Boolean>?> = apps.all.shown()
    val hasFolder: StateFlow<Boolean?> = folder.isPicked.shown()
    val damagedClaims: StateFlow<Int?> = claimList.damaged.shown()

    /** Payments that look like a bill and are none yet. */
    val billOffers: StateFlow<List<Bill>?> = combine(ledger.months, billList.all, billList.ignored) { months, bills, ignored -> BillFinder.find(months.flatMap { it.entries }, bills, ignored) }.flowOn(Dispatchers.Default).shown()

    /** What has just happened, or what went wrong. */
    var news by mutableStateOf<News?>(null)

    /** @property isBad true if something went wrong */
    data class News(val text: String, val isBad: Boolean = false)

    init {
        // The phone may have lost the alarm, for example when the user has stopped the app in Android's settings.
        viewModelScope.launch { Reminders.look(application) }
    }

    /** @param done what to say when it worked, or null for nothing */
    private fun save(done: String?, then: () -> Unit = {}, work: suspend () -> Boolean) {
        viewModelScope.launch {
            if (work()) {
                news = done?.let { News(it) }
                then()
            } else {
                news = NOT_SAVED
            }
        }
    }

    // --- Money ---
    fun saveEntry(entry: Entry?, found: Found, kind: Kind, then: () -> Unit) = save("Saved.", then) {
        if (entry == null) ledger.addAnyway(found, kind, BY_HAND, isChecked = true) else ledger.save(entry.copy(day = found.day, what = found.what, cents = found.cents, kind = kind, isChecked = true))
    }

    fun confirm(entry: Entry) = save("Confirmed.") { ledger.save(entry.copy(isChecked = true)) }

    fun deleteEntry(entry: Entry, then: () -> Unit = {}) = save("Deleted.", then) { ledger.delete(entry) }

    fun clearLedger() = save("Your money list is empty.") {
        ledger.clear()
        true
    }

    /** Writes the ledger into a file that the user has chosen. From there on, it is no longer encrypted. */
    fun export(file: Uri, year: Int?) {
        viewModelScope.launch {
            val entries = ledger.months.first().flatMap { it.entries }
            val isWritten = withContext(Dispatchers.IO) {
                try {
                    val out = getApplication<Application>().contentResolver.openOutputStream(file, "wt") ?: throw IOException("no way in")
                    out.use { it.write(LedgerFile.write(entries, year).toByteArray()) }
                    true
                } catch (_: IOException) {
                    false
                } catch (_: RuntimeException) {
                    false // The place belongs to another app.
                }
            }
            news = if (isWritten) News("The file is saved. It is not encrypted, so give it only to people you trust.") else News("I could not write into that place. Try another one, such as Downloads.", isBad = true)
        }
    }

    fun tickApp(app: String, isTicked: Boolean) = save(null) { apps.set(app, isTicked) }

    // --- Bills ---
    fun saveBill(bill: Bill, then: () -> Unit = {}) = save("Saved. I will remind you.", then) { billList.save(bill) }

    fun pay(bill: Bill, day: Day) = save("${bill.name} is paid.") { billList.save(bill.copy(paid = day)) }

    fun deleteBill(bill: Bill, then: () -> Unit) = save("Deleted.", then) { billList.delete(bill.id) }

    fun ignoreOffer(bill: Bill) = save(null) { billList.ignore(bill.name) }

    // --- Claims ---
    fun addClaim(claim: Claim, then: () -> Unit) = save(null, then) { claimList.save(claim) }

    fun changeClaim(id: String, done: String? = null, then: () -> Unit = {}, change: (Claim) -> Claim) = save(done, then) { claimList.change(id, change) }

    fun deleteClaim(id: String, then: () -> Unit) = save("Deleted.", then) { claimList.delete(id) }

    // --- Calls ---
    /** Null while no AI reads. */
    var readingCall by mutableStateOf<String?>(null)
        private set

    /** Who can read a call right now. */
    suspend fun readers(): List<Brain> = brains.choices()

    fun addCall(text: String, title: String? = null, day: Day = Day.today(), then: (String) -> Unit = {}) {
        val note = CallNote.make(text, title, day)
        if (note == null) {
            news = News("There is no text yet. Copy it first, then come back.", isBad = true)
            return
        }
        viewModelScope.launch {
            news = when (callList.add(note)) {
                Calls.Kept.New -> News(if (text.length > CallNote.LONGEST) "Kept, but it was too long. The end is missing." else "Kept.")
                Calls.Kept.Known -> News("You have that one already.")
                Calls.Kept.Full -> News("There is no room for more calls. Delete some old ones first.", isBad = true)
                Calls.Kept.NotSaved -> NOT_SAVED
            }
            if (news?.isBad == false) then(note.id)
        }
    }

    fun addCallFile(file: Uri, then: (String) -> Unit = {}) {
        viewModelScope.launch {
            val text = readLetters(getApplication(), file)
            if (text == null) news = News("I could not read that file. Pick a text file.", isBad = true) else addCall(text, withContext(Dispatchers.IO) { StatementReader(getApplication()).nameOf(file) }.substringBeforeLast('.'), then = then)
        }
    }

    fun changeCall(id: String, change: (CallNote) -> CallNote) = save(null) { callList.change(id, change) }

    fun deleteCall(id: String, then: () -> Unit) = save("Deleted.", then) { callList.delete(id) }

    /** Looks into the folder for new texts. */
    fun lookForCalls() {
        viewModelScope.launch {
            val look = folder.look()
            if (look.isLost) news = News("The folder for your calls does not answer any more. Pick it again.", isBad = true)
            if (look.new > 0) news = News(if (look.new == 1) "One new call came in." else "${look.new} new calls came in.")
        }
    }

    fun pickFolder(tree: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { folder.pick(tree) }
                lookForCalls()
            } catch (_: SecurityException) {
                news = News("Android did not let me use that folder. Pick another one.", isBad = true)
            }
        }
    }

    /** Sends the text of a call to an AI, which looks for dates, promises and things to do. */
    fun read(note: CallNote, brain: Brain?) {
        if (readingCall != null) return
        readingCall = note.id
        news = null
        viewModelScope.launch {
            try {
                when (val result = CallReader(brains).read(note, brain)) {
                    is CallReader.Result.Done -> callList.change(note.id) { it.copy(findings = result.findings) }
                    is CallReader.Result.Problem -> news = News(result.message, isBad = true)
                }
            } finally {
                readingCall = null
            }
        }
    }

    /** Puts something from a call into the steps of a claim. */
    fun addToClaim(note: CallNote, finding: Finding, claim: String, prefix: String = "") = save("It is in your claim now.") {
        claimList.change(claim) { it.with(Step(Step.newId(), prefix + finding.text, finding.day)) } && callList.change(note.id) { it.copy(claim = claim, findings = it.findings?.added(finding)) }
    }

    companion object {
        const val BY_HAND = "You"
        private val NOT_SAVED = News("This phone could not save it. Nothing was changed.", isBad = true)

        /** For Code Red. The vault itself is erased by the one who calls this. */
        fun wipe(application: Application) {
            Payments.wipe(application)
            Reminders.wipe(application)
            CallFolder(application).forget()
        }
    }
}
