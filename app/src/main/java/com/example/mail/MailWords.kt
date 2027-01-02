package com.example.mail

import android.text.Html
import android.util.Base64
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.IllegalCharsetNameException
import java.nio.charset.UnsupportedCharsetException

/** A link in an email. @property shown what stands on it. @property host where it really leads */
data class Link(val shown: String, val host: String)

/** What a person would see of an email. @property isDamaged true if something hidden never ended, so that words may be missing */
internal class Words(val text: String, val links: List<Link>, val isDamaged: Boolean = false)

/**
 * Takes the words out of an email that was made like a web page. What is hidden from the eyes is left out: senders hide words for search
 * engines there, and attackers hide orders to an AI.
 */
internal fun wordsOf(html: String): Words = Page(html).read()

private class Page(private val html: String) {
    private val out = StringBuilder()
    private val links = mutableListOf<Link>()

    /** The hidden thing that we are in, and how many of its kind are open. */
    private var hidden: String? = null
    private var depth = 0

    private var address: String? = null
    private var linkStart = 0

    fun read(): Words {
        var at = 0
        while (at < html.length) {
            val open = html.indexOf('<', at)
            if (open < 0) {
                say(html.substring(at))
                break
            }
            say(html.substring(at, open))
            at = when {
                html.startsWith("<!--", open) -> html.indexOf("-->", open + 4).let { if (it < 0) html.length else it + 3 }
                html.getOrNull(open + 1).let { it != null && (it.isLetter() || it in "/!?") } -> tag(open)
                else -> {
                    say("<")
                    open + 1
                }
            }
        }
        return Words(tidyWords(out.toString()), links, isDamaged = hidden != null)
    }

    /** Returns where to go on. */
    private fun tag(open: Int): Int {
        val end = endOf(open)
        val whole = html.substring(open + 1, end)
        val isEnd = whole.startsWith("/")
        val name = whole.removePrefix("/").takeWhile { it.isLetterOrDigit() }.lowercase()
        if (!isEnd && name in UNREAD) return html.indexOf("</$name", end, ignoreCase = true).let { if (it < 0) html.length else it }
        val next = (end + 1).coerceAtMost(html.length)

        if (hidden != null) {
            if (name == hidden) depth += if (isEnd) -1 else 1
            if (depth == 0) hidden = null
            return next
        }
        if (!isEnd && isHidden(whole)) {
            if (name !in LONELY && !whole.endsWith("/")) {
                hidden = name
                depth = 1
            }
            return next
        }
        when (name) {
            "a" -> if (isEnd) endLink() else startLink(attribute(whole, "href"))
            "img" -> attribute(whole, "alt")?.let { say(" $it ") }
            "br" -> out.append('\n')
            "li" -> if (!isEnd) out.append("\n- ")
            "td", "th" -> out.append(' ')
            in PARTS -> out.append("\n\n")
            in LINES -> out.append('\n')
        }
        return next
    }

    /** Where the tag ends. A > between quotes does not count, unless the quotes never end. */
    private fun endOf(open: Int): Int {
        var quote: Char? = null
        for (i in open + 1 until html.length) {
            val letter = html[i]
            when {
                quote != null -> if (letter == quote) quote = null
                letter == '>' -> return i
                (letter == '"' || letter == '\'') && html[i - 1].let { it == '=' || it.isWhitespace() } -> quote = letter
            }
        }
        return html.indexOf('>', open).let { if (it < 0) html.length else it }
    }

    private fun isHidden(tag: String): Boolean {
        // "No hidden fees" between quotes hides nothing.
        if (HIDDEN.containsMatchIn(tag.replace(QUOTED, "").take(2_000))) return true
        val style = attribute(tag, "style")?.filterNot { it.isWhitespace() }?.lowercase() ?: return false
        return "display:none" in style || "visibility:hidden" in style
    }

    private fun attribute(tag: String, name: String): String? {
        var at = tag.indexOf(name, ignoreCase = true)
        while (at > 0) {
            val value = tag.substring(at + name.length).trimStart()
            if (tag[at - 1].let { it.isWhitespace() || it in "\"'/" } && value.startsWith("=")) {
                val rest = value.drop(1).trimStart()
                val quote = rest.firstOrNull()?.takeIf { it == '"' || it == '\'' }
                return plain(if (quote != null) rest.drop(1).substringBefore(quote) else rest.takeWhile { !it.isWhitespace() && it != '>' })
            }
            at = tag.indexOf(name, at + 1, ignoreCase = true)
        }
        return null
    }

    private fun startLink(to: String?) {
        endLink()
        address = to
        linkStart = out.length
    }

    private fun endLink() {
        val host = address?.let(::hostOf)
        if (host != null) links += Link(out.substring(linkStart.coerceAtMost(out.length)).replace(SPACE, " ").trim(), host)
        address = null
    }

    private fun say(raw: String) {
        if (hidden == null && raw.isNotEmpty()) out.append(plain(raw).replace(SPACE, " "))
    }

