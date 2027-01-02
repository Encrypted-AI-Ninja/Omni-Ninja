package com.example.claims

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import com.example.data.SavedSwitch
import com.example.data.Vault
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject

/** A payment that an app has told about. @property cents below zero for money that went out */
data class Payment(val cents: Long, val who: String?, val kind: Kind) {
    val what get() = if (cents < 0) who?.let { "To $it" } ?: "Money sent" else who?.let { "From $it" } ?: "Money received"
}

/** Recognizes payments in the words of a notification. */
object PaymentWords {
    /** Codes are none of the app's business, whatever else stands there. */
    private val CODE = words("codes?|passcode|otp|one[- ]?time|verification|verify|2fa|pin|password")

    /** Has not happened, or somebody only wants to sell something. */
    private val NOT_REAL = words(
        "due|declined|failed|denied|cancell?ed|reversed|requests?|requested|requesting|scheduled|upcoming|pending|reminder|offers?|earn|earned|win|won|up to|save|off|could|may (?:be|receive|get|have)|will|" +
            "discount|cash ?back|coupon|bonus|if you|approve|invoice|owes?|limit|low balance|wants",
    )
    private const val AMOUNT = "((?:US)?[$\u20AC\u00A3] ?\\d[\\d,]*(?:\\.\\d{2})?|\\d[\\d,]*\\.\\d{2} ?USD)(?![\\d%])"
    /** A name right in front of a verb or an amount. */
    private const val SOMEBODY = "(?!you\\b)([\\p{L}\\d][\\p{L}\\p{N} .&'*#-]{0,60}?)"

    /** A name at the end, up to where the sentence goes on. */
    private const val WHO = "([\\p{L}\\d][\\p{L}\\p{N} .&'*#-]{0,60}?)(?=\\s+(?:on|for|is|was|has|have|with|via|using|to|from|in|at|into|your|account|ending|ref|and)\\b|\\.(?:\\s|$)|[,;:!(\\n]|$)"

    /** What an insurer or an office pays. Everything else that is called "your payment" is what the user has paid. */
    private const val PAID_TO_USER = "benefits?|claims?|disability|security|ssi|ssdi|payroll|refund|settlement|unemployment|pension|dividend"
    private val OUT_FIRST = listOf(
        rule("(?:received|got|posted|processed|credited|applied|thanks? (?:you )?for) your (?:(?!(?:$PAID_TO_USER)\\b)\\w+ ){0,3}payment(?: of| for)?:? $AMOUNT"),
        rule("\\byour (?:(?!(?:$PAID_TO_USER)\\b)\\w+ ){0,3}payment (?:of|for) $AMOUNT(?! from)(?: \\w+){0,3}? (?:received|credited|posted|processed|applied)\\b"),
        rule("\\b(?:payment|transfer) to (?!your?\\b)$SOMEBODY (?:of|for) $AMOUNT"),
    )
    private val IN = listOf(
        rule("\\b(?:received|got)\\b(?: a)?(?: \\w+){0,3}?:? $AMOUNT(?: \\w+){0,2}? from $WHO"),
        rule("(?:^|[.!:\\n] ?)$SOMEBODY (?:just )?(?:sent|paid|transferred)(?: you)? $AMOUNT(?! to (?!you\\b))"),
        rule("\\b(?:payment|transfer|deposit|refund|payout|credit)(?: of| for)?:? $AMOUNT(?: \\w+){0,3}? from $WHO"),
        rule("\\b(?:received|got)\\b(?: a)?(?: \\w+){0,3}?:? $AMOUNT"),
        rule("\\b(?:deposit|refund|payout|claim payment|benefit payment|payroll|paycheck)\\b(?: \\w+){0,4}?:? $AMOUNT"),
        rule("$AMOUNT (?:direct |mobile )?(?:deposit|refund|payout)\\b"),
        rule("$AMOUNT (?:was |has been |is )?(?:deposited|credited|refunded|received)\\b"),
    )
    private val OUT = listOf(
        rule("\\byou(?:'ve| have)? (?:just )?(?:sent|paid|transferred|spent) $AMOUNT(?: (?:to|at|on|with) $WHO)?"),
        rule("\\byou(?:'ve| have)? (?:just )?(?:sent|paid) $SOMEBODY $AMOUNT"),
        rule("\\b(?:payment|purchase|transfer|withdrawal|charge|transaction|debit)(?: of| for)?:? $AMOUNT(?: \\w+){0,2}? (?:to|at|with) $WHO"),
        rule("\\b(?:payment|purchase|transfer|withdrawal|charge|transaction|debit)(?: of| for)?:? $AMOUNT"),
        rule("$AMOUNT (?:was |has been |is )?(?:charged|debited|withdrawn|paid|spent|sent|purchase|payment)(?: (?:to|at|by|with) $WHO)?"),
    )

