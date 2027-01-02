package com.example.mail

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.CloudStop
import com.example.data.Pathways
import com.example.data.RetrofitClient
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/**
 * Looks into the user's Gmail, straight from this phone to Google, and only while the way to the cloud is open. It can only look: with the
 * one right that it has, nothing can be sent, deleted or marked as read.
 */
class Gmail(context: Context, private val door: GoogleDoor = PlayDoor(context), private val http: OkHttpClient = RetrofitClient.http) {
    /** What came back. */
    sealed interface Got<out T> {
        class Here<T>(val it: T) : Got<T>

        /** @property isSignedOut true if the user has to tap CONNECT again */
        class Problem(val message: String, val isSignedOut: Boolean = false) : Got<Nothing>
    }

    /** Some of the emails. @property next where the next ones start, or null if there are no more. @property missing how many did not come through */
    class Page(val mails: List<Mail>, val next: String?, val missing: Int)

    private val pathways = Pathways(context)
    private val one = Mutex()

    /** Opens the email for about an hour. It is only kept here, and gone when the app is. */
    @Volatile
    private var key: String? = null

    /** Whose email it is. Empty while nobody knows. */
    @Volatile
    var address = ""

    val isOpen get() = key != null

    /** Here is null if the door is open, or Google's own window if the user has to be asked first. */
    suspend fun connect(): Got<PendingIntent?> = inCloud { read(door.knock(address)) }

    /** What came out of Google's window. */
    fun finish(result: Intent?): Got<PendingIntent?> = read(door.read(result))

    private fun read(answer: GoogleDoor.Answer): Got<PendingIntent?> = when (answer) {
        is GoogleDoor.Answer.Open -> Got.Here(null).also { key = answer.key }
        is GoogleDoor.Answer.Asks -> Got.Here(answer.window)
        is GoogleDoor.Answer.Shut -> Got.Problem(answer.message, isSignedOut = true)
    }

    /** Forgets everything here, and tells Google to take the right back. False if Google could not be told. */
    suspend fun disconnect(): Boolean {
        val old = key
        val whose = address
        forget()
        return pathways.whileCloudIsOpen {
            if (old != null) door.forget(old)
            door.close(whose)
        } ?: false
    }

    fun forget() {
        key = null
        address = ""
    }

    suspend fun whose(): Got<String> = when (val got = get(HOME.newBuilder().addPathSegment("profile").build())) {
        is Got.Problem -> got
        is Got.Here -> Got.Here(try { JSONObject(got.it).optString("emailAddress") } catch (_: JSONException) { "" })
    }

    suspend fun unread(from: String? = null) = list(UNREAD, from)

    /** Understands the same words as the search field in Gmail. */
    suspend fun search(words: String, from: String? = null) = list(words, from)

    private suspend fun list(words: String, from: String?): Got<Page> {
        val address = HOME.newBuilder().addPathSegment("messages").addQueryParameter("maxResults", "$A_PAGE").addQueryParameter("q", words)
        if (from != null) address.addQueryParameter("pageToken", from)
        val answer = when (val got = get(address.build())) {
            is Got.Problem -> return got
            is Got.Here -> got.it
        }
        val (ids, next) = try {
            val page = JSONObject(answer)
            val all = page.optJSONArray("messages")
            List(all?.length() ?: 0) { all!!.getJSONObject(it).getString("id") } to page.optString("nextPageToken").ifEmpty { null }
        } catch (_: JSONException) {
            return Got.Problem(NONSENSE)
        }
        val few = Semaphore(AT_ONCE)
        val heads = coroutineScope { ids.map { id -> async { few.withPermit { head(id) } } }.awaitAll() }
        val mails = heads.mapNotNull { (it as? Got.Here)?.it }
        val problem = heads.firstNotNullOfOrNull { it as? Got.Problem }
        return if (mails.isEmpty() && problem != null) problem else Got.Here(Page(mails, next, heads.size - mails.size))
    }

    private suspend fun head(id: String): Got<Mail> {
        val address = message(id).addQueryParameter("format", "metadata").addQueryParameter("metadataHeaders", "From").addQueryParameter("metadataHeaders", "Subject")
        return when (val got = get(address.build())) {
            is Got.Problem -> got
            is Got.Here -> Mail.ofGmail(got.it)?.let { Got.Here(it) } ?: Got.Problem(NONSENSE)
        }
    }

    suspend fun open(id: String): Got<Letter> = when (val got = get(message(id).addQueryParameter("format", "full").build())) {
        is Got.Problem -> got
        is Got.Here -> Letter.ofGmail(got.it)?.let { Got.Here(it) } ?: Got.Problem(NONSENSE)
    }

    private fun message(id: String) = HOME.newBuilder().addPathSegment("messages").addPathSegment(id)

