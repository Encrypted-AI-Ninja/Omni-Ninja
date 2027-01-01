package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What happened while there was no network, newest first. It is kept in the vault and never leaves the phone. */
class SurvivalLog(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val saved = SecretList(context, "survival_log")

    enum class Kind { Lost, Back, Unsent, Note }

    /** @property time when it happened, in milliseconds since 1970 */
    data class Entry(val time: Long, val kind: Kind, val text: String)

    val all: Flow<List<Entry>> = saved.all.map { it.mapNotNull(::read) }

    /** Returns false when the phone could not save it. */
    suspend fun add(kind: Kind, text: String = ""): Boolean = saved.change { entries -> (listOf(write(kind, text)) + entries).take(MOST) }

    /**
     * Writes down that the network is gone or back. The app and the keyboard both watch it, so what the log already says
     * is not repeated.
     */
    suspend fun networkIs(isReachable: Boolean) = saved.change { entries ->
        val wasLost = entries.mapNotNull(::read).firstOrNull { it.kind == Kind.Lost || it.kind == Kind.Back }?.kind == Kind.Lost
        if (wasLost != isReachable) entries else (listOf(write(if (isReachable) Kind.Back else Kind.Lost, "")) + entries).take(MOST)
    }

    suspend fun clear() = saved.clear()

    private fun write(kind: Kind, text: String) = "${now()} ${kind.name} ${text.trim().take(LONGEST)}"

    private fun read(saved: String): Entry? {
        val parts = saved.split(" ", limit = 3)
        val time = parts[0].toLongOrNull() ?: return null
        val kind = Kind.entries.find { it.name == parts.getOrNull(1) } ?: return null
        return Entry(time, kind, parts.getOrNull(2).orEmpty())
    }

    private companion object {
        const val MOST = 200

        /** In letters. */
        const val LONGEST = 2_000
    }
}
