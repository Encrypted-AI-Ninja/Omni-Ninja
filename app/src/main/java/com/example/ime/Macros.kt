package com.example.ime

import android.content.Context
import com.example.data.Vault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException

/** Holding [letter] types [text]. */
data class Macro(val letter: String, val text: String)

/** The user's macros. They are kept in the vault, because a macro can be a home address or a phone number. */
class Macros(context: Context) {
    private val vault = Vault(context)

    /** Starts with the saved macros. Null as long as nothing was saved, and after Code Red has erased them. */
    val saved: Flow<List<Macro>?> = vault.values(NAME).map { it?.let(::read) }

    /** Starts with the current macros. There are always [MACROS] of them. */
    val all: Flow<List<Macro>> = saved.map { it ?: FIRST }

    /** Returns false if the phone could not save them. */
    suspend fun save(macros: List<Macro>): Boolean =
        vault.write(NAME, JSONArray(macros.map { JSONArray(listOf(it.letter, it.text)) }).toString())

    private fun read(saved: String): List<Macro>? = try {
        val rows = JSONArray(saved)
        List(MACROS) { rows.getJSONArray(it).run { Macro(getString(0), getString(1)) } }
    } catch (_: JSONException) {
        null
    }

    companion object {
        /** The macros of a new keyboard. */
        val FIRST = listOf(Macro("e", "🚀"), Macro("l", "❤️"), Macro("g", "👻"))

        private const val NAME = "macros"
    }
}
