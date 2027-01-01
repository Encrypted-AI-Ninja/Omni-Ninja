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

/** The file with the settings of the app. */
internal const val SETTINGS = "companion_settings"

/**
 * An on/off setting that survives a restart. The app, the floating ninja and the keyboard each make
 * their own copy, and all of them see a change at once.
 */
class SavedSwitch(context: Context, private val key: String, private val isOnAtFirst: Boolean = false) {
    private val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)

    var isOn: Boolean
        get() = saved.getBoolean(key, isOnAtFirst)
        set(value) = saved.edit { putBoolean(key, value) }

    /** Starts with the current position of the switch. */
    val changes: Flow<Boolean> = saved.changes().map { isOn }.distinctUntilChanged()

    companion object {
        /** Nothing may go to the AIs in the cloud while this is on. */
        fun offlineMode(context: Context) = SavedSwitch(context, "offline_mode")

        /** The floating ninja keeps quiet while this is on. */
        fun ninjaMuted(context: Context) = SavedSwitch(context, "ninja_muted")

        /** Screenshots, recordings and the list of recent apps show nothing of the app while this is on. */
        fun screenShield(context: Context) = SavedSwitch(context, "screen_shield")

        /** The keyboard remembers nothing and nobody in the cloud is asked, in any app, while this is on. */
        fun incognito(context: Context) = SavedSwitch(context, "incognito")

        /** Private details are hidden from the AIs in the cloud while this is on. */
        fun privacy(context: Context) = SavedSwitch(context, "privacy_offline")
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
