package com.example.mail

import android.text.format.DateUtils
import java.text.DateFormat
import java.util.Date
import org.json.JSONException
import org.json.JSONObject

/**
 * One email that the user wants to understand: from Gmail, or from a picture of it.
 *
 * @property from the name of the sender, or the address if there is no name
 * @property time in milliseconds since 1970, or 0 if nobody knows
 * @property attachments only their names. Nothing of them is fetched.
 * @property clues what looked wrong to the phone itself, without any AI
 * @property isDamaged true if a part of it could not be read
 */
class Letter(
    val from: String = "",
    val address: String = "",
    val subject: String = "",
    val time: Long = 0,
    val text: String = "",
    val links: List<Link> = emptyList(),
    val attachments: List<String> = emptyList(),
    val clues: List<Clue> = emptyList(),
    val isDamaged: Boolean = false,
) {
    /** Everything that an AI needs to know about it. */
    fun forAi(): String = buildString {
        if (from.isNotEmpty()) appendLine("From: $from <$address>")
        if (subject.isNotEmpty()) appendLine("Subject: $subject")
        if (time > 0) appendLine("Date: ${DateFormat.getDateInstance(DateFormat.FULL).format(Date(time))}")
        if (attachments.isNotEmpty()) appendLine("Attachments (only their names): ${attachments.joinToString()}")
        appendLine()
        append(text.take(LONGEST))
        if (text.length > LONGEST) append("\n(The email is longer. It was cut here.)")
        val leading = links.distinct().take(MOST_LINKS)
        if (leading.isNotEmpty()) append("\n\nLinks in it:\n" + leading.joinToString("\n") { "\"${it.shown.take(80)}\" leads to ${it.host}" })
    }.trim()

    companion object {
        /** In letters. More would cost the user money, and nobody writes that much that matters. */
        internal const val LONGEST = 40_000
        private const val MOST_LINKS = 40

        /** From Gmail's answer. Null if that is no email. */
        fun ofGmail(answer: String): Letter? = try {
            val body = JSONObject(answer).getJSONObject("payload")
            val (from, address) = sender(body.head("From").orEmpty())
            val contents = Contents().apply { take(body) }
            val (text, links) = contents.read()
            Letter(
                from.ifEmpty { "Somebody" }, address, readHead(body.head("Subject").orEmpty()).trim().ifEmpty { "No subject" },
                JSONObject(answer).optLong("internalDate"), text, links, contents.files, cluesOf(body, from, address, links, contents.files) + cluesIn(text), contents.isDamaged || contents.words.any { it.isDamaged },
            )
        } catch (_: JSONException) {
            null
        }
    }
}

/** A line in the list of emails. */
class Mail(val id: String, val from: String, val subject: String, val preview: String, val time: Long, val isUnread: Boolean) {
    /** Such as "10:42" or "May 3". */
    fun date(now: Long = System.currentTimeMillis()): String = if (time == 0L) "" else DateUtils.formatSameDayTime(time, now, DateFormat.MEDIUM, DateFormat.SHORT).toString()

    companion object {
        /** From Gmail's answer. Null if that is no email. */
        fun ofGmail(answer: String): Mail? = try {
            val mail = JSONObject(answer)
            val body = mail.optJSONObject("payload") ?: JSONObject()
            Mail(
                mail.getString("id"),
                sender(body.head("From").orEmpty()).first.ifEmpty { "Somebody" },
                readHead(body.head("Subject").orEmpty()).trim().ifEmpty { "No subject" },
                tidyWords(plain(mail.optString("snippet"))),
                mail.optLong("internalDate"),
                "UNREAD" in mail.optJSONArray("labelIds")?.let { labels -> List(labels.length(), labels::optString) }.orEmpty(),
            )
        } catch (_: JSONException) {
            null
        }
    }
}

/** Walks through the parts of an email. */
private class Contents {
    val words = mutableListOf<Words>()
    val files = mutableListOf<String>()
    var isDamaged = false
        private set

    fun take(part: JSONObject) {
        val type = part.optString("mimeType").lowercase()
        val name = readHead(part.optString("filename")).trim()
        val parts = part.optJSONArray("parts")?.let { all -> (0 until all.length()).mapNotNull(all::optJSONObject) }.orEmpty()
        when {
            name.isNotEmpty() -> if (!(type.startsWith("image/") && part.head("Content-Disposition").orEmpty().startsWith("inline", ignoreCase = true))) files += name
            type == "multipart/alternative" -> takeBest(parts)
            parts.isNotEmpty() -> parts.forEach(::take)
            type == "text/html" -> words += wordsOf(text(part))
            type.startsWith("text/plain") || type.isEmpty() -> words += ofPlain(text(part))
        }
    }

    /** The same email several times, the richest version last. That is the one that other mail apps show. */
    private fun takeBest(parts: List<JSONObject>) {
        for (part in parts.reversed()) {
            val before = words.size
            take(part)
            if (words.drop(before).any { it.text.isNotBlank() }) return
            while (words.size > before) words.removeAt(words.lastIndex)
        }
    }

    fun read() = words.map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n") to words.flatMap { it.links }

    private fun text(part: JSONObject): String {
        val unpacked = unpack(part.optJSONObject("body")?.optString("data").orEmpty())
        if (unpacked.isDamaged) isDamaged = true
        return decode(unpacked.bytes, CHARSET.find(part.head("Content-Type").orEmpty())?.groupValues?.get(1))
    }

    private fun ofPlain(text: String) = Words(tidyWords(text), ADDRESS.findAll(text).mapNotNull { found -> hostOf(found.value)?.let { Link(it, it) } }.toList())

    private companion object {
        val CHARSET = Regex("charset\\s*=\\s*[\"']?([^\\s\"';]+)", RegexOption.IGNORE_CASE)
        val ADDRESS = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    }
}

internal fun JSONObject.head(name: String): String? = heads(name).firstOrNull()

internal fun JSONObject.heads(name: String): List<String> =
    optJSONArray("headers")?.let { all -> (0 until all.length()).mapNotNull(all::optJSONObject).filter { it.optString("name").equals(name, ignoreCase = true) }.map { it.optString("value") } }.orEmpty()

/** The name and the address. Without a name, the address is both. */
internal fun sender(head: String): Pair<String, String> {
    val address = (if ('<' in head) head.substringAfterLast('<').substringBefore('>') else head).trim()
    val name = readHead(head.substringBeforeLast('<', "").trim().removeSurrounding("\"").replace("\\\"", "\"").replace("\\\\", "\\")).trim()
    return name.ifEmpty { address } to address
}
