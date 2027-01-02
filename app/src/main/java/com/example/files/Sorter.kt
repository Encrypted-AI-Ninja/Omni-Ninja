package com.example.files

import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** How far the work is. Bytes are counted twice: once for the copy and once for the comparison. */
data class Progress(val done: Int, val of: Int, val share: Float)

/** How a sorting or an undoing ended. @property problem what stopped it or went wrong as a whole, in plain words */
class Ending(val run: Run, val problem: String? = null)

/**
 * Does what stands in the plan: copies each file, reads the copy back, compares it, and only then takes the original away, if the user
 * wanted that. Each step stands in the journal before the next one begins. Nothing is ever overwritten.
 */
class Sorter(private val storage: Storage, private val journal: Journal, private val quarantine: Quarantine, private val vaultFolder: String) {
    /** Starts a sorting, or goes on with one that was interrupted. Cancelling it leaves no half copies behind. */
    suspend fun sort(start: Run, tell: (Progress) -> Unit = {}): Ending = withContext(Dispatchers.IO) {
        lack(start)?.let { return@withContext Ending(start, it) }
        val names = try {
            storage.list(start.target)
            Names()
        } catch (_: IOException) {
            return@withContext Ending(start, "I can't get into the folder any more. Please pick it again.")
        }
        val pen = journal.open(start.copy(isDone = false)) ?: return@withContext Ending(start, "This phone can't keep a journal right now, so I touched nothing. Please try again.")
        val errands = start.errands.toMutableList()
        val count = Counter(errands, tell)
        var problem: String? = null
        pen.use {
            fun note(at: Int, errand: Errand) {
                errands[at] = errand
                pen.note(at, errand)
            }
            for (i in errands.indices) {
                currentCoroutineContext().ensureActive()
                count.at(i)
                val errand = errands[i]
                if (errand.step == Step.Locked || errand.step == Step.Undone) continue
                val isOld = errand.isSafe
                if (!isOld) {
                    if (isFull(start.target, errand)) {
                        problem = "The phone is full. ${errands.size - i} files still wait, and nothing is lost."
                        break
                    }
                    if (errand.secret != null) note(i, lock(errand)) else copy(start.target, errand, names, count) { note(i, it) }
                }
                if (start.isMove && errands[i].isSafe && !errands[i].isOriginalGone) note(i, takeAway(errands[i], isCompared = !isOld, count))
            }
            if (problem == null) pen.done()
        }
        Ending(start.copy(errands = errands.toList(), isDone = problem == null), problem)
    }

    private suspend fun lock(errand: Errand): Errand {
        if (storage.about(errand.from) == null) return errand.copy(step = Step.Failed, problem = GONE)
        return if (quarantine.lock(errand.from, errand.name, errand.secret.orEmpty()) != null) errand.copy(step = Step.Locked, problem = null) else errand.copy(step = Step.Failed, problem = "I could not lock it up. It still lies in the open.")
    }

    /** The names in each new folder, so that a folder is read only once. */
    private inner class Names {
        private val known = mutableMapOf<String, MutableList<About>>()

        fun of(folder: String) = known.getOrPut(folder) { storage.list(folder).toMutableList() }

        fun forget(folder: String) = known.remove(folder)
    }

    private suspend fun copy(target: String, errand: Errand, names: Names, count: Counter, note: (Errand) -> Unit) {
        val original = storage.about(errand.from)
        // Half a copy from before a crash. Without its original, it may be all that is left.
        if (errand.step == Step.Copying && errand.to != null) {
            if (original == null) return note(errand.copy(step = Step.Failed, problem = leftIn(errand)))
            storage.delete(errand.to)
        }
        val fresh = errand.copy(step = Step.Waiting, to = null, hash = null, time = original?.changed, problem = null)
        if (original == null) return note(fresh.copy(step = Step.Failed, problem = GONE))
        var to: String? = null
        try {
            val folder = storage.folder(target, errand.folder, isMade = true)!!
            val twin = names.of(folder).find { it.size >= 0 && it.size == errand.size && it.name.equals(errand.newName, ignoreCase = true) }
            if (twin != null) {
                val hash = hashOf(storage, errand.from, count::read)
                if (hash == hashOf(storage, twin.address, count::read)) return note(fresh.copy(step = Step.There, to = twin.address, hash = hash))
            }
            val name = freeName(errand.newName, names.of(folder).map { it.name })
            to = try {
                storage.create(folder, name)
            } catch (_: IOException) {
                // Somebody else has put a file there in the meantime.
                names.forget(folder)
                storage.create(folder, freeName(errand.newName, names.of(folder).map { it.name }))
            }
            note(fresh.copy(step = Step.Copying, to = to))
            val (size, hash) = pour(errand.from, to, count)
            val about = storage.about(to)
            if (about != null && about.size >= 0 && about.size != size || hashOf(storage, to, count::read) != hash) throw IOException("the copy is not the same")
            original.changed?.let { storage.setTime(to, it) }
            names.of(folder) += About(to, about?.name ?: name, size, null)
            note(fresh.copy(step = Step.Copied, to = to, hash = hash))
        } catch (e: CancellationException) {
            to?.let(storage::delete)
            note(fresh)
            throw e
        } catch (_: IOException) {
            to?.let(storage::delete)
            note(fresh.copy(step = Step.Failed, problem = "I could not copy it. The original is untouched."))
        } catch (_: SecurityException) {
            to?.let(storage::delete)
            note(fresh.copy(step = Step.Failed, problem = "Android did not let me read it. The original is untouched."))
        }
    }

