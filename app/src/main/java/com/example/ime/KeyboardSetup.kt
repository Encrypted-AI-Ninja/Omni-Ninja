package com.example.ime

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** The two steps that make Ninja Seek the phone's keyboard. The user takes both in Android's own windows. */
class KeyboardSetup(private val context: Context) {
    enum class State { Off, Allowed, InUse }

    private val keyboards = context.getSystemService(InputMethodManager::class.java)
    private val resolver = context.contentResolver

    val now: State
        get() = when {
            keyboards.enabledInputMethodList.none { it.packageName == context.packageName } -> State.Off
            keyboardInUse()?.packageName == context.packageName -> State.InUse
            else -> State.Allowed
        }

    /** Starts with the current state. */
    val changes: Flow<State> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(now)
            }
        }
        for (setting in listOf(Settings.Secure.ENABLED_INPUT_METHODS, Settings.Secure.DEFAULT_INPUT_METHOD)) {
            resolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, observer)
        }
        trySend(now)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate().distinctUntilChanged()

    /** Step one. */
    fun openAndroidsList() {
        try {
            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, NO_LIST, Toast.LENGTH_LONG).show()
        }
    }

    /** Step two, and the way to another keyboard. */
    fun choose() = keyboards.showInputMethodPicker()

    private fun keyboardInUse(): ComponentName? =
        Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.let(ComponentName::unflattenFromString)

    private companion object {
        const val NO_LIST = "This phone hides its list of keyboards. Look for \"keyboard\" in Android's settings."
    }
}
