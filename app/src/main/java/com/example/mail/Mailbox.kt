package com.example.mail

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The user's Gmail on the screen. It is off until the user taps CONNECT. Emails are only held while they are looked at; the phone keeps
 * nothing but the address, in the vault.
 */
class Mailbox(context: Context, private val scope: CoroutineScope, private val gmail: Gmail = Gmail(context)) {
    private val vault = Vault(context)

    /** False until the phone has looked whether Gmail is connected. */
    var isKnown by mutableStateOf(false)
        private set

    /** Null while Gmail is not connected. Empty if Google did not say whose it is. */
    var address by mutableStateOf<String?>(null)
        private set

    var isBusy by mutableStateOf(false)
        private set

    /** What went wrong, or null. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** What went well, or null. */
    var news by mutableStateOf<String?>(null)
        private set

    /** True if Google wants the user's OK once more. */
    var isSignedOut by mutableStateOf(false)
        private set

    /** Google's own window, which has to be opened now. */
    var window by mutableStateOf<PendingIntent?>(null)
        private set

    /** Null before anything was fetched. */
    var mails by mutableStateOf<List<Mail>?>(null)
        private set

    /** True if there are older ones. */
    val hasMore get() = next != null
    private var next by mutableStateOf<String?>(null)

    /** What the list was searched for. Empty for the unread ones. */
    var searched by mutableStateOf("")
        private set

    private var work: Job? = null
    private var isSaved = false

    init {
        scope.launch {
            vault.values(NAME).collect { saved ->
                // Switched off somewhere else, or erased by Code Red.
                if (saved == null && isSaved) {
                    work?.cancel()
                    gmail.forget()
                    drop()
                }
                isSaved = saved != null
                if (saved != null) {
                    address = saved
                    gmail.address = saved
                }
                isKnown = true
            }
        }
    }

    fun connect() = act {
        when (val got = gmail.connect()) {
            is Gmail.Got.Problem -> say(got)
            is Gmail.Got.Here -> if (got.it == null) welcome() else window = got.it
        }
    }

    /** Google's window is open now. */
    fun windowIsOpen() {
        window = null
    }

    /** Google's window is closed again. */
    fun finish(result: Intent?) = act {
        when (val got = gmail.finish(result)) {
            is Gmail.Got.Problem -> say(got)
            is Gmail.Got.Here -> if (got.it == null) welcome() else window = got.it
        }
    }

    private suspend fun welcome() {
        isSignedOut = false
        val whose = gmail.whose()
        // Nothing is kept yet, so that the set-up stays in sight.
        if (whose is Gmail.Got.Problem && address == null) return say(whose)
        val name = (whose as? Gmail.Got.Here)?.it ?: address.orEmpty()
        address = name
        gmail.address = name
        val isKept = vault.write(NAME, name)
        if (whose is Gmail.Got.Problem) return say(whose)
        news = if (isKept) "Connected. I can look at your email, and nothing else." else "Connected, but this phone could not save it. You will have to connect again next time."
        fetch("", from = null)
    }

    /** Forgets everything here and takes the right back at Google. */
    fun disconnect() {
        // From here on, the erased address is no news.
        isSaved = false
        act {
            drop()
            vault.remove(NAME)
            if (gmail.disconnect()) news = GONE else problem = HALF_GONE
        }
    }

    private fun drop() {
        address = null
        mails = null
        next = null
        searched = ""
        isSignedOut = false
    }

    fun unread() = act { fetch("", from = null) }

    fun search(words: String) = act { fetch(words.trim(), from = null) }

    /** The next twenty. */
    fun more() {
        val from = next ?: return
        act { fetch(searched, from) }
    }

    private suspend fun fetch(words: String, from: String?) {
        if (from == null) {
            mails = null
            next = null
            searched = words
        }
        when (val got = if (words.isEmpty()) gmail.unread(from) else gmail.search(words, from)) {
            is Gmail.Got.Problem -> say(got)
            is Gmail.Got.Here -> {
                mails = (mails.orEmpty() + got.it.mails).distinctBy { it.id }
                next = got.it.next
                if (got.it.missing > 0) problem = if (got.it.missing == 1) "One email did not come through." else "${got.it.missing} emails did not come through."
            }
        }
    }

    /** Fetches one email. */
    fun open(mail: Mail, show: (Letter) -> Unit) = act {
        when (val got = gmail.open(mail.id)) {
            is Gmail.Got.Problem -> say(got)
            is Gmail.Got.Here -> show(got.it)
        }
    }

    private fun say(trouble: Gmail.Got.Problem) {
        problem = trouble.message
        isSignedOut = trouble.isSignedOut
    }

    private fun act(what: suspend () -> Unit) {
        work?.cancel()
        problem = null
        news = null
        isBusy = true
        val mine = scope.launch { what() }
        work = mine
        mine.invokeOnCompletion { if (work === mine) isBusy = false }
    }

    companion object {
        /** True while Gmail is connected, on any screen. */
        fun isConnected(context: Context): Flow<Boolean> = Vault(context).values(NAME).map { it != null }

        internal const val NAME = "gmail_address"
        internal const val GONE = "Disconnected. I forgot everything, and Google has taken the right back."
        internal const val HALF_GONE = "Disconnected. I forgot everything here, but I could not tell Google. To take the right back there too, open myaccount.google.com/connections and remove this app."
    }
}