    private companion object {
        /** Nothing in them is meant for reading. */
        val UNREAD = setOf("style", "script", "title", "template")
        val LONELY = setOf("img", "br", "hr", "input", "meta", "link", "col", "area", "source", "wbr")
        val PARTS = setOf("p", "h1", "h2", "h3", "h4", "h5", "h6", "table", "ul", "ol", "blockquote", "hr")
        val LINES = setOf("div", "tr", "section", "article", "header", "footer", "center", "address", "dt", "dd", "pre")
        val HIDDEN = Regex("\\shidden(?=[\\s/>=]|$)", RegexOption.IGNORE_CASE)
        val QUOTED = Regex("\"[^\"]*\"|'[^']*'")
        val SPACE = Regex("\\s+")
    }
}

/** Puts letters in the place of names such as &amp;amp;. */
internal fun plain(text: String): String = if ('&' !in text) text else NAMED.replace(text) { found ->
    val name = found.groupValues[1]
    when {
        name.startsWith("#") -> {
            val number = if (name[1] in "xX") name.drop(2).toIntOrNull(16) else name.drop(1).toIntOrNull()
            // Old programs mean Windows' letters with these numbers.
            when {
                number == null || !Character.isValidCodePoint(number) || number == 0 -> ""
                number in 128..159 -> String(byteArrayOf(number.toByte()), OLD)
                else -> String(Character.toChars(number))
            }
        }
        else -> Html.fromHtml("&$name;", Html.FROM_HTML_MODE_LEGACY).toString().takeIf { it.length in 1..2 } ?: found.value
    }
}

private val NAMED = Regex("&(#\\d{1,12}|#[xX][\\da-fA-F]{1,9}|[a-zA-Z][a-zA-Z\\d]{1,30});")

/** Without letters that nobody can see, and without endless gaps. */
internal fun tidyWords(text: String): String =
    text.replace(INVISIBLE, "").replace('\u00A0', ' ').lines().joinToString("\n") { it.replace(Regex("[ \\t]{2,}"), " ").trim() }.replace(Regex("\\n{3,}"), "\n\n").trim()

/** Newsletters fill the preview line with them. */
private val INVISIBLE = Regex("[\\u00AD\\u034F\\u061C\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF\\uFFFC\\r]")

/** Null if it does not lead into the internet. */
internal fun hostOf(address: String): String? {
    val clean = address.trim()
    if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) return null
    // What stands before an @ is only there to fool people.
    val host = clean.substringAfter("://").takeWhile { it !in "/?#\\" }.substringAfterLast('@').substringBefore(':')
    return try {
        URI("https://$host").host ?: host
    } catch (_: URISyntaxException) {
        host
    }.lowercase().removePrefix("www.").ifEmpty { null }
}

/** @property isDamaged true if something could not be read */
internal class Unpacked(val bytes: ByteArray, val isDamaged: Boolean)

/** Google packs the parts of an email in base64, with letters that fit into a web address. */
internal fun unpack(packed: String): Unpacked {
    val clean = packed.replace('+', '-').replace('/', '_').filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
    val whole = if (clean.length % 4 == 1) clean.dropLast(1) else clean
    val isDamaged = whole.length != clean.length || packed.count { !it.isWhitespace() && it != '=' } != clean.length
    val bytes = try {
        Base64.decode(whole, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    } catch (_: IllegalArgumentException) {
        return Unpacked(ByteArray(0), isDamaged = true)
    }
    return Unpacked(bytes, isDamaged)
}

/** @param claimed what the email says about its letters. That is not always true: Google sometimes hands over UTF-8 under another name. */
internal fun decode(bytes: ByteArray, claimed: String?): String {
    val said = try {
        claimed?.let { Charset.forName(it.trim().trim('"', '\'')) }
    } catch (_: IllegalCharsetNameException) {
        null
    } catch (_: UnsupportedCharsetException) {
        null
    }
    // These look like UTF-8 and aren't.
    val isInDisguise = bytes.any { it == ESCAPE || it == ZERO }
    if (said != null && said != Charsets.UTF_8 && isInDisguise) return String(bytes, said)
    return try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, said?.takeIf { it != Charsets.UTF_8 } ?: OLD)
    }
}

private const val ESCAPE: Byte = 0x1B
private const val ZERO: Byte = 0
private val OLD: Charset = try {
    Charset.forName("windows-1252")
} catch (_: UnsupportedCharsetException) {
    Charsets.ISO_8859_1
}

/** Names and subjects with foreign letters travel in a code of their own. */
internal fun readHead(text: String): String = CODED.replace(text.replace(BETWEEN, "$1$2")) { found ->
    val (letters, kind, packed) = found.destructured
    if (kind.equals("B", ignoreCase = true)) {
        unpack(packed).takeIf { it.bytes.isNotEmpty() }?.let { decode(it.bytes, letters) } ?: found.value
    } else {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < packed.length) {
            val code = if (packed[i] == '=') packed.drop(i + 1).take(2).takeIf { it.length == 2 }?.toIntOrNull(16) else null
            bytes += (code ?: if (packed[i] == '_') ' '.code else packed[i].code).toByte()
            i += if (code != null) 3 else 1
        }
        decode(bytes.toByteArray(), letters)
    }
}

private val CODED = Regex("=\\?([^?\\s]+)\\?([bBqQ])\\?([^?\\s]*)\\?=")

/** The gap between two coded words only keeps them apart. */
private val BETWEEN = Regex("(\\?=)\\s+(=\\?)")
