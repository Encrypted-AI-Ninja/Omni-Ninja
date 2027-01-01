package com.example.ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import com.example.data.Vault
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException

/** The texts the user copied lately, newest first. They are kept in the vault. */
class Clips(context: Context) {
    private val vault = Vault(context)

    val all: Flow<List<String>> = vault.values(NAME).map(::read)

    suspend fun add(text: String) {
        if (text.isNotBlank() && text.length <= LONGEST) change { listOf(text) + (it - text) }
    }

    suspend fun remove(text: String) = change { it - text }

    /** For a key or a password that was copied, however it was copied. */
    suspend fun forget(secret: String) = change { texts -> texts.filterNot { it.withoutSpaces() == secret.withoutSpaces() } }

    suspend fun clear() = vault.remove(NAME)

    private suspend fun change(change: (List<String>) -> List<String>) {
        vault.update(NAME) { saved ->
            val texts = change(read(saved)).take(MOST)
            if (texts.isEmpty()) null else JSONArray(texts).toString()
        }
    }

    private fun read(saved: String?): List<String> = try {
        val texts = JSONArray(saved ?: "[]")
        List(texts.length(), texts::getString)
    } catch (_: JSONException) {
        emptyList()
    }

    private fun String.withoutSpaces() = filterNot(Char::isWhitespace)

    companion object {
        const val NOTHING_YET = "Nothing copied yet. What you copy from now on shows up here."
        const val OFF = "The clipboard history is switched off. The keyboard settings can switch it on."
        const val LOCKED = "Unlock the phone to see what you copied."

        private const val NAME = "clips"
        private const val MOST = 20

        /** In letters. Saving a whole book with every copy would slow the phone down. */
        private const val LONGEST = 20_000
    }
}

/** Every text that is copied in any app. Android reports them only to the keyboard that is in use. */
fun ClipboardManager.copies(): Flow<String> = callbackFlow {
    val listener = ClipboardManager.OnPrimaryClipChangedListener { copiedText()?.let(::trySend) }
    addPrimaryClipChangedListener(listener)
    awaitClose { removePrimaryClipChangedListener(listener) }
}

private fun ClipboardManager.copiedText(): String? {
    val clip: ClipData? = try {
        primaryClip
    } catch (_: RuntimeException) {
        null // Too big to be handed over, or the other app is gone.
    }
    if (clip == null || clip.itemCount == 0) return null
    val isSecret = clip.description.extras?.getBoolean(IS_SENSITIVE) ?: false
    return if (isSecret) null else clip.getItemAt(0).text?.toString()
}

/** [ClipDescription.EXTRA_IS_SENSITIVE], which Android has had a name for only since version 13. */
private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