    private suspend fun get(address: HttpUrl): Got<String> = inCloud {
        repeat(2) { round ->
            val key = when (val answer = key()) {
                is GoogleDoor.Answer.Open -> answer.key
                is GoogleDoor.Answer.Asks -> return@inCloud Got.Problem(ASKS_AGAIN, isSignedOut = true)
                is GoogleDoor.Answer.Shut -> return@inCloud Got.Problem(answer.message, isSignedOut = true)
            }
            val (code, body) = send(Request.Builder().url(address).header("Authorization", "Bearer $key").build())
            when {
                code == 401 -> {
                    door.forget(key)
                    one.withLock { if (this.key == key) this.key = null }
                    // An hour is over. The phone can fetch a new key by itself as long as Google lets it.
                    if (round == 1) return@inCloud Got.Problem(ASKS_AGAIN, isSignedOut = true)
                }
                code in 200..299 -> return@inCloud if (body == null) Got.Problem(TOO_BIG) else Got.Here(body)
                else -> {
                    if (code != 0) Log.w("Gmail", "Gmail answered with error $code")
                    return@inCloud Got.Problem(explain(code, body.orEmpty()))
                }
            }
        }
        Got.Problem(ASKS_AGAIN, isSignedOut = true)
    }

    private suspend fun key(): GoogleDoor.Answer = one.withLock {
        key?.let { GoogleDoor.Answer.Open(it) } ?: door.knock(address).also { if (it is GoogleDoor.Answer.Open) key = it.key }
    }

    private suspend fun <T> inCloud(work: suspend () -> Got<T>): Got<T> {
        pathways.cloudStop?.let { return Got.Problem("${it.reason}, so nothing was fetched. You can change that in the Tactical tab.") }
        return pathways.whileCloudIsOpen(work) ?: Got.Problem("${(pathways.cloudStop ?: CloudStop.SwitchedOff).reason}, so I stopped.")
    }

    /** The number 0 means that nothing came back. No words with a good number means that there were far too many. */
    private suspend fun send(request: Request): Pair<Int, String?> = suspendCancellableCoroutine { done ->
        val call = http.newCall(request)
        done.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.w("Gmail", "No answer from Gmail: ${e.javaClass.simpleName}")
                if (done.isActive) done.resume(0 to null)
            }

            override fun onResponse(call: Call, response: Response) {
                val answer = try {
                    response.use { it.code to it.body?.source()?.run { if (request(MOST)) null else readUtf8() } }
                } catch (_: IOException) {
                    0 to null
                }
                if (done.isActive) done.resume(answer)
            }
        })
    }

    companion object {
        private val HOME = "https://gmail.googleapis.com/gmail/v1/users/me".toHttpUrl()
        private const val UNREAD = "is:unread in:inbox"
        internal const val A_PAGE = 20

        /** Google refuses phones that ask for too many things at the same time. */
        private const val AT_ONCE = 5

        /** In bytes. Attachments don't count: they are not fetched. */
        private const val MOST = 12L * 1024 * 1024

        internal const val ASKS_AGAIN = "Google wants your OK again before I can look into your email. Tap CONNECT. If that happens every week, your Google project is in testing mode: see the set-up."
        internal const val TOO_BIG = "That email is too big for me. Open it in Gmail, take a screenshot, and hand me that."
        private const val NONSENSE = "Gmail answered with something that I don't understand. Try again in a minute."

        internal fun explain(code: Int, answer: String): String {
            val reasons = reasons(answer)
            fun says(vararg words: String) = words.any { it in reasons }
            return when {
                code == 0 -> PlayDoor.NO_NETWORK
                says("accessNotConfigured", "SERVICE_DISABLED") -> "Gmail is still switched off in your Google project. Do the step SWITCH GMAIL ON in the set-up, wait five minutes, and try again. If you don't see the set-up, tap DISCONNECT first."
                says("insufficientPermissions", "ACCESS_TOKEN_SCOPE_INSUFFICIENT") -> PlayDoor.NOT_ALLOWED
                says("domainPolicy") -> "Your work or school does not let apps look into this account. Only the people who run it can change that."
                says("dailyLimitExceeded", "quotaExceeded") -> "Your Google project has used up what Google gives it for free today. Try again tomorrow."
                code == 429 || says("rateLimitExceeded", "userRateLimitExceeded", "RATE_LIMIT_EXCEEDED") -> "That was too much at once for Gmail. Try again in a minute."
                code == 403 -> "Google does not allow this app to look into your email. Tap DISCONNECT if you are connected, and go through the set-up once more."
                code == 404 -> "That email is gone. Maybe it was deleted in the meantime."
                code in 500..599 -> "Gmail has trouble right now. Try again in a minute."
                else -> "Gmail refused this (error $code)."
            }
        }

        /** Google says the same thing in several places, depending on which of its machines answers. */
        private fun reasons(answer: String): Set<String> = try {
            val error = JSONObject(answer).getJSONObject("error")
            listOf("errors", "details").mapNotNull(error::optJSONArray).flatMap { all -> (0 until all.length()).mapNotNull { all.optJSONObject(it)?.optString("reason") } }.toSet()
        } catch (_: JSONException) {
            emptySet()
        }
    }
}
