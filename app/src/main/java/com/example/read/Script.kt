package com.example.read

import com.example.voice.Line
import com.example.voice.Talker

/** A conversation between two hosts, as an AI writes it down: the name, a colon, and what that one says. */
object Script {
    private val HOSTS = listOf(Talker.Cypher, Talker.Sugartaint)
    private val NAMES = HOSTS.joinToString("|") { it.title }

    /** What an AI is told about the form. */
    val FORM = "Write every line like this, with the name of who speaks in front, and nothing else before, between or after:\n" +
        "${HOSTS[0].title.uppercase()}: his words\n${HOSTS[1].title.uppercase()}: her words\n" +
        "Each line is one to three sentences on a single line. No title, no music, no stage directions, no Markdown."

    /** Null if the reply is no conversation of both hosts. AIs stray from the form now and then, so this takes Markdown, lists and broken lines too. */
    fun read(reply: String): List<Line>? {
        val said = mutableListOf<Pair<Talker, StringBuilder>>()
        var before = 0
        for (row in reply.lines().flatMap(::rows)) {
            val name = NAME.find(row)
            when {
                name != null -> said += HOSTS.first { it.title.equals(name.groupValues[1], ignoreCase = true) } to StringBuilder(row.substring(name.range.last + 1))
                said.isEmpty() -> before += row.length
                else -> said.last().second.append(' ').append(row)
            }
        }
        val lines = said.map { (who, words) -> Line(who, clean(words.toString())) }.filter { line -> line.words.any(Char::isLetterOrDigit) }
        return lines.takeIf { before <= LONGEST_GREETING && HOSTS.all { host -> lines.any { it.by == host } } }
    }

    /** The other way round, to copy it. */
    fun write(lines: List<Line>) = lines.joinToString("\n") { "${it.by.title}: ${it.words}" }

    /** Some AIs put several lines into one. */
    private fun rows(row: String): List<String> {
        val starts = NAME_INSIDE.findAll(row).map { it.range.first }.filter { start -> (0 until start).any { row[it].isLetter() } }.toList()
        return (listOf(0) + starts + row.length).zipWithNext { from, to -> row.substring(from, to) }
    }

    private fun clean(words: String) = words.replace(DIRECTION, " ").replace(EMPHASIS, "").replace(SPACES, " ").trim()

    /** In letters. Whatever is longer than that and stands before the first line is no greeting. It must not get lost. */
    private const val LONGEST_GREETING = 300

    /** At the start of a line, also with a number, a dash, stars or a remark such as (smiling). */
    private val NAME = Regex("""^[ \t>*_#\-–•\d.:)\](\[]*($NAMES)\b[ \t*_\])]*(?:\([^)]*\)|\[[^\]]*\])?[ \t*_]*[:：][ \t*_]*""", RegexOption.IGNORE_CASE)
    private val NAME_INSIDE = Regex("""[*_\[]*\b(?:${NAMES.uppercase()})\b[*_\])]*(?: ?\([^)]*\))?[ \t]*[:：]""")
    private val DIRECTION = Regex("""[(\[*]\s*(?:laugh|chuckl|sigh|paus|music|smil|grin|whisper|gasp|applau|intro|outro|clears)[^)\]*\n]{0,40}[)\]*]""", RegexOption.IGNORE_CASE)
    private val EMPHASIS = Regex("""(?<=\S)\*+|\*+(?=\S)|`+""")
    private val SPACES = Regex("\\s+")
}
