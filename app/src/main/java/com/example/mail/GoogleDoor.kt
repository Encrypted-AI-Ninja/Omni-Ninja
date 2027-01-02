package com.example.mail

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Google's own sign-in. It is asked for one right only: to read email. Nobody else's server stands in between. */
interface GoogleDoor {
    sealed interface Answer {
        /** @property key opens the user's email for about an hour. It is never written down. */
        class Open(val key: String) : Answer {
            override fun toString() = "Open"
        }

        /** Google wants to ask the user first. @property window Google's own window for that */
        class Asks(val window: PendingIntent) : Answer

        class Shut(val message: String) : Answer
    }

    /** @param address whose email it is, or empty if nobody knows yet */
    suspend fun knock(address: String): Answer

    /** What came out of Google's window. */
    fun read(result: Intent?): Answer

    /** Makes the phone forget a key that does not work any more. */
    suspend fun forget(key: String)

    /** Tells Google to take the right back. False if that did not work. */
    suspend fun close(address: String): Boolean
}

/** The sign-in that is part of Google Play services on the phone. Nothing of it runs before the user taps CONNECT. */
class PlayDoor(context: Context) : GoogleDoor {
    private val google by lazy { Identity.getAuthorizationClient(context.applicationContext) }

    override suspend fun knock(address: String): GoogleDoor.Answer = try {
        answer(google.authorize(request(address)).await())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) { // It comes with its own kinds of trouble from phone to phone.
        shut(e)
    }

    override fun read(result: Intent?): GoogleDoor.Answer = try {
        if (result == null) GoogleDoor.Answer.Shut(CLOSED) else answer(google.getAuthorizationResultFromIntent(result))
    } catch (e: ApiException) {
        shut(e)
    }

    private fun answer(result: AuthorizationResult): GoogleDoor.Answer {
        val window = result.pendingIntent
        val key = result.accessToken
        return when {
            window != null && result.hasResolution() -> GoogleDoor.Answer.Asks(window)
            key == null || READ !in result.grantedScopes -> GoogleDoor.Answer.Shut(NOT_ALLOWED)
            else -> GoogleDoor.Answer.Open(key)
        }
    }

    override suspend fun forget(key: String) {
        quietly { google.clearToken(ClearTokenRequest.builder().setToken(key).build()).await() }
    }

    override suspend fun close(address: String): Boolean =
        address.isNotEmpty() && quietly { google.revokeAccess(RevokeAccessRequest.builder().setAccount(Account(address, "com.google")).setScopes(listOf(Scope(READ))).build()).await() }

    private suspend fun quietly(work: suspend () -> Unit): Boolean = try {
        work()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        shut(e)
        false
    }

    private fun shut(e: Exception): GoogleDoor.Answer.Shut {
        // Only the number: the words could hold an address.
        Log.w("PlayDoor", "Google's sign-in: ${(e as? ApiException)?.statusCode ?: e.javaClass.simpleName}")
        return GoogleDoor.Answer.Shut(explain(e))
    }

    companion object {
        /** Lets this app look at email. It can't send, delete or change anything with it. */
        const val READ = "https://www.googleapis.com/auth/gmail.readonly"

        internal fun request(address: String): AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(READ))).apply { if (address.isNotEmpty()) setAccount(Account(address, "com.google")) }.build()

        internal const val CLOSED = "Google's window was closed, so nothing has changed. If it closed by itself, the set-up is not finished: compare the name and the fingerprint."
        internal const val NOT_ALLOWED = "Google did not give me the right to read your email. Tap CONNECT again and allow it in Google's window."
        internal const val NOT_SET_UP = "Google does not know this app yet. Go through the set-up, and compare the name and the fingerprint letter by letter. After a change, Google can need from five minutes to a few hours."

        internal fun explain(e: Exception): String {
            val code = (e as? ApiException)?.statusCode
            val words = e.message.orEmpty()
            return when {
                code == CommonStatusCodes.DEVELOPER_ERROR || code == CONSOLE_ERROR || SET_UP.containsMatchIn(words) -> NOT_SET_UP
                code == CommonStatusCodes.CANCELED -> CLOSED
                code == CommonStatusCodes.NETWORK_ERROR || code == CommonStatusCodes.TIMEOUT -> NO_NETWORK
                code == CommonStatusCodes.SIGN_IN_REQUIRED || code == CommonStatusCodes.INVALID_ACCOUNT -> "That Google account is not on this phone, or Google wants you to sign in again. Look in Android's settings, under accounts."
                code in BROKEN -> "Google's sign-in needs Google Play services, and they don't work on this phone right now. Update them in the Play Store. Email screenshots work without them."
                else -> "Google's sign-in did not work${if (code == null) "" else " (number $code)"}. Try again in a while. If it stays like this, go through the set-up once more."
            }
        }

        internal const val NO_NETWORK = "I can't reach Google. Check the internet connection."
        private const val CONSOLE_ERROR = 28444
        private val SET_UP = Regex("UNREGISTERED_ON_API_CONSOLE|developer console|DEVELOPER_ERROR", RegexOption.IGNORE_CASE)

        /** Missing, too old, switched off, damaged or not connected. The names of the first four are not part of the library's public list any more. */
        private val BROKEN = setOf(1, 2, 3, 9, CommonStatusCodes.API_NOT_CONNECTED)
    }
}
