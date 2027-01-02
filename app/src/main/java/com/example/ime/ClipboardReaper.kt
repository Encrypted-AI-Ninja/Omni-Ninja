package com.example.ime

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Takes private details off the phone's clipboard, where other apps could read them: 45 seconds after they were copied,
 * or as soon as the screen goes off. Only works inside the keyboard that is in use, because Android shows the clipboard
 * to nobody else in the background.
 */
class ClipboardReaper(private val context: Context) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val privacy = SavedSwitch.privacy(context)

    /** Goes on while the privacy switch is on, and starts again with it. */
    suspend fun reap() = privacy.changes.collectLatest { isOn -> if (isOn) watch() }

    private suspend fun watch() =
        clipboard.changes().onStart { emit(Unit) }.collectLatest {
            if (holdsSecret()) {
                withTimeoutOrNull(LIFETIME) { screenOffs().first() }
                if (holdsSecret()) clear()
            }
        }

    private fun holdsSecret(): Boolean {
        val clip = clipboard.clip() ?: return false
        return clip.isMarkedSecret || clip.texts().any(Scrubber::isSensitive)
    }

    private fun clear() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
    }

    private fun screenOffs(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        awaitClose { context.unregisterReceiver(receiver) }
    }

    private companion object {
        /** In milliseconds. Long enough to paste it somewhere. */
        const val LIFETIME = 45_000L
    }
}
