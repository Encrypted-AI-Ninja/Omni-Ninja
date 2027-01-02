package com.example.claims

/** Finds the payments in the lines of a printed statement: everything with a date in front and an amount behind. */
object StatementLines {
    private const val MONTH = "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]{0,6}\\.?"
    private const val DATE =
        "(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}(?:/(?:\\d{4}|\\d{2}))?|\\d{1,2}-\\d{1,2}-(?:\\d{4}|\\d{2})|\\d{1,2}\\.\\d{1,2}\\.(?:\\d{4}|\\d{2})|$MONTH \\d{1,2}(?:,? \\d{4})?|\\d{1,2} $MONTH(?: \\d{4})?)(?!\\S)"
    private const val MONEY = "(?<!\\S)[-+(]?[$\u20AC\u00A3]?-? ?(?:\\d{1,3}(?:[,.] ?\\d{3})+|\\d{1,9})[.,]\\d{2}[-)]?(?: ?(?:CR|DR)\\b)?(?!\\S)"

    private val ALL_DATES = Regex("(?<!\\S)$DATE", RegexOption.IGNORE_CASE)
    private val STARTS = Regex("^(?:\\d{3,6}\\*? )?$DATE", RegexOption.IGNORE_CASE)
    private val ONE_AMOUNT = Regex(MONEY, RegexOption.IGNORE_CASE)
    private val AMOUNT_LAST = Regex("(?<!\\S)($DATE)(?: $DATE)? (\\S.{0,200}?) ($MONEY)(?: $MONEY)?(?: ($MONEY))?(?= $DATE|$)", RegexOption.IGNORE_CASE)
    private val AMOUNT_FIRST = Regex("^($DATE) ($MONEY) (\\S.{1,200})$", RegexOption.IGNORE_CASE)
    private val CHECK = Regex("(?<!\\S)#?(\\d{3,6})\\*? ($DATE) ($MONEY)", RegexOption.IGNORE_CASE)

    private val NO_PAYMENT = Regex("\\b(?:balance|total|subtotal|minimum payment|payment due|credit limit|available credit)\\b", RegexOption.IGNORE_CASE)
    private val FIRST_BALANCE = Regex("\\b(?:beginning|opening|previous|starting)\\b.*\\bbalance\\b|\\bbrought forward\\b", RegexOption.IGNORE_CASE)
    private val PART_IN = Regex("\\b(?:deposits?|additions|credits?|money in|payments? received)\\b", RegexOption.IGNORE_CASE)
    private val PART_OUT = Regex("\\b(?:withdrawals?|subtractions|debits?|checks|purchases|fees|charges|money out|payments? made)\\b", RegexOption.IGNORE_CASE)
    private val SOUNDS_IN = Regex("\\b(?:deposit|payroll|salary|benefits?|refund|interest|dividend|received|from|credit|soc sec|ssa)\\b", RegexOption.IGNORE_CASE)

    private class Row(val date: String, val what: String, val amount: String, val balance: Long?, val part: Int?, val isCheck: Boolean = false)

    /**
     * @param pages the words on each page, line by line
     * @param order what stands first in the dates, or null to find out
     */
    fun read(pages: List<String>, today: Day = Day.today(), order: DateOrder? = null): Table.Reading {
        val lines = pages.flatMap { it.lines() }.map(::tidy).filter { it.isNotEmpty() }
        val dates = lines.flatMap { line -> ALL_DATES.findAll(line.take(600)).map { it.value } }
        val inOrder = order ?: DateOrder.entries.maxBy { way -> dates.count { DateReader.read(it, way, today) != null } }
        // For dates without a year: the statement ends on the last of its dates that has one.
        val end = dates.mapNotNull { DateReader.read(it, inOrder) }.filter { it <= today + 60 }.maxOrNull() ?: today

        val skipped = mutableListOf<String>()
        val rows = rows(lines, skipped)
        // A bank that prints a minus for money out prints none for money in.
        val hasMinus = rows.any { (Money.read(it.amount) ?: 0) < 0 }
        var balance: Long? = null
        val found = rows.mapNotNull { row ->
            val cents = Money.read(row.amount)
            if (row.date.isEmpty()) { // Only tells where the account stood.
                balance = row.balance
                return@mapNotNull null
            }
            val day = DateReader.read(row.date, inOrder, end)
            if (cents == null || day == null) {
                skipped += "${row.date} ${row.what} ${row.amount}".take(120)
                return@mapNotNull null
            }
            val change = balance?.let { before -> row.balance?.minus(before) }
            if (row.balance != null) balance = row.balance
            val way = when {
                cents < 0 -> -1
                row.amount.endsWith("CR", ignoreCase = true) || row.amount.startsWith("+") -> 1
                row.isCheck -> -1
                change != null && Math.abs(change) == cents -> if (change < 0) -1 else 1
                row.part != null -> row.part
                hasMinus -> 1
                else -> 0
            }
            Found(day, Table.tidyWords(row.what), if (way == 0) (if (SOUNDS_IN.containsMatchIn(row.what)) cents else -cents) else Math.abs(cents) * way, isSure = way != 0)
        }
        return Table.Reading(found, skipped)
    }

