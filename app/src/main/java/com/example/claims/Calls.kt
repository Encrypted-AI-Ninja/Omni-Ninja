package com.example.claims

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import com.example.data.Cabinet
import com.example.data.Saved
import com.example.data.SecretList
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * The text of a call, as the phone has written it down.
 *
 * @property id the same whenever the same text comes again
 * @property claim the id of the claim it belongs to, or null
 */
data class CallNote(val id: String, val title: String, val day: Day, val text: String, val findings: Findings? = null, val claim: String? = null) {
    fun toJson(): String = JSONObject().put("id", id).put("title", title).put("day", day.toString()).put("text", text).put("claim", claim).put("findings", findings?.toJson()).toString()

    companion object {
        /** In letters: about four hours of talking. */
        const val LONGEST = 250_000

        /** A new one. The title is its first line if it has none. Null if there is nothing in it. */
        fun make(text: String, title: String?, day: Day): CallNote? {
            val words = text.replace("\u0000", "").replace("\r\n", "\n").trim().take(LONGEST)
            if (words.isEmpty()) return null
            val id = MessageDigest.getInstance("SHA-256").digest(words.replace(Regex("\\s+"), " ").toByteArray()).take(12).joinToString("") { "%02x".format(it) }
            val name = title?.trim()?.takeIf { it.isNotEmpty() } ?: words.lineSequence().first().trim()
            return CallNote(id, name.take(60), day, words)
        }

        fun of(json: String): CallNote? = try {
            JSONObject(json).run {
                Day.parse(getString("day"))?.let { day -> CallNote(getString("id"), getString("title"), day, getString("text"), optJSONObject("findings")?.let(Findings::of), optString("claim").takeIf { it.isNotEmpty() && !isNull("claim") }) }
            }
        } catch (_: JSONException) {
            null
        }
    }
}

/** The user's call notes, encrypted. */
class Calls(context: Context) {
    private val pages = Cabinet(context, "calls")

    /** Newest first. */
    val all: Flow<List<CallNote>> = pages.all.map { all -> all.values.mapNotNull { page -> page.lines.firstOrNull()?.let(CallNote::of) }.sortedByDescending { it.day } }

    enum class Kept { New, Known, NotSaved, Full }

    suspend fun add(note: CallNote): Kept {
        var kept = Kept.New
        val isSaved = pages.change { desk ->
            kept = if (note.id in desk.sizes) Kept.Known else if (desk.sizes.size >= MOST) Kept.Full else Kept.New
            if (kept == Kept.New) desk[note.id] = listOf(note.toJson())
        }
        return if (isSaved) kept else Kept.NotSaved
    }

    /** Changes the note as it is saved now. Does nothing if it is gone. */
    suspend fun change(id: String, change: (CallNote) -> CallNote): Boolean = pages.change { desk -> desk[id].firstOrNull()?.let(CallNote::of)?.let { desk[id] = listOf(change(it).toJson()) } }

    suspend fun delete(id: String): Boolean = pages.change { it[id] = emptyList() }

    private companion object {
        const val MOST = 500
    }
}

/** Reads a text that the user has shared or picked. Null if it can't be opened or is no text. */
internal suspend fun readLetters(context: Context, file: Uri, most: Int = 2 * CallNote.LONGEST): String? = readBytes(context, file, most)?.let(Letters::of)

