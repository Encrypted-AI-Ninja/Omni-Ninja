package com.example.debug

import android.content.Context
import java.io.File
import java.util.Date

/** Keeps what a crash of this app said. Android only remembers that there was one. */
object CrashKeeper {
    /** In letters. */
    private const val LONGEST = 40_000

    fun install(context: Context) {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        if (next is Keeper) return
        Thread.setDefaultUncaughtExceptionHandler(Keeper(context.applicationContext, next))
    }

    private class Keeper(private val context: Context, private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, crash: Throwable) = keep(context, thread, crash, next)
    }

    /** @param next Android's own way to deal with the crash. It comes in any case. */
    fun keep(context: Context, thread: Thread, crash: Throwable, next: Thread.UncaughtExceptionHandler?) {
        try {
            file(context).writeText("${Date()}, thread \"${thread.name}\"\n${crash.stackTraceToString()}".take(LONGEST))
        } catch (_: Throwable) {
            // No memory or no space. The crash itself matters more.
        } finally {
            next?.uncaughtException(thread, crash)
        }
    }

    /** Null if there was none. */
    fun last(context: Context): String? = file(context).takeIf { it.exists() }?.readText()

    fun forget(context: Context) {
        file(context).delete()
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, "last_crash.txt")
}
