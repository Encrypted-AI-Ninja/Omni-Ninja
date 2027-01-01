package com.example.dictionary

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.data.CloudStop
import com.example.data.Pathways
import com.example.data.SETTINGS
import com.example.data.SavedSwitch
import com.example.grab.Catch
import com.example.grab.Catches
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Folders that some other app keeps the same on the phone and on the computer. */
enum class SyncPlace(val label: String, val about: String) {
    Bridge("PROTON FOLDER", "The bridge folder that goes to your computer through Proton Drive."),
    Drive("GOOGLE FOLDER", "A folder that is synced with Google Drive."),
}

/** How it went with one folder. */
enum class SyncResult {
    /** The file is new, or has new words in it. */
    Written,

    /** There was nothing to do. */
    Same,

    /** The old file could not be read. It is still there under another name. */
    Repaired,

    /** The file comes from a newer version of this app. It was left alone. */
    TooNew,

    /** The folder does not answer, or the phone may not use it any more. */
    Failed,
}

/**
 * Shares the dictionary with other devices: as a file in folders that the user has picked. What another device has put into that file is
 * taken in first. Entries that hold something private are not in it.
 */
class DictionarySync(private val context: Context) {
    private val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
    private val pathways = Pathways(context)
    private val dictionary = LivingDictionary(context)

    /** Whether it happens by itself after each change. */
    val isAutomatic = SavedSwitch(context, "dictionary_syncs")

    val lastSync get() = saved.getLong(LAST, 0)

    /** Why nothing may leave this app right now, or null. */
    val stop: String?
        get() = when {
            pathways.cloudStop == CloudStop.Incognito -> "The incognito shield is up. Take it down first."
            pathways.cloudStop == CloudStop.OfflineMode -> "Offline mode is on. Switch it off first."
            !pathways.handoff.isOn -> "Pathway B is off. It hands files to other apps. You can switch it on in the pathway settings."
            else -> null
        }

    // --- The folders ---

    /** @param folder what Android's folder picker gave back. False if the phone does not let us keep it */
    fun pick(place: SyncPlace, folder: Uri): Boolean = try {
        context.contentResolver.takePersistableUriPermission(folder, RIGHTS)
        val last = folderOf(place)
        saved.edit { putString(key(place), folder.toString()) }
        if (last != null && last != folder) release(last)
        true
    } catch (_: SecurityException) {
        false
    }

    /** The file that is in there stays. */
    fun forget(place: SyncPlace) {
        val folder = folderOf(place) ?: return
        saved.edit { remove(key(place)) }
        release(folder)
    }

    private fun release(folder: Uri) {
        if (SyncPlace.entries.any { folderOf(it) == folder }) return
        try {
            context.contentResolver.releasePersistableUriPermission(folder, RIGHTS)
        } catch (_: SecurityException) {
            // It was gone already.
        }
    }

    /** The name of the picked folder, in a form that can be read aloud. Null if there is none. */
    fun nameOf(place: SyncPlace): String? {
        val folder = folderOf(place) ?: return null
        val path = DocumentsContract.getTreeDocumentId(folder).substringAfterLast(':').trimEnd('/')
        return path.substringAfterLast('/').replace('_', ' ').trim().ifEmpty { "the whole storage" }
    }

    val hasFolder get() = SyncPlace.entries.any { folderOf(it) != null }

    private fun folderOf(place: SyncPlace) = saved.getString(key(place), null)?.toUri()

    private fun key(place: SyncPlace) = "dictionary_folder_${place.name}"

    // --- The sync ---

    /** Nothing happens while [stop] says so. */
    suspend fun sync(): Map<SyncPlace, SyncResult> = withContext(Dispatchers.IO) {
        turn.withLock {
            if (stop != null) return@withLock emptyMap()
            val files = SyncPlace.entries.mapNotNull { place -> folderOf(place)?.let { place to SharedFile(context, it) } }
            // First what the others know, so that each folder gets everything.
            val seen = files.associate { (place, file) -> place to orNull(place) { Seen(file.read()) } }
            dictionary.merge(seen.values.mapNotNull { it?.book })
            val results = files.associate { (place, file) ->
                val before = seen[place]
                place to (if (before == null) SyncResult.Failed else orNull(place) { update(file, before) } ?: SyncResult.Failed)
            }
            if (results.values.any { it == SyncResult.Written || it == SyncResult.Same || it == SyncResult.Repaired }) saved.edit { putLong(LAST, System.currentTimeMillis()) }
            results
        }
    }