/** Null if it can't be opened. Reads no more than [most] bytes. */
internal suspend fun readBytes(context: Context, file: Uri, most: Int): ByteArray? = withContext(Dispatchers.IO) {
    try {
        // Another app could ask for one of this app's own files.
        if (file.scheme != "content" || file.authority.orEmpty().startsWith(context.packageName)) return@withContext null
        context.contentResolver.openInputStream(file)?.use { input ->
            val out = ByteArrayOutputStream()
            val piece = ByteArray(64 * 1024)
            while (out.size() < most) {
                val count = input.read(piece, 0, minOf(piece.size, most - out.size()))
                if (count < 0) break
                out.write(piece, 0, count)
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null // The file belongs to another app, and each has its own way to say no.
    }
}

/**
 * A folder that the user has picked. Whenever the app is opened, it looks there for new texts. It never looks while it is closed, and
 * it changes nothing in the folder.
 */
class CallFolder(private val context: Context) {
    private val saved = Saved.text(context, "calls_folder")
    private val seen = SecretList(context, "calls_seen")
    private val phone = context.contentResolver

    /** True while there is a folder. */
    val isPicked: Flow<Boolean> = saved.changes.map { it.isNotEmpty() }

    /** @param folder what Android's folder picker gave back */
    fun pick(folder: Uri) {
        forget()
        phone.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        saved.value = folder.toString()
    }

    fun forget() {
        val folder = saved.value.takeIf { it.isNotEmpty() }?.toUri() ?: return
        saved.value = ""
        try {
            phone.releasePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // It was gone already.
        }
    }

    /** @property isLost true if the folder does not answer any more */
    data class Look(val new: Int, val isLost: Boolean = false)

    private class Entry(val id: String, val name: String, val type: String, val time: Long, val size: Long) {
        val isText get() = type.startsWith("text/") && "html" !in type && "csv" !in type || name.substringAfterLast('.', "").lowercase() in setOf("txt", "md", "text")
    }

    /** Takes in the texts that were not there the last time. What the user has deleted in the app stays away. */
    suspend fun look(): Look = withContext(Dispatchers.IO) {
        val tree = saved.value.takeIf { it.isNotEmpty() }?.toUri() ?: return@withContext Look(0)
        val entries = try {
            list(tree)
        } catch (_: IOException) {
            return@withContext Look(0, isLost = true)
        } catch (_: RuntimeException) {
            return@withContext Look(0, isLost = true)
        }
        val known = seen.all.first().toSet()
        val calls = Calls(context)
        var new = 0
        val done = mutableListOf<String>()
        for (entry in entries.filter { it.isText && it.size <= BIGGEST }.sortedByDescending { it.time }.take(MOST)) {
            val sign = "${entry.id}|${entry.time}|${entry.size}".hashCode().toString(36) + entry.size.toString(36)
            if (sign in known) continue
            val text = readLetters(context, DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)) ?: continue
            val note = CallNote.make(text, entry.name.substringBeforeLast('.'), if (entry.time > 0) Day.of(entry.time) else Day.today())
            when (note?.let { calls.add(it) }) {
                Calls.Kept.New -> new++
                Calls.Kept.NotSaved, Calls.Kept.Full -> continue // Next time.
                Calls.Kept.Known, null -> Unit
            }
            done += sign
        }
        if (done.isNotEmpty()) seen.change { (it + done).takeLast(MOST_SEEN) }
        Look(new)
    }

    private fun list(tree: Uri): List<Entry> {
        val inside = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        return phone.query(inside, columns, null, null, null)?.use { rows ->
            // Not every folder tells everything, or in this order.
            fun text(column: String) = rows.getColumnIndex(column).takeIf { it >= 0 }?.let(rows::getString).orEmpty()
            fun number(column: String) = rows.getColumnIndex(column).takeIf { it >= 0 && !rows.isNull(it) }?.let(rows::getLong) ?: 0
            buildList {
                while (rows.moveToNext()) add(Entry(text(Document.COLUMN_DOCUMENT_ID), text(Document.COLUMN_DISPLAY_NAME), text(Document.COLUMN_MIME_TYPE), number(Document.COLUMN_LAST_MODIFIED), number(Document.COLUMN_SIZE)))
            }
        } ?: throw IOException("the folder does not answer")
    }

    private companion object {
        const val BIGGEST = 2_000_000L
        const val MOST = 300
        const val MOST_SEEN = 2_000
    }
}
