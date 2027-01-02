package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** One setting that survives a restart. The app, the floating ninja and the keyboard all see a change at once. */
class Saved<T>(private val file: SharedPreferences, private val read: SharedPreferences.() -> T, private val write: SharedPreferences.Editor.(T) -> Unit) {
    var value: T
        get() = file.read()
        set(new) = file.edit { write(new) }

    /** Starts with the value of now. */
    val changes: Flow<T> = file.changes().map { file.read() }.distinctUntilChanged()

    companion object {
        private fun file(context: Context) = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)

        inline fun <reified T : Enum<T>> choice(context: Context, name: String, first: T): Saved<T> = choice(context, name, first, enumValues<T>())

        fun <T : Enum<T>> choice(context: Context, name: String, first: T, all: Array<T>) =
            Saved(file(context), { getString(name, null).let { saved -> all.find { it.name == saved } } ?: first }, { putString(name, it.name) })

        fun text(context: Context, name: String, first: String = "") = Saved(file(context), { getString(name, null) ?: first }, { putString(name, it) })

        fun number(context: Context, name: String, first: Int) = Saved(file(context), { getInt(name, first) }, { putInt(name, it) })

        fun texts(context: Context, name: String) = Saved<Set<String>>(file(context), { getStringSet(name, null).orEmpty().toSet() }, { putStringSet(name, it) })
    }
}
