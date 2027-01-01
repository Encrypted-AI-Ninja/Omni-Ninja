package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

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

    /**
     * Does the work only while the switch is off. Switching it on cancels work that is still
     * running. Returns null in both cases.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun <T : Any> whileOff(work: suspend () -> T): T? =
        changes.mapLatest { isOn -> if (isOn) null else work() }.first()

    companion object {
        /** Nothing may be sent to Gemini while this is on. */
        fun offlineMode(context: Context) = SavedSwitch(context, "offline_mode")

        /** The floating ninja keeps quiet while this is on. */
        fun ninjaMuted(context: Context) = SavedSwitch(context, "ninja_muted")

        /** Screenshots, recordings and the list of recent apps show nothing of the app while this is on. */
        fun screenShield(context: Context) = SavedSwitch(context, "screen_shield")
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
