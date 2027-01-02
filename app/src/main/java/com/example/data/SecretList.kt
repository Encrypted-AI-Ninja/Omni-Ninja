package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException

/** A secret in the vault that is made of several texts, such as the clipboard history. */
class SecretList(context: Context, private val name: String) {
    private val vault = Vault(context)

    /** Starts with the current texts. */
    val all: Flow<List<String>> = vault.values(name).map(::read)

    /** Returns false when the phone could not save it. */
    suspend fun change(change: (List<String>) -> List<String>): Boolean =
        vault.update(name) { saved -> change(read(saved)).takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() } }

    suspend fun clear() = vault.remove(name)

    private fun read(saved: String?): List<String> = try {
        val texts = JSONArray(saved ?: "[]")
        List(texts.length(), texts::getString)
    } catch (_: JSONException) {
        emptyList()
    }
}
