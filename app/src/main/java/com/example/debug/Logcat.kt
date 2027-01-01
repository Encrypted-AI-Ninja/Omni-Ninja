package com.example.debug

import kotlin.concurrent.thread

/** The phone's log. Android shows an app only its own lines, unless the user has allowed it more over USB. */
object Logcat {
    /** The newest lines are last. */
    fun read(): List<String> {
        val logcat = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "$MOST").redirectErrorStream(true).start()
        // It should end by itself. If it does not, this ends it, and with it the reading.
        val guard = thread(isDaemon = true) {
            try {
                Thread.sleep(PATIENCE)
                logcat.destroy()
            } catch (_: InterruptedException) {
                // It was done in time.
            }
        }
        return logcat.inputStream.bufferedReader().use { it.readLines() }.also { guard.interrupt() }
    }

    /** Lines that only differ in their time become one, with the number of the others. */
    fun fold(lines: List<String>): List<String> {
        val result = mutableListOf<String>()
        var repeats = 0
        for ((i, line) in lines.withIndex()) {
            if (i > 0 && textOf(line) == textOf(lines[i - 1])) {
                repeats++
            } else {
                if (repeats > 0) result += "    ... $repeats more like this"
                repeats = 0
                result += line
            }
        }
        if (repeats > 0) result += "    ... $repeats more like this"
        return result
    }

    /** Some lines of the log are longer than the rest of it. Only those are cut, never the words of a crash. */
    fun shorten(line: String): String = if (line.length > LONGEST_LINE && tagOf(line) != null) "${line.take(LONGEST_LINE)} ..." else line

    /** The line without its time. */
    private fun textOf(line: String) = FORM.find(line)?.groups?.get(1)?.let { line.substring(it.range.first) } ?: line

    /** Which part of the phone has written this line. Null if it has another form. */
    fun tagOf(line: String): String? = FORM.find(line)?.groupValues?.get(1)?.trim()

    /** 01-01 12:00:00.000  4711  4712 W Tag: text */
    private val FORM = Regex("""^\d\d-\d\d \d\d:\d\d:\d\d\.\d+ +\d+ +\d+ [VDIWEFA] (.*?) *: """)
    private const val MOST = 6_000

    /** In letters. */
    private const val LONGEST_LINE = 300

    /** In milliseconds. */
    private const val PATIENCE = 10_000L
}