    private fun words(all: String) = Regex("\\b(?:$all)\\b", RegexOption.IGNORE_CASE)

    private fun rule(text: String) = Regex(text, RegexOption.IGNORE_CASE)

    /** Null if there is no payment in it, or anything that looks like a code. */
    fun find(title: String, text: String): Payment? {
        val all = "$title\n$text".take(LONGEST).replace('\u2019', '\'').replace('\u00A0', ' ')
        if (CODE.containsMatchIn(all) || NOT_REAL.containsMatchIn(all)) return null
        for (words in listOf(text, title, "$title $text")) {
            val said = words.take(LONGEST).replace('\u2019', '\'').replace('\u00A0', ' ')
            for ((rules, way) in listOf(OUT_FIRST to -1, IN to 1, OUT to -1)) {
                val match = rules.firstNotNullOfOrNull { it.find(said) } ?: continue
                val cents = match.groupValues.drop(1).firstNotNullOfOrNull { part -> part.takeIf { it.any(Char::isDigit) && it.any { sign -> sign in "$\u20AC\u00A3" } || it.endsWith("USD", ignoreCase = true) }?.let(Money::read) } ?: continue
                if (cents == 0L) return null
                val who = match.groupValues.drop(1).lastOrNull { it.isNotEmpty() && Money.read(it) == null }?.let(::name)
                return Payment(cents * way, who, Kind.guess(all, cents * way))
            }
        }
        return null
    }

    /** Without account numbers. Null if it is nobody, such as "your account". */
    private fun name(who: String): String? = who.replace(Regex("\\S*\\d{4,}\\S*"), " ").replace(Regex("\\s+"), " ").trim(' ', '.', '-', '#', '*')
        .takeUnless { it.isEmpty() || it.lowercase(Locale.US).split(" ").first() in setOf("your", "you", "my", "a", "an", "account", "checking", "savings", "card") }?.take(60)

    private const val LONGEST = 600
}

/** The apps that have sent something like a payment, and which of them the user trusts with it. Encrypted, because it tells where the money is. */
class PaymentApps(context: Context) {
    private val vault = Vault(context)

    /** By the name of the package. True if the user has ticked it. */
    val all: Flow<Map<String, Boolean>> = vault.values(NAME).map(::read)

    suspend fun set(app: String, isTicked: Boolean) = change { it + (app to isTicked) }

    /** Remembers that there is such an app, and nothing of what it said. */
    suspend fun offer(app: String) = change { if (app in it || it.size >= MOST) it else it + (app to false) }

    private suspend fun change(change: (Map<String, Boolean>) -> Map<String, Boolean>) = vault.update(NAME) { JSONObject(change(read(it)) as Map<*, *>).toString() }

    private fun read(saved: String?): Map<String, Boolean> = try {
        JSONObject(saved ?: "{}").let { json -> json.keys().asSequence().associateWith { json.optBoolean(it) } }
    } catch (_: JSONException) {
        emptyMap()
    }

    private companion object {
        const val NAME = "payment_apps"
        const val MOST = 50
    }
}

/** Listens for payments in the phone's notifications, if the user has switched it on. Of each, only the amount and the name stay. */
object Payments {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** An app posts the same notification again when a detail of it changes. By a number that tells nothing, with the time. */
    private val heard = LinkedHashMap<Int, Long>()
    private const val SAME = 10 * 60_000L

    fun switch(context: Context) = SavedSwitch(context, "hear_payments")

    /** Called for every notification. Returns the work that goes on in the background, or null if there is none. */
    fun hear(context: Context, posted: StatusBarNotification?): Job? {
        if (posted == null || posted.packageName == context.packageName || !switch(context).isOn) return null
        if (posted.isOngoing || posted.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = posted.notification.extras ?: return null
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val payment = PaymentWords.find(extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(), text) ?: return null
        val app = posted.packageName
        val sign = listOf(posted.key, payment).hashCode()
        val day = Day.of(posted.postTime)
        return scope.launch {
            val apps = PaymentApps(context)
            if (apps.all.first()[app] != true) {
                apps.offer(app)
            } else if (isNew(sign, posted.postTime)) {
                Ledger(context).addAnyway(Found(day, payment.what, payment.cents), payment.kind, nameOf(context, app), isChecked = false)
            }
        }
    }

    private fun isNew(sign: Int, time: Long): Boolean = synchronized(heard) {
        heard.values.removeAll { Math.abs(time - it) > SAME }
        heard.put(sign, time) == null
    }

    /** The name of an app as the user knows it. */
    fun nameOf(context: Context, app: String): String = try {
        context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() }
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        "An app that is gone"
    }

    /** For Code Red. */
    fun wipe(context: Context) {
        switch(context).isOn = false
        scope.coroutineContext.cancelChildren() // What is being written down right now would come after the wipe.
        synchronized(heard) { heard.clear() }
    }
}
