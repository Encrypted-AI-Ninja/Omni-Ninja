package com.example.ears

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.StatusBarNotification
import com.example.data.SavedSwitch

/** Tells strangers and spam from everybody else, only by what the phone's own apps show. Nobody is looked up anywhere. */
object Spotter {
    /** True while the user wants it. */
    fun switch(context: Context) = SavedSwitch(context, "spot_strangers", true)

    private val NUMBER = Regex("""[+\d\s().\-]+""")

    /** The words with which phone companies and phone apps mark a caller. */
    private val MARK = Regex("""\b((suspected|potential|possible|likely|probable)\s+(spam|scam|fraud)|(spam|scam|fraud)\s+(likely|risk|call|caller|number|warning)|telemarket\w*|robo\s?call\w*)\b""", RegexOption.IGNORE_CASE)
    private val LINK = Regex("""(https?://|www\.|\b[\w-]+\.(com|net|org|info|top|xyz|cc|ly|co|me|site|online|shop|vip|icu)\b(/\S*)?)""", RegexOption.IGNORE_CASE)
    private val PRESSURE = Regex(
        """\b(urgent\w*|immediately|final (notice|warning)|last chance|act now|suspend\w*|verify|unpaid|overdue|toll|e-?z\s?pass|package|parcel|usps|fedex|irs|refund|prize|winner|won|gift ?card|bitcoin|crypto|loan|locked|click|claim your)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * A phone number in the place of a name: the user does not have them in their contacts. The short numbers of companies, which
     * send codes and appointments, are no strangers.
     */
    fun isStranger(from: String) = NUMBER.matches(from.trim()) && from.count { it.isDigit() } in 7..15

    fun isMarked(text: String) = MARK.containsMatchIn(text)

    /** A guess, and the keyboard says so: a stranger who sends a link and is in a hurry. */
    fun looksLikeSpam(from: String, text: String) = isMarked("$from $text") || isStranger(from) && LINK.containsMatchIn(text) && PRESSURE.containsMatchIn(text)
}

/**
 * A call that rings or goes on, as the phone app shows it.
 *
 * @property isMarked true if the phone app or the phone company says that it is spam
 */
class Call(val key: String, val from: String, val isRinging: Boolean, val isMarked: Boolean, private val answer: PendingIntent?, private val decline: PendingIntent?, private val speaker: PendingIntent?, private val page: PendingIntent?) {
    val canDecline get() = decline != null
    val canAnswer get() = answer != null

    fun answer() = press(answer)

    fun decline() = press(decline)

    /** Presses the speaker button of the phone app. False if it shows none. */
    fun speaker() = press(speaker)

    /** Opens the screen of the call. */
    fun open() = press(page)

    private fun press(button: PendingIntent?) = try {
        button?.send()
        button != null
    } catch (_: PendingIntent.CanceledException) {
        false
    }

    companion object {
        // Android's own names for them. Older phones don't know them.
        private const val TYPE = "android.callType"
        private const val RINGS = 1
        private const val GOES_ON = 2

        /** Null if it is no call, or if it is over. */
        fun of(posted: StatusBarNotification): Call? {
            val one = posted.notification
            val extras = one.extras ?: return null
            val type = extras.getInt(TYPE, 0)
            if (one.category != Notification.CATEGORY_CALL && type == 0) return null
            if (!posted.isOngoing) return null
            val buttons = one.actions.orEmpty().filter { it.actionIntent != null }
            fun button(vararg words: String) = buttons.firstOrNull { action -> words.any { action.title?.contains(it, ignoreCase = true) == true } }?.actionIntent
            fun own(name: String) = @Suppress("DEPRECATION") extras.getParcelable<PendingIntent>(name)
            val answer = own("android.answerIntent") ?: button("answer", "accept")
            val decline = own("android.declineIntent") ?: button("decline", "reject")
            val speaker = button("speaker")
            val isRinging = if (type == 0) answer != null && decline != null else type == RINGS
            // A phone app that is only getting ready shows no buttons at all.
            if (!isRinging && type != GOES_ON && speaker == null && button("hang up", "end call") == null) return null
            val words = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, "android.verificationText").mapNotNull { extras.getCharSequence(it)?.toString() }
            return Call(posted.key, words.firstOrNull { it.isNotBlank() } ?: "Somebody", isRinging, Spotter.isMarked(words.joinToString(" ")), answer.takeIf { isRinging }, decline.takeIf { isRinging }, speaker, one.contentIntent)
        }
    }
}
