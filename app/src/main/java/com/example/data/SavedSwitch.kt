package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * An on/off setting that survives a restart. The app, the floating ninja and the keyboard each make
 * their own copy, and all of them see a change at once.
 */
class SavedSwitch private constructor(context: Context, private val key: String) {
    private val saved = context.getSharedPreferences("companion_settings", Context.MODE_PRIVATE)

    var isOn: Boolean
        get() = saved.getBoolean(key, false)
        set(value) = saved.edit { putBoolean(key, value) }

    /** Starts with the current position of the switch. */
    val changes: Flow<Boolean> = saved.changes().map { isOn }.distinctUntilChanged()

    companion object {
        /** Nothing may be sent to Gemini while this is on. */
        fun offlineMode(context: Context) = SavedSwitch(context, "offline_mode")

        /** The floating ninja keeps quiet while this is on. */
        fun ninjaMuted(context: Context) = SavedSwitch(context, "ninja_muted")
    }
}

/** Emits once at the start and again after every change. */
fun SharedPreferences.changes(): Flow<Unit> = callbackFlow {
    // Android forgets a listener that nobody else holds. This one lives as long as the flow.
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
    registerOnSharedPreferenceChangeListener(listener)
    trySend(Unit)
    awaitClose { unregisterOnSharedPreferenceChangeListener(listener) }
}.conflate()
