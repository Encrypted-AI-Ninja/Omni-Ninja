package com.example.files

import android.content.Context
import android.util.Base64
import com.example.data.SecretList
import com.example.data.VaultFiles
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * A file with a secret in it, locked up in the vault.
 *
 * @property why what was found in it
 * @property from where the open original lies
 * @property isOriginalThere true until the user has the open original taken away
 */
data class Locked(val id: String, val name: String, val size: Long, val time: Long, val why: String, val from: String, val hash: String, val isOriginalThere: Boolean, private val key: String) {
    internal val secret: ByteArray get() = Base64.decode(key, Base64.NO_WRAP)

    internal fun toJson(): String = JSONObject().put("id", id).put("name", name).put("size", size).put("time", time).put("why", why).put("from", from).put("hash", hash).put("there", isOriginalThere).put("key", key).toString()

    internal companion object {
        fun of(json: String): Locked? = try {
            JSONObject(json).run { Locked(getString("id"), getString("name"), getLong("size"), getLong("time"), getString("why"), getString("from"), getString("hash"), getBoolean("there"), getString("key")) }
        } catch (_: JSONException) {
            null
        }
    }
}

/** Files that hold keys or the words of a wallet. They are encrypted like the voice memos, and their keys lie in the vault. */
class Quarantine(context: Context, private val storage: Storage = PhoneStorage(context), private val now: () -> Long = System::currentTimeMillis) {
    private val saved = SecretList(context, "organizer_quarantine")
    private val files = VaultFiles(context)

    /** Newest first. */
    val all: Flow<List<Locked>> = saved.all.map { list -> list.mapNotNull(Locked::of) }

    /**
     * Makes an encrypted copy, reads it back and compares it. Only then it is on the list. The original stays where it is.
     *
     * @return null if this phone could not keep it
     */
    suspend fun lock(from: String, name: String, why: String): Locked? = withContext(Dispatchers.IO) {
        val id = "quarantine_${UUID.randomUUID()}"
        val key = files.newKey()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            files.Writer(id, key).use { out ->
                storage.read(from).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                        out.write(buffer, count)
                        size += count
                    }
                }
            }
            val hash = digest.digest().toHex()
            all.first().find { it.hash == hash && it.from == from }?.let {
                files.delete(id)
                return@withContext it // The same file was sorted before.
            }
            val locked = Locked(id, name, size, now(), why, from, hash, isOriginalThere = true, Base64.encodeToString(key, Base64.NO_WRAP))
            if (hashOf(locked) == hash && saved.change { listOf(locked.toJson()) + it }) return@withContext locked
            files.delete(id)
            null
        } catch (_: IOException) {
            files.delete(id)
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            files.delete(id)
            throw e
        }
    }

    /** What is in the vault, as a hash. Null if it can't be read. */
    private fun hashOf(locked: Locked): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        files.read(locked.id, locked.secret) { digest.update(it) }
        digest.digest().toHex()
    } catch (_: IOException) {
        null
    }

    /** Takes the open original away, after another look at the locked copy. Returns why it did not work, or null. */
    suspend fun removeOriginal(locked: Locked): String? = withContext(Dispatchers.IO) {
        if (hashOf(locked) != locked.hash) return@withContext "The locked copy is damaged, so I left the original alone."
        val now = try {
            if (storage.about(locked.from) == null) null else hashOf(storage, locked.from)
        } catch (_: IOException) {
            return@withContext CANT
        }
        when {
            now == null && !storage.isGone(locked.from) -> Sorter.UNSEEN
            now != null && now != locked.hash -> "The open file has changed since then, so I left it alone. Sort it again."
            now != null && (!storage.mayDelete(locked.from) || !storage.delete(locked.from)) -> CANT
            else -> {
                change(locked) { it.copy(isOriginalThere = false) }
                null
            }
        }
    }

    /** Writes an open copy to a place that the user has picked, compares it and takes the file off the list. Returns why it did not work, or null. */
    suspend fun restore(locked: Locked, to: String): String? = withContext(Dispatchers.IO) {
        try {
            storage.write(to).use { out -> files.read(locked.id, locked.secret) { out.write(it) } }
            if (hashOf(storage, to) != locked.hash) return@withContext "The open copy is not the same, so I kept the locked one."
            delete(locked)
            null
        } catch (_: IOException) {
            "I could not write it there. The locked copy is still here."
        }
    }

    suspend fun delete(locked: Locked) = withContext(Dispatchers.IO) {
        saved.change { list -> list.filterNot { Locked.of(it)?.id == locked.id } }
        files.delete(locked.id)
        Unit
    }

    private suspend fun change(locked: Locked, change: (Locked) -> Locked) = saved.change { list -> list.map { text -> Locked.of(text)?.takeIf { it.id == locked.id }?.let { change(it).toJson() } ?: text } }

    private companion object {
        const val CANT = "Android does not let me take the original away. Please delete it yourself, where it is."
    }
}

internal fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

/** Reads the whole file once. @param tell hears how many bytes were read */
internal suspend fun hashOf(storage: Storage, address: String, tell: (Int) -> Unit = {}): String {
    val digest = MessageDigest.getInstance("SHA-256")
    storage.read(address).use { input ->
        val buffer = ByteArray(256 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
            tell(count)
        }
    }
    return digest.digest().toHex()
}
