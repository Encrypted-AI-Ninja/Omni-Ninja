package com.example.ears

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.claims.Payments
import com.example.voice.CypherLine
import com.example.voice.CypherLines
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the keyboard counts. */
enum class Kind(val label: String) { Texts("TEXTS"), Messenger("MESSENGER"), Gmail("GMAIL"), Proton("PROTON"), Missed("MISSED") }

/**
 * Something that waits to be read.
 *
 * @property count how many messages are in it
 * @property answer how the app itself wants to be answered, or null if it can't be
 */
class Waiting(val key: String, val kind: Kind, val from: String, val text: String, val time: Long, val count: Int, private val answer: Notification.Action?, private val page: PendingIntent?) {
    val canAnswer get() = answer != null

    /** Somebody who is not in the user's contacts. */
    val isStranger get() = kind == Kind.Texts && Spotter.isStranger(from)
    val looksLikeSpam get() = kind == Kind.Texts && Spotter.looksLikeSpam(from, text) || kind == Kind.Missed && Spotter.isMarked("$from $text")

    /** Hands the words over to the app, which sends them like its own. The app has to be there for it. */
    fun answer(context: Context, words: String): Boolean {
        val action = answer ?: return false
        val inputs = action.remoteInputs ?: return false
        val intent = Intent()
        val box = inputs.first { it.allowFreeFormInput }
        RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { putCharSequence(box.resultKey, words) })
        return send { action.actionIntent.send(context, 0, intent) }
    }

    /** Opens the message in its own app. */
    fun open(): Boolean = page != null && send { page.send() }

    private fun send(how: () -> Unit) = try {
        how()
        true
    } catch (_: PendingIntent.CanceledException) {
        false
    }
}

/**
 * The messages that wait right now. They are read from Android's notifications, only after the user has allowed it, and are kept
 * nowhere: when this app goes, they are gone.
 */
object Unread {
    private val _all = MutableStateFlow(emptyList<Waiting>())

    /** Newest first. */
    val all: StateFlow<List<Waiting>> = _all.asStateFlow()

    fun show(waiting: List<Waiting>) {
        _all.value = waiting.sortedByDescending { it.time }
    }

    private val _call = MutableStateFlow<Call?>(null)

    /** The call that rings or goes on right now. One that rings comes first. */
    val call: StateFlow<Call?> = _call.asStateFlow()

    fun show(call: Call?) {
        _call.value = call
    }

    /** Android's own way to take notifications away. It is only there while Android lets this app see them. */
    interface Ears {
        fun clear(keys: List<String>)

        /** @param pause in milliseconds, until they come back */
        fun snooze(keys: List<String>, pause: Long)
    }

    internal var ears: Ears? = null

    val canSnooze get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    /** Takes their notifications away. The messages themselves stay in their apps. Returns false if Android did not let it. */
    fun clear(waiting: List<Waiting>) = tell { clear(waiting.map { it.key }) }

    /** Puts them away for a while. */
    fun snooze(waiting: List<Waiting>, pause: Long) = canSnooze && tell { snooze(waiting.map { it.key }, pause) }

    private fun tell(what: Ears.() -> Unit): Boolean {
        val ears = ears ?: return false
        return try {
            ears.what()
            true
        } catch (_: RuntimeException) {
            false // Not connected any more.
        }
    }

    /** True if the user lets this app see notifications. */
    fun isAllowed(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Android's page on which the user allows it or takes it back. */
    fun permissionPage(context: Context): Intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, NinjaEars::class.java).flattenToString())
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}

/** Android tells this service about notifications, once the user has allowed it. */
class NinjaEars : NotificationListenerService(), Unread.Ears {
    override fun onListenerConnected() {
        Unread.ears = this
        look()
    }

    override fun onListenerDisconnected() = leave()

    override fun clear(keys: List<String>) = keys.forEach(::cancelNotification)