    private fun rows(lines: List<String>, skipped: MutableList<String>): List<Row> {
        val rows = mutableListOf<Row>()
        var part: Int? = null
        var at = 0
        while (at < lines.size) {
            var line = lines[at++]
            if (!STARTS.containsMatchIn(line)) {
                if (FIRST_BALANCE.containsMatchIn(line)) ONE_AMOUNT.findAll(line).lastOrNull()?.let { rows += Row("", "", "", Money.read(it.value), null) }
                val isIn = PART_IN.containsMatchIn(line)
                val isOut = PART_OUT.containsMatchIn(line)
                // A line with both is the head of a table. After a sum, the part is over.
                if (isIn || isOut) part = if (isIn && isOut || NO_PAYMENT.containsMatchIn(line)) null else if (isIn) 1 else -1
                // Somebody's text in front of the date: look for the payment anyway.
                if (!AMOUNT_LAST.containsMatchIn(line.take(LONGEST))) continue
            }
            // The amount of a long text stands on the next line, or on the one after it.
            var more = 0
            while (more < 2 && !ONE_AMOUNT.containsMatchIn(line) && at < lines.size && !STARTS.containsMatchIn(lines[at]) && !NO_PAYMENT.containsMatchIn(lines[at])) {
                line = "$line ${lines[at++]}"
                more++
            }
            val before = rows.size
            var isNoPayment = false
            for (piece in line.chunkedAtDates()) {
                val checks = CHECK.findAll(piece).toList()
                if (checks.isNotEmpty() && checks.sumOf { it.value.length + 1 } >= piece.length) {
                    for (one in checks) rows += Row(one.groupValues[2], "Check ${one.groupValues[1]}", one.groupValues[3], null, -1, isCheck = true)
                    continue
                }
                val last = AMOUNT_LAST.findAll(piece).map { Row(it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4].takeIf(String::isNotEmpty)?.let(Money::read) ?: secondAmount(it), part) }.toList()
                val all = last.filter { row -> row.what.count(Char::isLetter) > 1 }.ifEmpty { AMOUNT_FIRST.find(piece)?.let { listOf(Row(it.groupValues[1], it.groupValues[3], it.groupValues[2], null, part)) }.orEmpty() }
                for (row in all) if (NO_PAYMENT.containsMatchIn(row.what) || row.what.count(Char::isLetter) < 2) isNoPayment = true else rows += row
                if (all.isEmpty() && piece.none(Char::isLetter)) isNoPayment = true
            }
            if (rows.size == before && !isNoPayment && ONE_AMOUNT.containsMatchIn(line) && !NO_PAYMENT.containsMatchIn(line)) skipped += line.take(120)
        }
        return rows
    }

    /** What stands between the amount and the end of the line: the balance. */
    private fun secondAmount(row: MatchResult): Long? = ONE_AMOUNT.findAll(row.value).lastOrNull()?.value?.takeIf { it != row.groupValues[3] || ONE_AMOUNT.findAll(row.value).count() > 1 }?.let(Money::read)

    /** Very long lines are read piece by piece, so that no odd text can keep the phone busy. */
    private fun String.chunkedAtDates(): List<String> {
        if (length <= LONGEST) return listOf(this)
        val pieces = mutableListOf<String>()
        var from = 0
        while (from < length) {
            val limit = minOf(from + LONGEST, length)
            val cut = if (limit == length) length else ALL_DATES.findAll(substring(from, limit)).lastOrNull()?.range?.first?.takeIf { it > 0 }?.plus(from) ?: limit
            pieces += substring(from, cut).trim()
            from = cut
        }
        return pieces
    }

    private const val LONGEST = 600

    /** Evens out dashes and spaces, and takes away the remains of lines and boxes. */
    private fun tidy(line: String): String = line
        .replace(Regex("[\u2010-\u2015\u2212]"), "-")
        .replace(Regex("[|_~\u00A6]+"), " ")
        .replace(Regex("(?<![A-Za-z])[S\u00A7](?=\\d{1,3}(?:[.,]\\d|$))")) { "$" }
        .replace(Regex("(?<=\\d),\\s(?=\\d{3}[.,]\\d{2})"), ",")
        .replace(Regex("\\s+"), " ")
        .trim().trim('*', '\u2022', '.', ':').trim()
}
