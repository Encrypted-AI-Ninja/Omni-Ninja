package com.example.data

/**
 * Hides private details before a text goes to an AI in the cloud, and puts them back into its answer. The AI sees
 * [SSN-1] where a social security number was. One scrubber is for one question: the same detail keeps the same name.
 */
class Scrubber {
    private val names = mutableMapOf<String, String>()

    /** True once something had to be hidden. */
    val hasHidden get() = names.isNotEmpty()

    fun hide(text: String): String = Detail.entries.fold(text) { result, detail ->
        detail.pattern.replace(result) { found ->
            // Where only the number is private, the word before it stays.
            val secret = found.groups.last()!!
            found.value.removeSuffix(secret.value) + names.getOrPut(secret.value) { newName(detail, text) }
        }
    }

    private fun newName(detail: Detail, text: String): String =
        generateSequence(1) { it + 1 }.map { "[$detail-$it]" }.first { it !in text && it !in names.values }

    fun restore(text: String): String {
        val details = names.entries.associate { (detail, name) -> name to detail }
        return NAME.replace(text) { details["[${it.groupValues[1].uppercase()}]"] ?: it.value }
    }

    companion object {
        /** AIs sometimes forget the brackets or the capitals. */
        private val NAME = Regex("\\[?\\b((?:${Detail.entries.joinToString("|")})-\\d+)\\b\\]?", RegexOption.IGNORE_CASE)

        /** Goes along with a text in which something is hidden. */
        const val RULE =
            "Words in square brackets such as [SSN-1] or [CLAIM-2] stand for private details that were hidden from you. " +
                "Keep them exactly as they are wherever you need them, and never guess what they stand for."

        fun isSensitive(text: String): Boolean = Detail.entries.any { it.pattern.containsMatchIn(text) }

        fun holdsKey(text: String): Boolean = Detail.KEY.pattern.containsMatchIn(text)
    }
}

/** The name is what the AI sees. If a pattern has a group, only the group is private. */
private enum class Detail(pattern: String) {
    KEY("""\b(?:pst_|sk-|AQ\.|AIza|ghp_|github_pat_|xox[abp]-)[\w.-]{7,}\w"""),
    EMAIL("""\b[\w.+-]+@[\w-]+(?:\.[\w-]+)+"""),

    /** Comes before the social security numbers, because a long ZIP code looks like one. */
    ADDRESS("$STREET(?:[ ,]+$CITY)?|$CITY|(?i:\\bP\\.? ?O\\.? ?Box \\d+)"),
    SSN("""(?<![\w-])\d{3}[- ]?\d{2}[- ]?\d{4}(?![\w-])"""),
    CLAIM(
        """(?i)\b(?:claim|policy|case|certificate|member|group|account|file|reference)""" +
            """(?: ?(?:number|num|no|id)\b\.?)?(?: is)?[ :#]+((?=(?:[a-z-]*\d){3})[a-z0-9][a-z0-9-]{3,}[a-z0-9])""",
    ),
    ;

    val pattern = Regex(pattern)
}

/** With a number in front and the kind of street at the end: 77 old mill road, apt 3. */
private const val STREET =
    """(?i:\b\d{1,6}(?: (?!(?:the|an?|of|in|on|down|up|to|by|for|is|was|my|and|this|that|miles|minutes|hours|days)\b)[\w'.-]+){1,4} """ +
        """(?:street|st|avenue|ave|road|rd|boulevard|blvd|drive|dr|lane|ln|court|ct|way|place|pl|circle|cir|highway|hwy|""" +
        """parkway|pkwy|terrace|ter|trail|trl|loop|square|sq)\b\.?(?:,? ?(?:apt|apartment|unit|suite|ste|#)\.? ?#?\w+)?)"""

/** With the state and the ZIP code: Springfield, OR 97000. */
private const val CITY = """\b[A-Z][a-z]+(?: [A-Z][a-z]+){0,2},? [A-Z]{2},? \d{5}(?:-\d{4})?\b"""
