package com.example.files

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.IntentCompat
import com.example.setDarkContent
import com.example.ui.OrganizerPage

/**
 * Sorts many files at once. It opens from the app, from the keyboard, from the radar's notification, and from the share menu of every
 * other app as "Sort with Omni Ninja".
 */
class OrganizerActivity : ComponentActivity() {
    private val wish = mutableStateOf<Wish?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a turn of the phone, the files are on the desk already.
        if (savedInstanceState == null) wish.value = Wish.of(intent, packageName)
        setDarkContent { OrganizerPage(Desk.of(this), wish.value, { wish.value = null }, ::finish) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        wish.value = Wish.of(intent, packageName)
    }

    companion object {
        internal const val PICKS = "picks"
        internal const val DOWNLOADS = "downloads"

        /** @param picksNow true opens Android's file picker right away */
        fun intent(context: Context, picksNow: Boolean): Intent = Intent(context, OrganizerActivity::class.java).putExtra(PICKS, picksNow)

        /** Takes all files that lie around in Downloads. */
        fun forDownloads(context: Context): Intent = Intent(context, OrganizerActivity::class.java).putExtra(DOWNLOADS, true)
    }
}

/** What the screen should do as soon as it opens. */
sealed interface Wish {
    data object Pick : Wish

    data object Downloads : Wish

    /** Files that another app shares. */
    data class Take(val files: List<Uri>) : Wish

    companion object {
        /** @param ownPackage the name of this app. Null if the intent wants nothing in particular */
        fun of(intent: Intent, ownPackage: String): Wish? {
            val shared = when (intent.action) {
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                else -> null
            }
            return when {
                // Another app could hand over the address of a file that belongs to this one, and have it copied into the open.
                shared != null -> Take(shared.filter { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority?.substringAfterLast('@')?.startsWith(ownPackage) == false })
                intent.getBooleanExtra(OrganizerActivity.PICKS, false) -> Pick
                intent.getBooleanExtra(OrganizerActivity.DOWNLOADS, false) -> Downloads
                else -> null
            }
        }
    }
}
