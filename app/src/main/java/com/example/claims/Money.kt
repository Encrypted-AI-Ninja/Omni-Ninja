package com.example.claims

import kotlin.math.abs

/** Money is counted in whole cents and never with a floating point, so that nothing gets lost in a sum. Below zero, it went out. */
object Money {
    /** In cents: a hundred million dollars. What is more is an account number. */
    const val MOST = 10_000_000_000L

    private val CURRENCY = Regex("(?i)\\b(?:usd|eur|gbp|cad|aud)\\b|us\\$|[$\u20AC\u00A3]")
    private val DASHES = Regex("[\u2212\u2010-\u2015]")
    private val SPACES = Regex("[\\s\u00A0\u202F\u2009]+")
    private val GROUPS = Regex("\\d{1,3}(?:([ ,.'\u2019])\\d{3})(?:\\1\\d{3})*")

    /** Null if the text is no amount of money. */
    fun read(text: String): Long? {
        if (text.length > 40) return null
        var words = text.replace(DASHES, "-").replace(SPACES, " ").trim()
        var isMinus = false
        // "$-45" and "-$45" are the same.
        words = words.replaceFirst(CURRENCY, "").trim()
        when {
            words.startsWith("(") && words.endsWith(")") -> {
                isMinus = true
                words = words.substring(1, words.length - 1).replaceFirst(CURRENCY, "").trim().removePrefix("-").trim()
            }
            words.endsWith("DR", ignoreCase = true) -> {
                isMinus = true
                words = words.dropLast(2).trim().removePrefix("-").trim()
            }
            words.endsWith("CR", ignoreCase = true) -> words = words.dropLast(2).trim()
            words.endsWith("-") -> {
                isMinus = true
                words = words.dropLast(1).trim()
            }
        }
        if (!isMinus && words.startsWith("-")) {
            isMinus = true
            words = words.drop(1).trim()
        } else {
            words = words.removePrefix("+").trim()
        }
        val cents = digits(words) ?: return null
        return if (isMinus) -cents else cents
    }

    private val IN_WORDS = Regex("\\$?(\\d[\\d,]*)(?:\\.\\d{2})? ?(?:dollars?|bucks)(?:,? (?:and )?(\\d{1,2}) ?cents?)?", RegexOption.IGNORE_CASE)

    /** What somebody types or says: also "45 dollars and 20 cents". */
    fun said(text: String): Long? {
        val words = text.trim().trimEnd('.')
        return read(words) ?: IN_WORDS.matchEntire(words)?.let { found ->
            val cents = found.groupValues[2]
            if (cents.isEmpty()) read(words.takeWhile { it in "$0123456789,." }) else read(found.groupValues[1])?.plus(cents.toLong())
        }
    }

    private fun digits(text: String): Long? {
        val mark = text.indexOfLast { it == '.' || it == ',' }
        val behind = text.length - mark - 1
        // A mark with one or two digits behind it stands before the cents. With three, it only makes a long number readable.
        val hasCents = mark >= 0 && behind <= 2
        val whole = (if (hasCents) text.substring(0, mark) else text).let { if (it.isEmpty() && hasCents && behind > 0) "0" else it }
        val cents = if (hasCents) text.substring(mark + 1) else ""
        if (hasCents && text[mark] in whole) return null
        val isPlain = whole.isNotEmpty() && whole.all { it in '0'..'9' }
        if (!isPlain && (!GROUPS.matches(whole) || whole.startsWith("0"))) return null
        if (cents.any { it !in '0'..'9' }) return null
        val number = whole.filter { it in '0'..'9' }
        if (number.trimStart('0').length > 11) return null
        return (number.toLong() * 100 + cents.padEnd(2, '0').toLong()).takeIf { it <= MOST }
    }

    /** -$1,234.56 */
    fun show(cents: Long): String = (if (cents < 0) "-$" else "$") + "%,d".format(java.util.Locale.US, abs(cents) / 100) + "." + (abs(cents) % 100).toString().padStart(2, '0')

    /** -1234.56, for files that other programs read. */
    fun plain(cents: Long): String = (if (cents < 0) "-" else "") + abs(cents) / 100 + "." + (abs(cents) % 100).toString().padStart(2, '0')
}
