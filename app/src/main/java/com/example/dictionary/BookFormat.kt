package com.example.dictionary

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The dictionary as a text. In the vault and in the file for other devices it has the same form. That form is described in
 * tools/voice_dictionary_mcp/README.md. A change that older versions can't read needs a new [VERSION].
 */
object BookFormat {
    const val FILE = "living_voice_dictionary.json"
    const val NAME = "living_voice_dictionary"
    const val VERSION = 1

    /** In letters. The largest book that there can be is smaller. */
    const val BIGGEST = 2_000_000

    sealed interface Reading {
        class Good(val book: Book) : Reading

        /** It was written by a newer version of this app. */
        data object TooNew : Reading

        /** It is something else, or only half of it is there. */
        data object Damaged : Reading
    }

    /** @param forThisPhone true adds what other devices don't need to know */
    fun write(book: Book, forThisPhone: Boolean = true): String = JSONObject()
        .put("format", NAME)
        .put("version", VERSION)
        .put("cleared", book.cleared)
        .put("entries", list(book.entries.sortedBy { it.id }) { write(it, forThisPhone) })
        .put("noise", list(book.noise.sortedBy { it.id }) { JSONObject().put("line", it.line).put("on", it.isOn).put("changed", it.changed) })
        .put("gone", list(book.gone.sortedBy { it.id }) { JSONObject().put("id", it.id).put("changed", it.changed) })
        .apply {
            if (forThisPhone) put("suspects", list(book.suspects) { JSONObject().put("id", it.id).put("times", it.times).put("changed", it.changed) })
        }
        .run { if (forThisPhone) toString() else toString(2) }

    private fun write(entry: Entry, forThisPhone: Boolean) = JSONObject()
        .put("heard", entry.heard)
        .put("meant", entry.meant)
        .put("context", entry.context)
        .put("anywhere", entry.isAnywhere)
        .put("typed", entry.isTyped)
        .put("by_hand", entry.byHand)
        .put("by_ai", entry.byAi)
        .put("undone", entry.undone)
        .put("kept", entry.kept)
        .put("used", entry.used)
        .put("changed", entry.changed)
        .apply { if (forThisPhone) put("stays_here", entry.staysHere) }

    private fun <T> list(all: List<T>, write: (T) -> JSONObject) = JSONArray().apply { for (one in all) put(write(one)) }

    /**
     * Takes what makes sense and leaves out single entries that don't.
     *
     * @param now a clock that runs ahead would make its entries the newest for ever, so nothing is newer than this
     */
    fun read(text: String, now: Long = System.currentTimeMillis()): Reading {
        if (text.length > BIGGEST) return Reading.Damaged
        return try {
            val all = JSONObject(text.removePrefix("\uFEFF"))
            when {
                all.optString("format") != NAME -> Reading.Damaged
                all.getInt("version") > VERSION -> Reading.TooNew
                else -> Reading.Good(read(all, now))
            }
        } catch (_: JSONException) {
            Reading.Damaged
        }
    }

    private fun read(all: JSONObject, now: Long): Book {
        fun JSONObject.time(name: String) = optLong(name).coerceIn(0, now)
        fun JSONObject.text(name: String) = if (isNull(name)) throw JSONException("no $name") else getString(name)
        fun JSONObject.count(name: String) = optInt(name).coerceIn(0, 100_000)
        val read = Book(
            entries = all.each("entries") { one ->
                Entry(
                    Words.plain(one.text("heard")),
                    tidy(one.text("meant")),
                    Words.plain(one.optString("context")),
                    one.optBoolean("anywhere"),
                    one.optBoolean("typed"),
                    one.count("by_hand"),
                    one.count("by_ai"),
                    one.count("undone"),
                    one.count("kept"),
                    one.optBoolean("stays_here"),
                    one.time("used"),
                    one.time("changed"),
                ).takeIf { whyNot(it.heard, it.meant) == null && it.context.length <= Book.LONGEST_CONTEXT }
            },
            noise = all.each("noise") { one -> NoiseLine(Words.plain(one.text("line")), one.optBoolean("on", true), one.time("changed")).takeIf { it.line.length in 1..Book.LONGEST_LINE } },
            gone = all.each("gone") { one -> Gone(one.text("id"), one.time("changed")).takeIf { ID.matches(it.id) } },
            suspects = all.each("suspects") { one -> Suspect(one.text("id"), one.count("times"), one.time("changed")).takeIf { ID.matches(it.id) } },
            cleared = all.time("cleared"),
        )
        // Throws out doubles and keeps to the limits.
        return Book(suspects = read.suspects).mergedWith(read).let { it.copy(entries = it.entries.map { one -> one.copy(staysHere = read.find(one.id)?.staysHere ?: false) }) }
    }

    private fun <T : Any> JSONObject.each(name: String, read: (JSONObject) -> T?): List<T> {
        val all = optJSONArray(name) ?: return emptyList()
        return (0 until all.length()).mapNotNull { i ->
            try {
                all.optJSONObject(i)?.let(read)
            } catch (_: JSONException) {
                null
            }
        }
    }

    /** One line without anything that could upset a text field. */
    fun tidy(text: String) = text.replace(Regex("[\\p{Cntrl}\\p{Cf}\\s]+"), " ").trim()

    /** Why these words can't be an entry, or null. [heard] has to be plain already. */
    fun whyNot(heard: String, meant: String): String? = when {
        heard.isEmpty() -> "Write what the phone hears."
        meant.isEmpty() -> "Write what it should be."
        heard.length > Book.LONGEST_HEARD || heard.count { it == ' ' } > 7 -> "That is too long. Take the few words that are always heard wrong."
        meant.length > Book.LONGEST_MEANT -> "That is too long. A macro is the better place for it."
        meant == heard -> "Both are the same."
        else -> null
    }

    private val ID = Regex("[0-9a-f]{32}")
}