    /** Copies in small pieces, so that the longest video needs no more memory than a letter. Returns the size and the hash. */
    private suspend fun pour(from: String, to: String, count: Counter): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        storage.read(from).use { input ->
            storage.write(to).use { out ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                    size += read
                    count.read(read)
                }
                out.flush()
                // Really on the disk, and not only on its way: the original may go next.
                if (out is FileOutputStream) try {
                    out.fd.sync()
                } catch (_: IOException) {
                    // A stream to another app has no disk.
                }
            }
        }
        return size to digest.digest().toHex()
    }

    /** @param isCompared true if the copy was compared with the original just now */
    private suspend fun takeAway(errand: Errand, isCompared: Boolean, count: Counter): Errand = try {
        when {
            storage.about(errand.from) == null -> if (storage.isGone(errand.from)) errand.copy(isOriginalGone = true, problem = null) else errand.copy(problem = UNSEEN)
            errand.step == Step.There && (place(errand.from) == null || place(errand.to!!) == null) -> errand.copy(problem = "It may be the very same file that lies there already, so I left it alone.")
            errand.step == Step.There && place(errand.from).equals(place(errand.to!!), ignoreCase = true) -> errand.copy(problem = "It lay in that folder already, so it stays where it is.")
            isCompared && hasChanged(errand) -> errand.copy(problem = CHANGED)
            !storage.mayDelete(errand.from) -> errand.copy(problem = STAYS)
            !isCompared && hashOf(storage, errand.to!!, count::read) != errand.hash -> errand.copy(problem = "The copy has changed since then, so I left the original alone.")
            !isCompared && hashOf(storage, errand.from, count::read) != errand.hash -> errand.copy(problem = CHANGED)
            storage.delete(errand.from) -> errand.copy(isOriginalGone = true, problem = null)
            else -> errand.copy(problem = STAYS)
        }
    } catch (_: IOException) {
        errand.copy(problem = STAYS)
    }

    private fun place(address: String) = storage.place(address)

    /** Another app may have gone on writing while it was copied. */
    private fun hasChanged(errand: Errand): Boolean {
        val now = storage.about(errand.from) ?: return true
        val copy = errand.to?.let(storage::about)?.size ?: -1
        return now.changed != errand.time || now.size >= 0 && copy >= 0 && now.size != copy
    }

    /** Takes away what was cut off in the middle, for a sorting that nobody goes on with. */
    fun dropHalves(run: Run) {
        for (errand in run.errands) if (errand.step == Step.Copying && errand.to != null && storage.about(errand.from) != null) storage.delete(errand.to)
    }

    /**
     * Takes back what the last sorting did: copies go, and originals that were taken away come back first. What the user has changed
     * in the meantime stays. What is in quarantine stays there, too.
     */
    suspend fun undo(run: Run, tell: (Progress) -> Unit = {}): Ending = withContext(Dispatchers.IO) {
        try {
            storage.list(run.target)
        } catch (_: IOException) {
            return@withContext Ending(run, "I can't get into the folder with the sorted files any more. Please pick that folder again, then tap UNDO IT. Your files are still in it.")
        }
        val pen = journal.open(run) ?: return@withContext Ending(run, "This phone can't keep a journal right now, so I touched nothing. Please try again.")
        val errands = run.errands.toMutableList()
        val count = Counter(errands, tell)
        pen.use {
            for (i in errands.indices.reversed()) {
                currentCoroutineContext().ensureActive()
                count.at(errands.size - 1 - i)
                errands[i] = takeBack(run.target, errands[i], count)
                pen.note(i, errands[i])
            }
        }
        for (name in run.errands.map { it.folder }.distinct().filter { it.isNotEmpty() }) {
            try {
                storage.folder(run.target, name, isMade = false)?.let(storage::deleteIfEmpty)
            } catch (_: IOException) {
                // An empty folder hurts nobody.
            }
        }
        val left = errands.count { it.step != Step.Undone && it.step != Step.Locked && it.step != Step.Waiting && it.step != Step.Failed }
        if (left == 0) journal.forget()
        Ending(run.copy(errands = errands.toList()), if (left == 0) null else "$left ${if (left == 1) "file stays" else "files stay"} where I put them. The reasons are in the list.")
    }

    private suspend fun takeBack(target: String, errand: Errand, count: Counter): Errand = try {
        val to = errand.to
        val done = errand.copy(step = Step.Undone, to = null, problem = null)
        when {
            errand.step == Step.Copying && to != null -> if (storage.about(errand.from) == null) errand.copy(problem = leftIn(errand)) else {
                storage.delete(to)
                done
            }
            !errand.isSafe || to == null -> errand
            storage.about(to) == null -> if (storage.about(errand.from) != null) done else errand.copy(problem = "The copy is not there any more.")
            hashOf(storage, to, count::read) != errand.hash -> errand.copy(problem = "You have changed this file since then, so I left it in ${errand.folder}.")
            // Another file may have the old name by now. Then this copy is the last one.
            storage.about(errand.from) != null && !errand.isOriginalGone && (errand.step == Step.There || hashOf(storage, errand.from, count::read) == errand.hash) -> if (errand.step == Step.There || storage.delete(to)) done else errand.copy(problem = "Android did not let me take the copy away.")
            else -> {
                val back = storage.again(errand.from, errand.name) ?: storage.folder(target, BACK, isMade = true)!!.let { folder -> storage.create(folder, freeName(errand.name, storage.list(folder).map { it.name })) }
                val isSame = try {
                    pour(to, back, count).second == errand.hash && hashOf(storage, back, count::read) == errand.hash
                } catch (e: CancellationException) {
                    storage.delete(back)
                    throw e
                } catch (_: IOException) {
                    false
                }
                if (isSame) {
                    errand.time?.let { storage.setTime(back, it) }
                    if (errand.step == Step.Copied) storage.delete(to)
                    done.copy(to = back)
                } else {
                    storage.delete(back)
                    errand.copy(problem = "I could not bring it back. It is still in ${errand.folder}.")
                }
            }
        }
    } catch (_: IOException) {
        errand.copy(problem = "I could not reach it. It is still in ${errand.folder}.")
    }

    /** Whether all of it fits. Null if it does, or if nobody knows. */
    private fun lack(run: Run): String? {
        val (secrets, files) = run.errands.filter { !it.isSafe && it.step != Step.Locked && it.step != Step.Undone }.partition { it.secret != null }
        fun sum(errands: List<Errand>) = errands.sumOf { it.size.coerceAtLeast(0) }
        // When moving, each original makes room for the next.
        val need = if (run.isMove) files.partition { storage.mayDelete(it.from) }.let { (going, staying) -> sum(staying) + (going.maxOfOrNull { it.size } ?: 0) } else sum(files)
        for ((place, bytes) in listOf(run.target to need, vaultFolder to sum(secrets))) {
            val room = storage.room(place) ?: continue
            if (bytes > 0 && bytes + RESERVE > room) return "There is not enough room. This needs ${sizeOf(bytes)}, and ${sizeOf((room - RESERVE).coerceAtLeast(0))} are free. Leave out some large files, or make room first."
        }
        return null
    }

    private fun isFull(target: String, errand: Errand) = storage.room(if (errand.secret != null) vaultFolder else target)?.let { it < errand.size + RESERVE } == true

    private class Counter(private val errands: List<Errand>, private val tell: (Progress) -> Unit) {
        private val all = errands.sumOf { it.size.coerceAtLeast(0) * 2 + STEP }
        private var bytes = 0L
        private var done = 0
        private var floor = 0L

        fun at(i: Int) {
            done = i
            floor = errands.take(i).sumOf { it.size.coerceAtLeast(0) * 2 + STEP }
            bytes = 0
            show()
        }

        fun read(count: Int) {
            bytes += count
            show()
        }

        private fun show() = tell(Progress(done, errands.size, ((floor + bytes).toFloat() / all.coerceAtLeast(1)).coerceIn(0f, 1f)))

        private companion object {
            /** What a file costs besides its bytes. */
            const val STEP = 50_000L
        }
    }

    companion object {
        /** In bytes. A phone that is full to the brim stops working. */
        const val RESERVE = 200L * 1024 * 1024

        /** Where files go whose old place is closed for this app. */
        const val BACK = "Back-from-sorting"
        private const val CHANGED = "The original has changed since then, so I left it alone."
        internal const val UNSEEN = "I can't see the original any more. Please look yourself whether it still lies there."
        private fun leftIn(errand: Errand) = "I can't find the original any more. What I have of it is in ${errand.folder}."
        private const val GONE = "It is not there any more, or the other app does not hand it over again."
        const val STAYS = "The copy is safe, but Android does not let me take the original away."
    }
}

/** 3.2 GB */
internal fun sizeOf(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}