    private suspend fun update(file: SharedFile, before: Seen): SyncResult {
        var seen = before
        repeat(TRIES) {
            if (seen.reading == BookFormat.Reading.TooNew) return SyncResult.TooNew
            val book = dictionary.load().shareable
            if (seen.book?.saysTheSameAs(book) == true) return SyncResult.Same
            // The computer may have written something in the meantime.
            val now = Seen(file.read())
            if (now.text == seen.text) {
                if (seen.isDamaged) file.keepDamaged(seen.text!!)
                file.write(BookFormat.write(book, forThisPhone = false))
                return if (seen.isDamaged) SyncResult.Repaired else SyncResult.Written
            }
            now.book?.let { dictionary.merge(listOf(it)) }
            seen = now
        }
        return SyncResult.Failed
    }

    private class Seen(val text: String?) {
        val reading = text?.takeIf { it.isNotBlank() }?.let { BookFormat.read(it) }
        val book = (reading as? BookFormat.Reading.Good)?.book
        val isDamaged get() = reading == BookFormat.Reading.Damaged
    }

    private inline fun <T : Any> orNull(place: SyncPlace, work: () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        Log.w(TAG, "$place: ${e.javaClass.simpleName}")
        null
    } catch (e: RuntimeException) {
        // The folder belongs to another app, and each has its own way to say no.
        Log.w(TAG, "$place: ${e.javaClass.simpleName}")
        null
    }

    // --- By hand ---

    /** Opens Android's share window with the file. False if no app takes it. */
    suspend fun share(): Boolean {
        val catches = Catches(context)
        val file = withContext(Dispatchers.IO) {
            catches.clean()
            catches.place(BookFormat.FILE).apply { writeText(BookFormat.write(dictionary.load().shareable, forThisPhone = false)) }
        }
        return Catches.share(context, listOf(Catch(file, catches.uriOf(file), "application/json")))
    }

    /** For Code Red. The files in the folders stay, but this phone does not know them any more. */
    fun forgetAll() {
        DictionarySyncJob.cancel(context)
        isAutomatic.isOn = false
        SyncPlace.entries.forEach(::forget)
        saved.edit { remove(LAST) }
    }

    private companion object {
        const val TAG = "DictionarySync"
        const val LAST = "dictionary_last_sync"
        const val TRIES = 3
        const val RIGHTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** One after the other: the button and the job may come at the same time. */
        val turn = Mutex()
    }
}

/** Syncs the dictionary by itself, some time after it has changed. */
class DictionarySyncJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(job: JobParameters): Boolean {
        scope.launch {
            val sync = DictionarySync(this@DictionarySyncJob)
            if (sync.isAutomatic.isOn) sync.sync()
            jobFinished(job, false)
        }
        return true
    }

    /** Android needs the room for something else. It may start over later. */
    override fun onStopJob(job: JobParameters) = true

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val JOB = 5_201

        /** In milliseconds after the last change. More changes in this time move it back, so that one file holds them all. */
        internal const val SOONEST = 120_000L
        private const val LATEST = 1_800_000L

        /** Does nothing if the user does not want it or has no folder for it. */
        fun plan(context: Context) {
            val sync = DictionarySync(context)
            if (!sync.isAutomatic.isOn || !sync.hasFolder || sync.stop != null) return
            val job = JobInfo.Builder(JOB, ComponentName(context, DictionarySyncJob::class.java)).setMinimumLatency(SOONEST).setOverrideDeadline(LATEST).build()
            context.getSystemService(JobScheduler::class.java)?.schedule(job)
        }

        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java)?.cancel(JOB)
        }
    }
}
