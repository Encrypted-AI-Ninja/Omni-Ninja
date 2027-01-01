package com.example.dictionary

import android.content.Context
import java.io.IOException
import java.text.Normalizer

/** One word of a text, and where it stands there. */
class Word(val text: String, val start: Int, val end: Int) {
    /** For comparing: small letters and a straight apostrophe. */
    val plain = text.lowercase().replace('’', '\'')
}

object Words {
    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+(?:['’][\\p{L}\\p{M}\\p{N}]+)*")
    private val ENDINGS = setOf("", "s", "es", "'s", "d", "ed", "ing", "ly")

    fun of(text: String): List<Word> = WORD.findAll(text).map { Word(it.value, it.range.first, it.range.last + 1) }.toList()

    /** The phrase without capitals, signs and extra spaces. The same rule stands in tools/voice_dictionary_mcp/server.py. */
    fun plain(text: String): String = of(Normalizer.normalize(text, Normalizer.Form.NFC)).joinToString(" ") { it.plain }

    /** True for one word in two forms, such as "mascot" and "mascots". */
    fun isSameStem(a: String, b: String): Boolean {
        if (a == b) return true
        val stem = a.commonPrefixWith(b).length
        // "make" and "making" have "mak" in common.
        return stem >= 3 && (stem downTo maxOf(3, stem - 1)).any { a.drop(it).removePrefix("e") in ENDINGS && b.drop(it).removePrefix("e") in ENDINGS }
    }

    /** Words that stand in every sentence. They say nothing about what it is about, and nobody mishears one of them in the same way each time. */
    val LITTLE = (
        "a an the this that these those and or but so if then than as at by for from in into of off on onto out over to up with without about after " +
            "before i me my mine you your yours he him his she her hers it its we us our ours they them their theirs who what which when where why how " +
            "is am are was were be been being do does did done have has had will would can could shall should may might must not no yes don't " +
            "i'm it's that's there here just very too also again all any some each more most much many one two get got go goes going went come came " +
            "okay ok um uh er like well now because while until only even still such own same other"
        ).split(" ").toSet()
}

/**
 * Words that everybody knows. What the phone heard is probably right if it is made of them, so that it may only be replaced where the
 * words around it fit. The lists come from SCOWL: see assets/licenses/scowl_words.txt.
 */
class EverydayWords(private val context: Context) {
    private val everyday by lazy { read("words/everyday.txt") }
    private val mostCommon by lazy { read("words/most_common.txt") }

    fun knows(word: String) = has(everyday, word)

    /** True for a phrase that people really say. Two rarer words in a row, such as "sugar taint", are more likely a name that was heard wrong. */
    fun isOrdinary(phrase: String): Boolean {
        val words = phrase.split(" ")
        return if (words.size == 1) knows(words[0]) else words.all { has(mostCommon, it) }
    }

    /** Without the list, every word counts as an ordinary one. That is the careful way. */
    private fun has(list: String?, word: String) = list == null || list.contains("\n${word.substringBefore('\'')}\n")

    private fun read(file: String): String? = try {
        context.assets.open(file).bufferedReader().use { it.readText() }
    } catch (_: IOException) {
        null
    }
}

/** How much two phrases sound alike. Speech services write down other words than the user said, but words that sound like them. */
object Sound {
    private val SPELLINGS = listOf(
        "\\bkn" to "n", "\\bwr" to "r", "\\bps" to "s", "ght" to "t", "ph" to "f", "[ts]ion" to "jn", "tch|sch|ch|sh" to "j", "sc(?=[eiy])|c(?=[eiy])" to "s",
        "ck|c|q" to "k", "x" to "ks", "z" to "s", "v" to "f", "th|d" to "t", "b" to "p", "g" to "k",
    ).map { (from, to) -> Regex(from) to to }
    private val MARKS = Regex("\\p{M}")
    private val QUIET = Regex("[^a-z]|(?<!^)[aeiouyhw]")
    private val TWICE = Regex("(.)\\1+")

    /** From 0 to 1. Counts the letters and, what matters more in short words, the sounds. */
    fun likeness(a: String, b: String): Float {
        val letters = likeness(a.filter(Char::isLetterOrDigit), b.filter(Char::isLetterOrDigit), ::distance)
        val (one, two) = of(a) to of(b)
        // Other alphabets have no sounds here.
        return if (one.isEmpty() || two.isEmpty()) letters else (letters + likeness(one, two, ::distance)) / 2
    }

    /** True if one could be mistaken for the other. In short words, a single letter in common is mere chance. */
    fun isAlike(a: String, b: String) = likeness(a, b) >= if (maxOf(a.length, b.length) <= 5) 0.65f else 0.52f

    /** What is left of a phrase without its vowels and without the many ways to spell a sound. */
    internal fun of(text: String): String {
        val plain = MARKS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "")
        val spelled = SPELLINGS.fold(plain) { now, (from, to) -> from.replace(now, to) }.replace(" ", "")
        return TWICE.replace(QUIET.replace(spelled, "").replace(Regex("^[aeiouyhw]"), "a"), "$1")
    }

    private fun likeness(a: String, b: String, distance: (String, String) -> Int) = 1 - distance(a, b) / maxOf(a.length, b.length, 1).toFloat()

    /** How many letters have to be changed, added or taken away. */
    private fun distance(a: String, b: String): Int {
        var last = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, last[j + 1] + 1, last[j] + if (a[i] == b[j]) 0 else 1)
            last = next
        }
        return last[b.length]
    }
}

/** A place where two texts differ. One of the two can be empty. */
class Hunk(val old: IntRange, val new: IntRange)

/** Where [new] is different from [old]. Null if the two are too long to compare. */
internal fun hunks(old: List<String>, new: List<String>): List<Hunk>? {
    var head = 0
    while (head < old.size && head < new.size && old[head] == new[head]) head++
    var tail = 0
    while (tail < old.size - head && tail < new.size - head && old[old.size - 1 - tail] == new[new.size - 1 - tail]) tail++
    val n = old.size - head - tail
    val m = new.size - head - tail
    if (n.toLong() * m > 400_000) return null

    // The longest row of words that both have in common.
    val common = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
        common[i][j] = if (old[head + i] == new[head + j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
    }
    val out = mutableListOf<Hunk>()
    var i = 0
    var j = 0
    while (i < n || j < m) {
        val (fromI, fromJ) = i to j
        while (i < n && j < m && old[head + i] != new[head + j]) if (common[i + 1][j] >= common[i][j + 1]) i++ else j++
        if (i == n || j == m) {
            i = n
            j = m
        }
        if (i > fromI || j > fromJ) out += Hunk(head + fromI until head + i, head + fromJ until head + j)
        while (i < n && j < m && old[head + i] == new[head + j]) {
            i++
            j++
        }
    }
    return out
}
