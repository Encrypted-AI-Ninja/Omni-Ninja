package com.example.files

import android.content.Context
import android.util.Base64
import com.example.data.Vault
import com.example.data.VaultFiles
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * How far a file has come.
 *
 * [Copying] stands in the journal before the first byte, so that half a copy can be found again after a crash. [Copied] means that the
 * copy was read back and is the same. [There] means that the same file was in the folder already.
 */
enum class Step { Waiting, Copying, Copied, There, Locked, Failed, Undone }

/**
 * One file and what happens to it.
 *
 * @property folder the name of its new folder. Empty if it goes into the vault
 * @property to the address of its copy
 * @property hash of what was copied
 * @property time when the original was changed last, in milliseconds, if anybody knows
 * @property isOriginalGone true once the original was taken away
 * @property problem what went wrong, in plain words
 */
data class Errand(
    val from: String,
    val name: String,
    val size: Long,
    val folder: String,
    val newName: String,
    val secret: String? = null,
    val step: Step = Step.Waiting,
    val to: String? = null,
    val hash: String? = null,
    val time: Long? = null,
    val isOriginalGone: Boolean = false,
    val problem: String? = null,
) {
    /** True once there is a copy that was compared. */
    val isSafe get() = step == Step.Copied || step == Step.There

    internal fun toJson() = JSONObject().put("from", from).put("name", name).put("size", size).put("folder", folder).put("newName", newName).putOpt("secret", secret)
        .put("step", step.name).putOpt("to", to).putOpt("hash", hash).putOpt("time", time).put("gone", isOriginalGone).putOpt("problem", problem)

    internal companion object {
        fun of(json: JSONObject) = json.run {
            fun text(name: String) = if (has(name)) getString(name) else null
            Errand(
                getString("from"), getString("name"), getLong("size"), getString("folder"), getString("newName"), text("secret"),
                Step.entries.find { it.name == getString("step") } ?: Step.Waiting, text("to"), text("hash"), if (has("time")) getLong("time") else null, getBoolean("gone"), text("problem"),
            )
        }
    }
}

/**
 * One sorting, from SORT NOW to its undoing.
 *
 * @property target the address of the folder in which the new folders are
 * @property isMove true if the originals are to be taken away after the copies were compared
 * @property isDone false while it runs, and after it was interrupted
 */
data class Run(val target: String, val isMove: Boolean, val time: Long, val errands: List<Errand>, val isDone: Boolean = false)

/**
 * What was done to which file, written down at each step. That is how an interrupted sorting can go on, and how the last one can be
 * undone. It is encrypted like a memo: its key lies in the vault.
 */
class Journal(context: Context) {
    private val vault = Vault(context)
    private val files = VaultFiles(context)

    /** The last sorting, as far as it came. Null if there is none, or if it can't be read any more. */
    suspend fun last(): Run? = withContext(Dispatchers.IO) {
        try {
            val place = JSONObject(vault.read(NAME) ?: return@withContext null)
            val all = ByteArrayOutputStream()
            files.read(place.getString("id"), Base64.decode(place.getString("key"), Base64.NO_WRAP)) { all.write(it) }
            // A line that was cut off by a crash is missing its end.
            val lines = all.toString("UTF-8").split('\n').dropLast(1)
            val first = JSONObject(lines.firstOrNull() ?: return@withContext null)
            val count = first.getInt("count")
            if (lines.size <= count) return@withContext null
            val errands = lines.subList(1, count + 1).mapTo(ArrayList()) { Errand.of(JSONObject(it)) }
            var run = Run(first.getString("target"), first.getBoolean("move"), first.getLong("time"), errands, first.getBoolean("done"))
            for (line in lines.drop(count + 1)) JSONObject(line).let { news -> if (news.has("at")) errands[news.getInt("at")] = Errand.of(news) else run = run.copy(isDone = news.getBoolean("done")) }
            run
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Opens a new journal in the place of the old one. Null if this phone can't keep it. Then nothing may be touched either. */
    suspend fun open(run: Run): Pen? = withContext(Dispatchers.IO) {
        val old = idOfLast()
        val id = "journal_${UUID.randomUUID()}"
        val key = files.newKey()
        try {
            val pen = Pen(files.Writer(id, key))
            pen.line(JSONObject().put("target", run.target).put("move", run.isMove).put("time", run.time).put("done", run.isDone).put("count", run.errands.size))
            run.errands.forEach { pen.line(it.toJson()) }
            pen.keep()
            if (vault.write(NAME, JSONObject().put("id", id).put("key", Base64.encodeToString(key, Base64.NO_WRAP)).toString())) {
                old?.let(files::delete)
                pen
            } else {
                pen.close()
                files.delete(id)
                null
            }
        } catch (_: IOException) {
            files.delete(id)
            null
        }
    }

    suspend fun forget() = withContext(Dispatchers.IO) {
        idOfLast()?.let(files::delete)
        vault.remove(NAME)
    }

    private suspend fun idOfLast() = try {
        vault.read(NAME)?.let { JSONObject(it).getString("id") }
    } catch (_: JSONException) {
        null
    }

    /** Writes the news behind what is there already. */
    class Pen internal constructor(private val out: VaultFiles.Writer) : Closeable {
        internal fun line(what: JSONObject) = out.write("$what\n".toByteArray())

        /** From here on, the next start knows it. */
        internal fun keep() = out.flush()

        fun note(at: Int, errand: Errand) {
            line(errand.toJson().put("at", at))
            keep()
        }

        fun done(isDone: Boolean = true) {
            line(JSONObject().put("done", isDone))
            keep()
        }

        override fun close() = out.close()
    }

    private companion object {
        const val NAME = "organizer_journal"
    }
}
