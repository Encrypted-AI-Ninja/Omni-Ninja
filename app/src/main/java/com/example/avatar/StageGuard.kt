package com.example.avatar

import android.app.ActivityManager
import android.content.Context
import androidx.core.content.edit
import com.example.data.SETTINGS

/**
 * Keeps a phone whose graphics driver can't draw the ninja from crashing again and again. Such a crash takes the whole app down and
 * can't be caught, so a note is left before the first picture and taken away once he is really there.
 */
class StageGuard(private val context: Context) {
    private val notes = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)

    /** False on old phones, and after two starts that never came to an end. */
    val isOpen: Boolean
        get() = context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion >= 0x30000 && !hasGivenUp

    /** True if this phone should be able to do it, but has failed. */
    val hasGivenUp get() = notes.getInt(FAILURES, 0) >= 2

    /** Call this right before the engine starts. */
    fun starts() {
        if (isTrying) return
        isTrying = true
        // At once, and not in the background: the next moment may be the last.
        notes.edit(commit = true) { putInt(FAILURES, notes.getInt(FAILURES, 0) + 1) }
    }

    /** He is on the screen, or the app went away before he was. */
    fun isFine() {
        if (!isTrying) return
        isTrying = false
        notes.edit { putInt(FAILURES, 0) }
    }

    /** The user wants to try once more. */
    fun tryAgain() {
        isTrying = false
        notes.edit { putInt(FAILURES, 0) }
    }

    private companion object {
        const val FAILURES = "stage_failures"

        @Volatile
        var isTrying = false
    }
}
