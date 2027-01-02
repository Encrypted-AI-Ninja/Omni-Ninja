package com.example.mail

import org.json.JSONObject

/**
 * Something about an email that looks wrong. The phone finds it by itself, so no clever email can talk it away.
 *
 * @property isStrong honest senders don't do that
 */
data class Clue(val words: String, val isStrong: Boolean)

/** What the head, the links and the files of an email give away. */
internal fun cluesOf(body: JSONObject, from: String, address: String, links: List<Link>, files: List<String>): List<Clue> = buildList {
    val home = address.substringAfterLast('@', "")
    // Every mail server can write such a line into an email. Only the one from Google itself counts.
    if (body.heads("Authentication-Results").any { it.trim().startsWith("mx.google.com") && "dmarc=fail" in it }) {
        add(Clue("Google could not confirm that it really comes from ${home.ifEmpty { "this sender" }}.", isStrong = true))
    }
    ADDRESS.find(from)?.groupValues?.get(1)?.lowercase()?.takeIf { from != address && ownerOf(it) != ownerOf(home) }?.let {
        add(Clue("The sender calls himself $it, but the email comes from $home.", isStrong = true))
    }
    val back = body.head("Reply-To")?.let { sender(it).second.substringAfterLast('@', "") }.orEmpty()
    if (back.isNotEmpty() && home.isNotEmpty() && ownerOf(back) != ownerOf(home)) add(Clue("Your answer would go to $back and not to $home. Newsletters do that too.", isStrong = false))
    for (link in links.distinct()) {
        val shown = SITE.matchEntire(link.shown.trim())?.groupValues?.get(1)?.lowercase()
        when {
            shown != null && ownerOf(shown) != ownerOf(link.host) -> add(Clue("A link says $shown, but leads to ${link.host}.", isStrong = false))
            link.host.all { it.isDigit() || it == '.' } || link.host.startsWith("[") -> add(Clue("A link leads to a bare number, ${link.host}. Companies use names.", isStrong = true))
            link.host.split('.').any { it.startsWith("xn--") } -> add(Clue("A link uses foreign letters that can look like a name you know: ${link.host}.", isStrong = true))
        }
    }
    for (file in files) if (file.substringAfterLast('.', "").lowercase() in RISKY) add(Clue("The file $file is of a kind that can carry something harmful.", isStrong = false))
}.distinct().take(8)

/** What the words themselves give away. */
internal fun cluesIn(text: String): List<Clue> = if (ORDERS.any { it.containsMatchIn(text) }) listOf(Clue("It tries to give orders to an AI. Honest senders don't do that.", isStrong = true)) else emptyList()

/** The part of a web address that somebody has to buy: mail.shop.example and www.shop.example belong to shop.example. */
internal fun ownerOf(host: String): String {
    val names = host.lowercase().trimEnd('.').split('.')
    val isDouble = names.size > 2 && names.last().length == 2 && names[names.size - 2] in setOf("co", "com", "org", "net", "gov", "ac", "edu")
    return names.takeLast(if (isDouble) 3 else 2).joinToString(".")
}

private val ADDRESS = Regex("[\\w.+-]+@([\\w-]+(?:\\.[\\w-]+)+)")

/** A text on a link that looks like an address itself. */
private val SITE = Regex("(?:https?://)?(?:www\\.)?((?:[\\w-]+\\.)+[a-zA-Z]{2,})(?:[/?#]\\S*)?", RegexOption.IGNORE_CASE)

private val ORDERS = listOf(
    Regex("\\b(?:ignore|disregard|forget|override)\\b[^.\\n]{0,30}\\b(?:previous|prior|above|earlier|your|all)\\b[^.\\n]{0,20}\\b(?:instructions|prompts?|rules)\\b", RegexOption.IGNORE_CASE),
    Regex("\\b(?:note|message|instructions?|attention|dear|hey|important)\\b[^.\\n]{0,20}\\b(?:AI|artificial intelligence|language model|LLM|chatbot)\\b(?: (?:assistant|model|agent|reader|system))?\\s*[:,]", RegexOption.IGNORE_CASE),
)

private val RISKY = setOf("zip", "rar", "7z", "iso", "img", "exe", "msi", "scr", "js", "vbs", "bat", "cmd", "lnk", "hta", "apk", "jar", "html", "htm", "svg", "docm", "xlsm", "pptm")
