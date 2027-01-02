package com.example.files

import android.content.Context
import android.util.Log
import com.example.data.Brains
import com.example.data.SavedSwitch
import com.example.data.VaultFiles
import com.example.grab.Catch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** What takes its time. @property label while it is going on */
enum class Chore(val label: String) { Sort("SORTING"), Undo("PUTTING EVERYTHING BACK"), Clear("TAKING THE ORIGINALS AWAY"), Pack("PACKING THE ZIP") }

/** Where the work stands right now. */
sealed interface Stage {
    /** Nothing is on the desk. */
    data object Empty : Stage

    data class Reading(val done: Int, val of: Int) : Stage

    /** The plan waits for the user. @property news what went wrong on the way to it */
    class Ready(val plan: Plan, val news: String? = null) : Stage

    data class Working(val chore: Chore, val progress: Progress) : Stage

    /** @property problem what stopped it, or what the user should know */
    class Done(val chore: Chore, val run: Run, val problem: String?) : Stage
}

/**
 * The organizer's desk: the files that were picked, the plan for them, and the work on it. It is there as long as the app's process, so
 * that the screen can close and come back while [ForensicOrganizerWorker] goes on.
 */
class Desk(
    private val context: Context,
    private val storage: Storage = PhoneStorage(context),
    private val inspector: Inspector = Inspector(context, storage),
    private val brain: SortingBrain = SortingBrain(Brains(context)),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val journal = Journal(context)
    val projects = Projects(context)
    val quarantine = Quarantine(context, storage)
    val target = Target(context, storage)
    val grants = Grants(context)
    private val sisters = Sisters(context, storage)
    private val sorter = Sorter(storage, journal, quarantine, context.filesDir.path)

    /** Off until the user wants a brain in the cloud to look at the names of unclear files. */
    val asksBrain = SavedSwitch(context, "organizer_brain")

    private val _stage = MutableStateFlow<Stage>(Stage.Empty)
    val stage: StateFlow<Stage> = _stage.asStateFlow()

    private val _last = MutableStateFlow<Run?>(null)

    /** The last sorting, as long as it can be undone. If it is not done, it was interrupted. */
    val last: StateFlow<Run?> = _last.asStateFlow()

    private val _parcel = MutableStateFlow<Catch?>(null)

    /** A zip that is ready to be sent. */
    val parcel: StateFlow<Catch?> = _parcel.asStateFlow()

    private val _news = MutableStateFlow<String?>(null)

    /** Why the last thing that the user asked for did not work. */
    val news: StateFlow<String?> = _news.asStateFlow()

    val isBusy get() = stage.value.let { it is Stage.Reading || it is Stage.Working }

    /** Looks for a sorting from an earlier time. */
    suspend fun lookBack() {
        if (!isBusy) _last.value = journal.last()
    }

    // --- Reading ---

    /** Looks at the files and makes a plan. They come to those that are on the desk already. */
    suspend fun read(addresses: List<String>) {
        val before = (stage.value as? Stage.Ready)?.plan
        val known = before?.items.orEmpty().mapTo(HashSet()) { it.from }
        val new = addresses.distinct().filter { it !in known }
        val some = new.take(MOST)
        try {
            _news.value = null
            _stage.value = Stage.Reading(0, some.size)
            grants.keepOnly(known + some + journal.last()?.errands.orEmpty().map { it.from } + quarantine.all.first().filter { it.isOriginalThere }.map { it.from })
            val all = projects.now()
            val rules = Rules(all)
            val found = some.mapIndexedNotNull { i, address ->
                _stage.value = Stage.Reading(i, some.size)
                look(address, rules)
            }
            val answer = if (asksBrain.isOn) brain.sort(found, all) else SortingBrain.Answer(found.map { it.item })
            val items = before?.withProjects(all)?.items.orEmpty() + answer.items
            val missing = some.size - found.size
            val news = listOfNotNull(
                "I could not open $missing of the files.".takeIf { missing > 0 },
                "I took the first $MOST files. Sort them, then take the rest.".takeIf { new.size > MOST },
                answer.problem,
            ).joinToString(" ").ifEmpty { null }
            if (items.isEmpty()) _news.value = news ?: "There is nothing to sort."
            _stage.value = if (items.isEmpty()) Stage.Empty else Stage.Ready(Plan(items, all), news)
        } catch (e: CancellationException) {
            _stage.value = before?.let { Stage.Ready(it) } ?: Stage.Empty
            throw e
        }
    }

    private suspend fun look(address: String, rules: Rules): Inspector.Found? = try {
        inspector.look(address, rules)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // One file that is made to break a reader must not stop the others.
        Log.w("Desk", "A file could not be looked at: ${e.javaClass.simpleName}")
        null
    }

    /** All files once more, after the user has changed the projects. What was changed by hand is lost. */
    suspend fun readAgain() {
        val addresses = (stage.value as? Stage.Ready)?.plan?.items?.map { it.from } ?: return
        _stage.value = Stage.Empty
        read(addresses)
    }

    // --- The plan ---

    fun change(change: (Plan) -> Plan) = _stage.update { if (it is Stage.Ready) Stage.Ready(change(it.plan), it.news) else it }

    /** The user has changed the projects, and the plan has to know them. */
    suspend fun projectsChanged() = projects.now().let { all -> change { it.withProjects(all) } }

    /** Takes everything off the desk. Nothing happens to the files. */
    fun clear() {
        if (!isBusy) _stage.value = Stage.Empty
        _news.value = null
    }

    // --- Working ---

    /** SORT NOW. */
    suspend fun sort(isMove: Boolean) {
        val plan = (stage.value as? Stage.Ready)?.plan ?: return
        val target = target.address ?: return
        dropHalves()
        work(Chore.Sort) { sorter.sort(Run(target, isMove, now(), plan.errands()), it) }
    }

    /** Goes on with a sorting that was interrupted. */
    suspend fun goOn() {
        val run = journal.last() ?: return
        work(Chore.Sort) { sorter.sort(run, it) }
    }

    /** Takes away the originals of a sorting that only copied. */
    suspend fun clearOriginals() {
        val run = journal.last() ?: return
        work(Chore.Clear) { sorter.sort(run.copy(isMove = true), it) }
    }

    suspend fun undo() {
        val run = journal.last() ?: return
        work(Chore.Undo) { sorter.undo(run, it) }
    }

    private suspend fun dropHalves() = withContext(Dispatchers.IO) { journal.last()?.let(sorter::dropHalves) }

    /** The user is happy with the last sorting as it is. */
    suspend fun forgetLast() {
        dropHalves()
        journal.forget()
        _last.value = null
    }

    /** For Code Red. The vault is empty by then, and with it the keys to these files. */
    internal suspend fun wipe() {
        journal.forget()
        target.forget()
        withContext(Dispatchers.IO) { VaultFiles(context).eraseAll() }
        _stage.value = Stage.Empty
        _last.value = null
        _parcel.value = null
        _news.value = null
    }

    private suspend fun work(chore: Chore, work: suspend ((Progress) -> Unit) -> Ending) {
        val before = stage.value
        try {
            _news.value = null
            _stage.value = Stage.Working(chore, Progress(0, 0, 0f))
            val end = work(::show)
            _last.value = journal.last()
            val isUntouched = end.problem != null && end.run.errands.none { it.step != Step.Waiting }
            _stage.value = if (isUntouched && before is Stage.Ready) Stage.Ready(before.plan, end.problem) else Stage.Done(chore, end.run, end.problem)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { _last.value = journal.last() }
            _stage.value = Stage.Empty
            throw e
        }
    }

    /** Large files report many times a second, and nobody can see that. */
    private fun show(progress: Progress) = _stage.update { old ->
        val shown = (old as? Stage.Working)?.progress
        if (shown == null || shown.done == progress.done && shown.of == progress.of && progress.share - shown.share < 0.005f) old else Stage.Working(old.chore, progress)
    }

    // --- Sending ---

    suspend fun folders(): List<Sister> = target.address?.let { sisters.all(it, projects.now()) }.orEmpty()

    suspend fun filesOf(sister: Sister): List<Catch> = sisters.files(sister)

    suspend fun pack(sister: Sister) {
        val before = stage.value
        try {
            _news.value = null
            _parcel.value = null
            _stage.value = Stage.Working(Chore.Pack, Progress(0, 0, 0f))
            val result = sisters.zip(sister, ::show)
            _parcel.value = result.zip
            _news.value = result.problem
        } finally {
            _stage.value = before
        }
    }

    fun parcelIsSent() {
        _parcel.value = null
    }

    companion object {
        /** How many files fit on the desk at once. */
        const val MOST = 1_000

        private var one: Desk? = null

        /** There is only one in the whole app. */
        fun of(context: Context): Desk = synchronized(this) { one ?: Desk(context.applicationContext).also { one = it } }

        /** For tests. */
        internal fun use(desk: Desk?) {
            one = desk
        }
    }
}
