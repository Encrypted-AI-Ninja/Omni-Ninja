package com.example.mail

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Brains
import com.example.grab.Catches
import com.example.setDarkContent

/** What the pages about emails work with. It outlives a turn of the phone, and nothing of it is saved. */
class MailViewModel @JvmOverloads constructor(application: Application, brains: Brains = Brains(application), gmail: Gmail = Gmail(application)) : AndroidViewModel(application) {
    val desk = MailDesk(application, viewModelScope, brains)
    val box = Mailbox(application, viewModelScope, gmail)
    val todos = MailTodos(application)

    /** True once the email that the user came with lies on the desk. */
    var hasStarted = false
}

/** Explains an email in plain words: a picture of one that was picked, snipped or shared into the app, or one from the user's Gmail. */
class MailActivity : ComponentActivity() {
    private val mail: MailViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!mail.hasStarted) {
            mail.hasStarted = true
            take(intent)
        }
        setDarkContent { MailPage(mail, isGmail = intent.getBooleanExtra(GMAIL, false), ::finish) }
    }

    private fun take(intent: Intent) {
        val snips = Catches(this)
        when {
            intent.getBooleanExtra(SNIPPED_WORDS, false) -> snips.words.value?.let { mail.desk.open(Letter(text = it, clues = cluesIn(it))) }
            intent.getBooleanExtra(SNIP, false) -> snips.all.value.lastOrNull { it.isPicture }?.let { mail.desk.open(it.uri) }
            // Everybody may start this screen, so it does not open anything but what other apps hand out on purpose.
            else -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let(mail.desk::open)
        }
    }

    companion object {
        private const val GMAIL = "gmail"
        private const val SNIP = "snip"
        private const val SNIPPED_WORDS = "snipped_words"

        private fun intent(context: Context) = Intent(context, MailActivity::class.java)

        fun gmail(context: Context): Intent = intent(context).putExtra(GMAIL, true)

        /** For a picture that the user has just picked. */
        fun picture(context: Context, picture: Uri): Intent = intent(context).putExtra(Intent.EXTRA_STREAM, picture)

        /** For the last picture or the last words that were cut out of the screen. */
        fun snip(context: Context, isWords: Boolean): Intent = intent(context).putExtra(if (isWords) SNIPPED_WORDS else SNIP, true)
    }
}