    override fun snooze(keys: List<String>, pause: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) for (key in keys) snoozeNotification(key, pause)
    }

    private fun leave() {
        if (Unread.ears === this) Unread.ears = null
        Unread.show(emptyList())
        Unread.show(null as Call?)
    }

    override fun onNotificationPosted(posted: StatusBarNotification?) {
        Payments.hear(this, posted)
        look()
        posted?.let(::spot)
    }

    /** What he has already said something about. */
    private val spotted = ArrayDeque<Int>()

    /** Only for what comes in just now, and only once. What was there before the app stays unsaid. */
    private fun spot(posted: StatusBarNotification) {
        if (!Spotter.switch(this).isOn || System.currentTimeMillis() - posted.postTime > FRESH) return
        val call = Call.of(posted)
        val text = if (call == null && kindOf(this, posted) == Kind.Texts && posted.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0) read(posted, Kind.Texts) else null
        val line = when {
            call != null -> CypherLine.Spam.takeIf { call.isRinging && call.isMarked }
            text == null -> null
            text.looksLikeSpam -> CypherLine.Spam
            text.isStranger -> CypherLine.Stranger
            else -> null
        } ?: return
        val sign = listOf(posted.key, text?.text, text?.count).hashCode()
        if (sign in spotted) return
        spotted.addLast(sign)
        if (spotted.size > 40) spotted.removeFirst()
        CypherLines.of(this).say(line)
    }

    override fun onNotificationRemoved(removed: StatusBarNotification?) = look()

    override fun onDestroy() {
        super.onDestroy()
        leave()
    }

    private fun look() {
        val now = try {
            activeNotifications.orEmpty().toList()
        } catch (_: RuntimeException) {
            emptyList() // Not connected any more.
        }
        Unread.show(waiting(this, now))
        val calls = now.mapNotNull(Call::of)
        Unread.show(calls.find { it.isRinging } ?: calls.firstOrNull())
    }

    companion object {
        /** In milliseconds. */
        private const val FRESH = 60_000L
        private val GMAIL = setOf("com.google.android.gm")
        private val MESSENGER = setOf("com.facebook.orca", "com.facebook.mlite")
        private val PROTON = setOf("ch.protonmail.android")
        private val TEXTS = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.messaging", "com.android.mms")

        internal fun kindOf(context: Context, posted: StatusBarNotification): Kind? = when {
            posted.notification.category == MISSED_CALL -> Kind.Missed
            posted.packageName in MESSENGER -> Kind.Messenger
            posted.packageName in GMAIL -> Kind.Gmail
            posted.packageName in PROTON -> Kind.Proton
            posted.packageName in TEXTS || posted.packageName == Telephony.Sms.getDefaultSmsPackage(context) -> Kind.Texts
            else -> null
        }

        /** The ones that count. A summary only counts when nothing stands behind it. */
        internal fun waiting(context: Context, posted: List<StatusBarNotification>): List<Waiting> {
            val known = posted.filterNot { it.isOngoing }.mapNotNull { one -> kindOf(context, one)?.let { one to it } }
            val groups = known.map { it.first }.filterNot { it.isSummary }.map { it.groupKey }.toSet()
            return known.filterNot { (one, _) -> one.isSummary && one.groupKey in groups }.map { (one, kind) -> read(one, kind) }
        }

        private val StatusBarNotification.isSummary get() = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

        private fun read(one: StatusBarNotification, kind: Kind): Waiting {
            val extras = one.notification.extras
            val talk = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(one.notification)
            val last = talk?.messages?.lastOrNull()
            val from = talk?.conversationTitle ?: last?.person?.name ?: extras.getCharSequence(Notification.EXTRA_TITLE) ?: kind.label
            val text = last?.text ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT) ?: ""
            // Somebody without a name is the user.
            val count = talk?.messages?.count { it.person != null }?.coerceAtLeast(1) ?: one.notification.number.coerceAtLeast(1)
            val answer = one.notification.actions?.firstOrNull { action -> action.remoteInputs?.any { it.allowFreeFormInput } == true }
            return Waiting(one.key, kind, from.toString(), text.toString(), one.postTime, count, answer, one.notification.contentIntent)
        }

        /** [Notification.CATEGORY_MISSED_CALL], which older phones don't have a name for. */
        private const val MISSED_CALL = "missed_call"
    }
}
