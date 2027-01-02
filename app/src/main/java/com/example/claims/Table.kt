package com.example.claims

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * A payment that was read from a statement and is not saved yet.
 *
 * @property cents below zero for money that went out
 * @property isSure false if the app had to guess whether it came in or went out
 */
data class Found(val day: Day, val what: String, val cents: Long, val isSure: Boolean = true)

/** Which column of a table holds what. Null where there is no such column. */
data class Columns(
    val date: Int? = null,
    val what: Int? = null,
    /** With a minus for money that went out. */
    val amount: Int? = null,
    /** For banks that have one column for money out and one for money in. */
    val out: Int? = null,
    val into: Int? = null,
    /** Says "debit" or "credit". */
    val type: Int? = null,
    val order: DateOrder = DateOrder.MonthFirst,
    /** On credit card lists, what was spent often has no minus. */
    val isFlipped: Boolean = false,
)

/** The bytes of a text file as letters. Banks use old computers, too. */
object Letters {
    /** Null if it is no text. */
    fun of(bytes: ByteArray): String? {
        fun startsWith(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
        val text = when {
            startsWith(0xFF, 0xFE) -> String(bytes, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, Charsets.UTF_16BE)
            else -> strict(bytes, Charsets.UTF_8) ?: String(bytes, if (Charset.isSupported("windows-1252")) Charset.forName("windows-1252") else Charsets.ISO_8859_1)
        }.removePrefix("\uFEFF")
        // Control characters stand in programs and pictures, not in a text.
        val odd = text.take(4_000).count { it < ' ' && it !in "\n\r\t\u000C" }
        return text.takeIf { odd * 50 <= minOf(text.length, 4_000) }
    }

    private fun strict(bytes: ByteArray, letters: Charset): String? = try {
        letters.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

/** A list from a bank, as it stands in a CSV file. */
class Table private constructor(private val rows: List<List<String>>, private val today: Day) {
    val width = rows.maxOf { it.size }

    /** The line with the names of the columns, or -1. */
    private val header = rows.take(MOST_LINES_ABOVE).indexOfFirst { row ->
        val roles = row.mapNotNull(::roleOf).toSet()
        Role.Date in roles && (Role.Amount in roles || Role.Out in roles || Role.In in roles)
    }

    private val body = rows.drop(header + 1)

    /** What the file calls a column, with an example from it. */
    fun nameOf(column: Int): String {
        val name = rows.getOrNull(header)?.getOrNull(column).orEmpty().ifBlank { "Column ${column + 1}" }
        val example = body.take(50).firstNotNullOfOrNull { row -> row.getOrNull(column)?.takeIf { it.isNotBlank() } }
        return name.take(30) + example?.let { ": ${it.take(24)}" }.orEmpty()
    }

    /** What the app makes of it by itself. */
    fun guess(): Columns {
        val names = rows.getOrNull(header).orEmpty().map(::roleOf)
        // Where two columns fit, the better name wins, and then the first one.
        fun named(role: Role) = names.indices.filter { names[it] == role }.minByOrNull { role.names.indexOf(tidy(rows[header][it])).let { rank -> if (rank < 0) 99 else rank } }
        val order = orderIn(named(Role.Date))
        var columns = Columns(named(Role.Date), named(Role.What), named(Role.Amount), named(Role.Out), named(Role.In), named(Role.Type), order)
        if (header < 0) {
            val sample = body.take(200)
            fun share(column: Int, fits: (String) -> Boolean) = sample.mapNotNull { it.getOrNull(column)?.takeIf(String::isNotBlank) }.let { cells -> if (cells.size < (sample.size + 1) / 2) 0f else cells.count(fits) / cells.size.toFloat() }
            val date = (0 until width).filter { column -> DateOrder.entries.any { share(column) { text -> day(text, it) != null } > 0.7f } }.minOrNull()
            val amount = (0 until width).filter { it != date && share(it) { text -> Money.read(text) != null } > 0.7f }.minOrNull()
            val what = (0 until width).filter { it != date && it != amount }.maxByOrNull { column -> sample.sumOf { row -> row.getOrNull(column).orEmpty().count(Char::isLetter) } }
            columns = Columns(date, what, amount, order = orderIn(date))
        }
        // The one amount column is the better one only if there are not two others.
        return if (columns.out != null && columns.into != null) columns.copy(amount = null) else columns
    }

    /** The order in which more of the dates exist. */
    private fun orderIn(column: Int?): DateOrder {
        if (column == null) return DateOrder.MonthFirst
        val dates = body.take(2_000).mapNotNull { it.getOrNull(column)?.trim()?.takeIf(String::isNotEmpty) }
        val counts = DateOrder.entries.associateWith { order -> dates.count { day(it, order) != null } }
        if (counts.values.toSet().size == 1 && dates.any { it.matches(Regex("\\d{1,2}\\.\\d{1,2}\\.\\d+.*")) }) return DateOrder.DayFirst // Only written so in Europe.
        return DateOrder.entries.maxBy { counts.getValue(it) }
    }

    /** True if every date can be read in both ways, and not with the same result. */
    fun isOrderUnclear(columns: Columns): Boolean {
        val dates = body.take(2_000).mapNotNull { it.getOrNull(columns.date ?: return false)?.trim()?.takeIf(String::isNotEmpty) }
        val both = dates.map { day(it, DateOrder.MonthFirst) to day(it, DateOrder.DayFirst) }.filter { it.first != null || it.second != null }
        return both.isNotEmpty() && both.all { it.first != null && it.second != null } && both.any { it.first != it.second }
    }

    private fun day(text: String, order: DateOrder) = DateReader.read(text, order, latest = today)?.takeIf { it.year in YEARS }

    /** @property skipped the lines without a date or an amount, such as sums */
    class Reading(val found: List<Found>, val skipped: List<String>)

    fun read(columns: Columns): Reading {
        val found = mutableListOf<Found>()
        val skipped = mutableListOf<String>()
        val followsType = columns.type != null && columns.amount != null && body.none { (Money.read(it.getOrNull(columns.amount).orEmpty()) ?: 0) < 0 }
        for (row in body) {
            fun cell(column: Int?) = column?.let(row::getOrNull).orEmpty()
            val day = day(cell(columns.date), columns.order)
            val cents = amount(row, columns, followsType)
            if (day == null || cents == null) {
                skipped += row.filter { it.isNotBlank() }.joinToString(" ").take(80)
            } else {
                found += Found(day, tidyWords(cell(columns.what)).ifEmpty { NO_WORDS }, if (columns.isFlipped) -cents else cents)
            }
        }
        return Reading(found, skipped)
    }

    private fun amount(row: List<String>, columns: Columns, followsType: Boolean): Long? {
        fun cents(column: Int?) = column?.let(row::getOrNull)?.let(Money::read)
        if (columns.amount != null) {
            val cents = cents(columns.amount) ?: return null
            return if (followsType && OUT_WORDS.containsMatchIn(row.getOrNull(columns.type!!).orEmpty())) -cents else cents
        }
        val out = cents(columns.out)
        val into = cents(columns.into)
        if (out == null && into == null) return null
        return Math.abs(into ?: 0) - Math.abs(out ?: 0)
    }

    private enum class Role(vararg val names: String) {
        Date("transaction date", "trans date", "date", "posted date", "posting date", "post date", "booking date", "date posted", "value date", "datum", "fecha", "buchungstag"),
        What("description", "transaction description", "payee", "merchant", "merchant name", "name", "details", "transaction details", "narrative", "memo", "original description", "beschreibung", "descripcion", "notes"),
        Amount("amount", "transaction amount", "amount usd", "net amount", "betrag", "importe", "value"),
        Out("debit", "debits", "withdrawal", "withdrawals", "debit amount", "withdrawal amount", "money out", "paid out", "charges", "spent"),
        In("credit", "credits", "deposit", "deposits", "credit amount", "deposit amount", "money in", "paid in", "received"),
        Type("transaction type", "type", "debit credit", "credit debit", "credit debit indicator", "dr cr", "cr dr"),
    }

    companion object {
        const val NO_WORDS = "No description"

        /** In lines. */
        const val MOST = 20_000
        private const val MOST_LINES_ABOVE = 30
        private val YEARS = 1950..2100
        private val OUT_WORDS = Regex("(?i)\\b(?:debit|dr|withdrawal|out|purchase|payment|charge|fee)\\b")

        private fun tidy(name: String) = name.lowercase().replace(Regex("[^a-z]+"), " ").trim()

        private fun roleOf(name: String): Role? = tidy(name).let { said -> Role.entries.find { said in it.names } }

        /** In one line, and no longer than somebody can read. */
        internal fun tidyWords(text: String) = text.replace(Regex("[\\s\\p{Cc}]+"), " ").trim().let { if (it.length > 1 && it[0] == '\'' && it[1] in "=+-@") it.drop(1) else it }.take(Ledger.LONGEST)

        /** Null if it is no list. */
        fun of(text: String, today: Day = Day.today()): Table? {
            var body = text.removePrefix("\uFEFF").replace("\u0000", "")
            var mark: Char? = null
            Regex("\\s*\"?sep=([,;|\t:])\"?[\\r\\n]+").matchAt(body, 0)?.let {
                mark = it.groupValues[1].single()
                body = body.substring(it.range.last + 1)
            }
            val sample = body.take(20_000)
            val best = mark ?: MARKS.maxWith(
                compareBy({ separator -> split(sample, separator, 200).filter { it.size > 1 }.groupingBy { it.size }.eachCount().maxOfOrNull { it.value } ?: 0 }, { separator -> split(sample, separator, 200).maxOfOrNull { it.size } ?: 0 }),
            )
            val rows = split(body, best, MOST).filter { row -> row.any { it.isNotBlank() } }
            return if (rows.none { it.size > 1 }) null else Table(rows, today)
        }

        private val MARKS = listOf('|', '\t', ';', ',')

        /** A field in quotes has no more line breaks than this. With more, somebody has forgotten a quote. */
        private const val MOST_BREAKS = 8

        private fun split(text: String, mark: Char, most: Int): List<List<String>> {
            val rows = mutableListOf<List<String>>()
            var row = mutableListOf<String>()
            var at = 0
            while (at < text.length && rows.size < most) {
                // Spaces in front of a quote don't count.
                val start = (at until text.length).firstOrNull { text[it] != ' ' } ?: text.length
                val end = if (text.getOrNull(start) == '"') endOfQuotes(text, start, mark) else null
                val field: String
                if (end != null) {
                    field = text.substring(start + 1, end).replace("\"\"", "\"")
                    at = end + 1
                    while (at < text.length && text[at] == ' ' && mark != ' ') at++
                } else {
                    val stop = (at until text.length).firstOrNull { text[it] == mark || text[it] == '\n' || text[it] == '\r' } ?: text.length
                    field = text.substring(at, stop)
                    at = stop
                }
                row += field.trim()
                when {
                    at >= text.length || text[at] == '\n' || text[at] == '\r' -> {
                        if (text.getOrNull(at) == '\r' && text.getOrNull(at + 1) == '\n') at++
                        at++
                        rows += row
                        row = mutableListOf()
                    }
                    else -> {
                        at++ // The separator.
                        if (at >= text.length) row += ""
                    }
                }
            }
            if (row.isNotEmpty() && rows.size < most) rows += row
            return rows
        }

        /** Where the closing quote stands. Null if there is none, so that the opening one is an ordinary letter. */
        private fun endOfQuotes(text: String, start: Int, mark: Char): Int? {
            var at = start + 1
            var breaks = 0
            while (at < text.length) {
                when (text[at]) {
                    '\n' -> if (++breaks > MOST_BREAKS) return null
                    '"' -> {
                        if (text.getOrNull(at + 1) == '"') {
                            at++
                        } else {
                            val next = (at + 1 until text.length).firstOrNull { text[it] != ' ' }?.let { text[it] }
                            return if (next == null || next == mark || next == '\n' || next == '\r') at else null
                        }
                    }
                }
                at++
            }
            return null
        }
    }
}
