package com.example.data

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Long lists that would be too large for one secret in the [Vault], such as years of payments. They are cut into pages. Each page is
 * an encrypted file, and only the list of the pages with their keys lies in the vault. A page is never written over: a change makes a
 * new file with a new key, so that a phone that goes out in the middle of it still has the old one.
 */
class Cabinet(context: Context, private val name: String) {
    private val vault = Vault(context)
    private val files = VaultFiles(context)

    /** What was read before, by the name of the file. A file never changes. */
    private val known = ConcurrentHashMap<String, Page>()

    /** @property isWhole false if a part of the page is damaged */
    class Page(val lines: List<String>, val isWhole: Boolean)

    /** Where a page is filed. */
    internal class Slip(val file: String, val key: String, val lines: Int)

    /** The pages by their names. Starts with those of now. */
    val all: Flow<Map<String, Page>> = vault.values(name).mapNotNull(::load).flowOn(Dispatchers.IO)

    /** Null if the pages have been exchanged in the meantime. Then the next list is already on its way. */
    private suspend fun load(saved: String?): Map<String, Page>? {
        val slips = slips(saved)
        known.keys.retainAll(slips.values.map { it.file }.toSet())
        val pages = slips.mapValues { (_, slip) -> read(slip) }
        return if (pages.values.all { it.isWhole } || vault.read(name) == saved) pages else null
    }

    /** What [change] works with: pages to look at and to replace. */
    inner class Desk internal constructor(internal val slips: MutableMap<String, Slip>) {
        internal val added = mutableListOf<String>()

        /** How many lines each page has. */
        val sizes: Map<String, Int> get() = slips.mapValues { it.value.lines }

        /** Empty if there is no such page. */
        operator fun get(page: String): List<String> = slips[page]?.let { read(it).lines }.orEmpty()

        /** Without any lines, the page goes. A line must not have a line break in it. */
        operator fun set(page: String, lines: List<String>) {
            if (lines.isEmpty()) {
                slips.remove(page)
            } else if (lines != get(page)) {
                slips[page] = write(lines).also { added += it.file }
            }
        }
    }

    /** Returns false when the phone could not save it. Then everything is as it was. */
    suspend fun change(change: (Desk) -> Unit): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        var old = emptySet<String>()
        var desk: Desk? = null
        val isSaved = vault.update(name) { saved ->
            val slips = slips(saved)
            old = slips.values.map { it.file }.toSet()
            val open = Desk(slips.toMutableMap()).also { desk = it }
            change(open)
            if (open.slips.isEmpty()) null else toJson(open.slips)
        }
        val now = desk?.slips?.values?.map { it.file }?.toSet().orEmpty()
        val useless = if (isSaved) old + desk?.added.orEmpty() - now else desk?.added.orEmpty()
        for (file in useless) files.delete(file)
        isSaved
    }

    suspend fun clear() {
        change { desk -> for (page in desk.sizes.keys) desk[page] = emptyList() }
    }

    private fun write(lines: List<String>): Slip {
        val file = "page-" + ByteArray(12).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val key = files.newKey()
        try {
            files.Writer(file, key).use { it.write(lines.joinToString("\n", postfix = "\n").toByteArray()) }
        } catch (e: IOException) {
            files.delete(file)
            throw e
        }
        known[file] = Page(lines, isWhole = true)
        return Slip(file, Base64.encodeToString(key, Base64.NO_WRAP), lines.size)
    }

    private fun read(slip: Slip): Page = known[slip.file] ?: run {
        val bytes = ByteArrayOutputStream()
        try {
            files.read(slip.file, Base64.decode(slip.key, Base64.NO_WRAP), bytes::write)
        } catch (_: IOException) {
            // What came before the damage still counts.
        } catch (_: IllegalArgumentException) {
            // The key is none.
        }
        // Behind the last line break is either nothing or a line that was cut off.
        val lines = bytes.toByteArray().decodeToString().split("\n").dropLast(1)
        Page(lines, isWhole = lines.size == slip.lines).also { if (it.isWhole) known[slip.file] = it }
    }

    private fun slips(saved: String?): Map<String, Slip> = try {
        val json = JSONObject(saved ?: "{}")
        json.keys().asSequence().associateWith { page -> json.getJSONObject(page).run { Slip(getString("file"), getString("key"), getInt("lines")) } }
    } catch (_: JSONException) {
        emptyMap()
    }

    private fun toJson(slips: Map<String, Slip>): String =
        JSONObject().apply { for ((page, slip) in slips) put(page, JSONObject().put("file", slip.file).put("key", slip.key).put("lines", slip.lines)) }.toString()
}
