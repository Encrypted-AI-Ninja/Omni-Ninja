package com.example.ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.example.data.SecretList
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The texts the user copied lately, newest first. They are kept in the vault. */
class Clips(context: Context) {
    private val saved = SecretList(context, "clips")

    val all: Flow<List<String>> = saved.all

    suspend fun add(text: String) {
        if (text.isNotBlank() && text.length <= LONGEST) saved.change { (listOf(text) + (it - text)).take(MOST) }
    }

    suspend fun remove(text: String) = saved.change { it - text }

    /** For a key or a password that was copied, however it was copied. */
    suspend fun forget(secret: String) = saved.change { texts -> texts.filterNot { it.withoutSpaces() == secret.withoutSpaces() } }

    suspend fun clear() = saved.clear()

    private fun String.withoutSpaces() = filterNot(Char::isWhitespace)

    companion object {
        const val NOTHING_YET = "Nothing copied yet. What you copy from now on shows up here."
        const val OFF = "The clipboard history is switched off. The keyboard settings can switch it on."
        const val LOCKED = "Unlock the phone to see what you copied."

        private const val MOST = 20

        /** In letters. Saving a whole book with every copy would slow the phone down. */
        private const val LONGEST = 20_000
    }
}

/** Every text that is copied in any app. Android reports them only to the keyboard that is in use. */
fun ClipboardManager.copies(): Flow<String> = onEachCopy { clip()?.takeUnless { it.isMarkedSecret }?.texts()?.firstOrNull() }

/** Emits whenever something else is on the clipboard. */
internal fun ClipboardManager.changes(): Flow<Unit> = onEachCopy { }

private fun <T : Any> ClipboardManager.onEachCopy(look: () -> T?): Flow<T> = callbackFlow {
    val listener = ClipboardManager.OnPrimaryClipChangedListener { look()?.let(::trySend) }
    addPrimaryClipChangedListener(listener)
    awaitClose { removePrimaryClipChangedListener(listener) }
}

internal fun ClipboardManager.clip(): ClipData? = try {
    primaryClip
} catch (_: RuntimeException) {
    null // Too big to be handed over, or the other app is gone.
}

/** Takes the last copy off the clipboard, if it is a text. */
internal fun ClipboardManager.forgetCopy() {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clearPrimaryClip() else setPrimaryClip(ClipData.newPlainText("", ""))
    } catch (_: RuntimeException) {
        // Some phones refuse.
    }
}

internal fun ClipData.texts(): List<String> = List(itemCount, ::getItemAt).mapNotNull { it.text?.toString() }

/** Password managers mark what they copy. */
internal val ClipData.isMarkedSecret get() = description.extras?.getBoolean(IS_SENSITIVE) ?: false

/** [ClipDescription.EXTRA_IS_SENSITIVE], which Android has had a name for only since version 13. */
private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
