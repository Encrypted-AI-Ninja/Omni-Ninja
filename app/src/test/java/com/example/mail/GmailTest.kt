package com.example.mail

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.FakeCloud
import com.example.PhoneKeyStore
import com.example.data.Pathways
import com.example.data.RetrofitClient
import com.example.data.SavedSwitch
import com.example.data.Vault
import com.example.onPhone
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import java.io.IOException
import java.security.Security
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** Gmail without its servers: a mailbox with as many emails as the test wants. */
internal class FakeGmail(var count: Int = 3) : FakeCloud("{}") {
  val http = RetrofitClient.http.faked()
  var trouble: (Request) -> Pair<Int, String>? = { null }

  init {
    respond = { request -> trouble(request) ?: (200 to answer(request)) }
  }

  private fun answer(request: Request): String {
    val path = request.url.pathSegments.drop(4)
    if (path == listOf("profile")) return """{"emailAddress":"sam@mail.example","messagesTotal":$count}"""
    if (path.size == 2) return gmail(part("text/plain", "Words of email ${path[1]}"), id = path[1], subject = "Email ${path[1]}")
    val first = request.url.queryParameter("pageToken")?.toInt() ?: 1
    val ids = (first..count).take(request.url.queryParameter("maxResults")!!.toInt())
    val next = if (ids.isNotEmpty() && ids.last() < count) ""","nextPageToken":"${ids.last() + 1}"""" else ""
    return if (ids.isEmpty()) """{"resultSizeEstimate":0}""" else """{"messages":[${ids.joinToString { """{"id":"$it","threadId":"$it"}""" }}]$next}"""
  }

  val asked get() = requests.map { it.url.pathSegments.last() + "?" + it.url.query.orEmpty() }
}

/** Google's sign-in without Google. */
internal class FakeDoor : GoogleDoor {
  var keys = ArrayDeque(listOf("key-1", "key-2", "key-3"))
  var answer: () -> GoogleDoor.Answer = { GoogleDoor.Answer.Open(keys.removeFirst()) }
  var closes = true
  val log = mutableListOf<String>()

  override suspend fun knock(address: String): GoogleDoor.Answer {
    log += "knock $address".trim()
    return answer()
  }

  override fun read(result: Intent?): GoogleDoor.Answer = if (result == null) GoogleDoor.Answer.Shut(PlayDoor.CLOSED) else GoogleDoor.Answer.Open("key-1")

  override suspend fun forget(key: String) {
    log += "forget $key"
  }

  override suspend fun close(address: String): Boolean {
    log += "close $address"
    return closes
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GmailTest {
  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val google = FakeGmail()
  private val door = FakeDoor()
  private val window = PendingIntent.getActivity(context, 0, Intent("google"), PendingIntent.FLAG_IMMUTABLE)

  @Test
  fun `nothing happens before the user connects`() {
    withMailbox { box ->
      assertNull(box.address)
      assertNull(box.mails)
    }
    assertEquals(0, google.requests.size)
    assertEquals(emptyList<String>(), door.log)
  }

  @Test
  fun `after connecting the unread emails are there`() = withMailbox { box ->
    box.connect()
    settle(box)

    assertEquals("sam@mail.example", box.address)
    assertEquals(listOf("Email 1", "Email 2", "Email 3"), box.mails!!.map { it.subject })
    assertTrue(box.mails!!.all { it.isUnread })
    assertEquals("It's open", box.mails!!.first().preview)
    assertTrue(google.requests.all { it.url.host == "gmail.googleapis.com" && it.method == "GET" && it.header("Authorization") == "Bearer key-1" })
    assertEquals("is:unread in:inbox", google.requests.first { it.url.pathSegments.last() == "messages" }.url.queryParameter("q"))
  }

  @Test
  fun `Google's own window asks the user first`() = withMailbox { box ->
    door.answer = { GoogleDoor.Answer.Asks(window) }
    box.connect()
    settle(box)
    assertEquals(window, box.window)
    assertNull(box.address)

    box.windowIsOpen()
    box.finish(null)
    settle(box)
    assertEquals(PlayDoor.CLOSED, box.problem)
    assertNull(box.address)

    box.finish(Intent())
    settle(box)
    assertEquals("sam@mail.example", box.address)
    assertNull(box.window)
  }

  /** The most likely slip in the set-up. */
  @Test
  fun `while Gmail is switched off at Google nobody is connected, and the next try works`() = withMailbox { box ->
    google.trouble = { 403 to """{"error":{"code":403,"errors":[{"reason":"accessNotConfigured"}]}}""" }
    box.connect()
    settle(box)
    assertTrue(box.problem!!, "still switched off" in box.problem!!)
    assertNull("the set-up is gone", box.address)
    assertNull(runBlocking { Vault(context).read(Mailbox.NAME) })

    google.trouble = { null }
    box.connect()
    settle(box)
    assertEquals("sam@mail.example", box.address)
  }

  @Test
  fun `twenty come at a time, and the rest on demand`() {
    google.count = 45
    withMailbox { box ->
      box.connect()
      settle(box)
      assertEquals(20, box.mails!!.size)
      assertTrue(box.hasMore)

      box.more()
      settle(box)
      assertEquals(40, box.mails!!.size)

      box.more()
      settle(box)
      assertEquals((1..45).map { "$it" }, box.mails!!.map { it.id })
      assertFalse(box.hasMore)
    }
  }

  @Test
  fun `a search asks for the user's words, also for the next page`() {
    google.count = 30
    withMailbox { box ->
      box.search("  from the insurance & co ")
      settle(box)
      box.more()
      settle(box)

      assertEquals(30, box.mails!!.size)
      assertEquals(List(2) { "from the insurance & co" }, google.requests.filter { it.url.pathSegments.last() == "messages" }.map { it.url.queryParameter("q") })
    }
  }

  @Test
  fun `an empty mailbox is no problem`() {
    google.count = 0
    withMailbox { box ->
      box.connect()
      settle(box)
      assertEquals(emptyList<Mail>(), box.mails)
      assertNull(box.problem)
    }
  }

  @Test
  fun `one email is opened with its words`() = withMailbox { box ->
    box.connect()
    settle(box)
    var letter: Letter? = null
    box.open(box.mails!![1]) { letter = it }
    settle(box)

    assertEquals("Words of email 2", letter!!.text)
    assertEquals("2?format=full", google.asked.last())
  }

  // --- Keys ---

  @Test
  fun `a key that has run out is replaced without a word`() = withMailbox { box ->
    box.connect()
    settle(box)
    google.trouble = { if (it.header("Authorization") == "Bearer key-1") 401 to "{}" else null }

    box.unread()
    settle(box)

    assertEquals(3, box.mails!!.size)
    assertNull(box.problem)
    assertTrue(door.log.toString(), "forget key-1" in door.log)
    assertEquals("knock sam@mail.example", door.log.last())
  }

  /** In testing mode Google ends the right after seven days. */
  @Test
  fun `when Google wants to ask again, the user hears why`() = withMailbox { box ->
    box.connect()
    settle(box)
    google.trouble = { 401 to "{}" }
    door.answer = { GoogleDoor.Answer.Asks(window) }

    box.unread()
    settle(box)

    assertTrue(box.isSignedOut)
    assertTrue(box.problem!!, "Tap CONNECT" in box.problem!! && "every week" in box.problem!!)
    assertNull("no window jumps up by itself", box.window)
  }

  @Test
  fun `the key is never written down or logged`() {
    google.trouble = { if (it.url.pathSegments.last() == "messages") 500 to "" else null }
    withMailbox { box ->
      box.connect()
      settle(box)
      assertNotNull(box.problem)
    }

    assertEquals("sam@mail.example", runBlocking { Vault(context).read("gmail_address") })
    val files = context.dataDir.walkTopDown().filter { it.isFile }.toList()
    assertFalse(files.any { "key-1" in it.readText(Charsets.ISO_8859_1) || "sam@mail" in it.readText(Charsets.ISO_8859_1) })
    assertFalse(ShadowLog.getLogs().any { "key-1" in it.msg.orEmpty() || "sam@mail" in it.msg.orEmpty() })
    assertFalse("key-1" in GoogleDoor.Answer.Open("key-1").toString())
  }

  @Test
  fun `the next start knows that Gmail is connected, and asks for a new key`() {
    withMailbox { box ->
      box.connect()
      settle(box)
    }
    door.log.clear()

    withMailbox { box ->
      assertEquals("sam@mail.example", box.address)
      assertEquals(emptyList<String>(), door.log)
      box.unread()
      settle(box)
      assertEquals(3, box.mails!!.size)
      assertEquals(listOf("knock sam@mail.example"), door.log)
    }
  }

  @Test
  fun `disconnecting forgets everything and tells Google`() = withMailbox { box ->
    box.connect()
    settle(box)

    box.disconnect()
    settle(box)

    assertEquals(listOf("forget key-1", "close sam@mail.example"), door.log.takeLast(2))
    assertNull(box.address)
    assertNull(box.mails)
    assertEquals(Mailbox.GONE, box.news)
    assertNull(runBlocking { Vault(context).read("gmail_address") })
  }

  @Test
  fun `disconnecting works offline too, and says what is left to do`() = withMailbox { box ->
    box.connect()
    settle(box)
    SavedSwitch.offlineMode(context).isOn = true

    box.disconnect()
    settle(box)

    assertFalse(door.log.any { it.startsWith("close") })
    assertNull(box.address)
    assertTrue("myaccount.google.com/connections" in box.problem!!)
  }

  /** Code Red erases the vault. What is on the screen has to go as well. */
  @Test
  fun `an erased vault closes the mailbox`() = withMailbox { box ->
    box.connect()
    settle(box)

    Vault(context).eraseAll()
    waitUntil { box.address == null }

    assertNull(box.mails)
  }

  @Test
  fun `with a broken key store it works until the app is closed`() {
    Security.removeProvider("AndroidKeyStore")
    withMailbox { box ->
      box.connect()
      settle(box)
      assertEquals(3, box.mails!!.size)
      assertEquals("sam@mail.example", box.address)
      assertTrue(box.news.orEmpty(), "could not save" in box.news.orEmpty())
    }
  }

  // --- Switches ---

  @Test
  fun `offline mode, the shield and the switch of the cloud all stop it`() {
    for ((switch, reason) in listOf(SavedSwitch.offlineMode(context) to "Offline mode is on", SavedSwitch.incognito(context) to "incognito shield is up")) {
      switch.isOn = true
      withMailbox { box ->
        box.connect()
        settle(box)
        assertTrue(box.problem!!, reason in box.problem!! && "nothing was fetched" in box.problem!!)
        box.search("bill")
        settle(box)
        assertTrue(reason in box.problem!!)
      }
      switch.isOn = false
    }
    Pathways(context).cloud.isOn = false
    withMailbox { box ->
      box.unread()
      settle(box)
      assertTrue("cloud pathway is off" in box.problem!!)
    }
    assertEquals(0, google.requests.size)
    assertEquals(emptyList<String>(), door.log)
  }

  @Test
  fun `going offline stops what is running`() = withMailbox { box ->
    door.answer = { GoogleDoor.Answer.Open("key-1") }
    google.trouble = {
      SavedSwitch.offlineMode(context).isOn = true
      Thread.sleep(200)
      null
    }
    box.unread()
    settle(box)

    assertTrue(box.problem!!, "Offline mode is on" in box.problem!!)
    assertNull(box.mails)
  }

  // --- Trouble in plain words ---

  @Test
  fun `every trouble of Gmail is explained`() {
    fun error(code: Int, reason: String) = """{"error":{"code":$code,"errors":[{"domain":"global","reason":"$reason"}],"message":"m"}}"""
    fun detail(reason: String) = """{"error":{"code":403,"status":"PERMISSION_DENIED","details":[{"reason":"$reason"}]}}"""

    for ((answer, words) in
      listOf(
        (403 to error(403, "accessNotConfigured")) to "still switched off",
        (403 to detail("SERVICE_DISABLED")) to "still switched off",
        (403 to error(403, "insufficientPermissions")) to "right to read",
        (403 to detail("ACCESS_TOKEN_SCOPE_INSUFFICIENT")) to "right to read",
        (403 to error(403, "domainPolicy")) to "work or school",
        (403 to error(403, "dailyLimitExceeded")) to "tomorrow",
        (403 to error(403, "userRateLimitExceeded")) to "in a minute",
        (429 to "") to "in a minute",
        (403 to "<html>") to "does not allow",
        (404 to error(404, "notFound")) to "gone",
        (503 to "") to "trouble right now",
        (400 to error(400, "badRequest")) to "error 400",
        (0 to "") to "internet connection",
      )) {
      val said = Gmail.explain(answer.first, answer.second)
      assertTrue("$answer: $said", words in said)
      assertFalse(said, "_" in said)
    }
  }

  @Test
  fun `no network and nonsense do not break anything`() = withMailbox { box ->
    google.trouble = { throw IOException("gone") }
    box.unread()
    settle(box)
    assertEquals(PlayDoor.NO_NETWORK, box.problem)

    google.trouble = { 200 to "<html>" }
    box.unread()
    settle(box)
    assertTrue(box.problem!!, "don't understand" in box.problem!!)
  }

  @Test
  fun `emails that don't come through are counted`() = withMailbox { box ->
    google.trouble = { if (it.url.pathSegments.last() == "2") 404 to "" else null }
    box.unread()
    settle(box)

    assertEquals(listOf("1", "3"), box.mails!!.map { it.id })
    assertEquals("One email did not come through.", box.problem)
  }

  @Test
  fun `every trouble of Google's sign-in is explained`() {
    fun trouble(code: Int, words: String? = null) = PlayDoor.explain(ApiException(Status(code, words)))

    assertEquals(PlayDoor.NOT_SET_UP, trouble(10))
    assertEquals(PlayDoor.NOT_SET_UP, trouble(8, "UNREGISTERED_ON_API_CONSOLE"))
    assertEquals(PlayDoor.NOT_SET_UP, trouble(28444, "Developer console is not set up correctly."))
    assertEquals(PlayDoor.CLOSED, trouble(16))
    assertEquals(PlayDoor.NO_NETWORK, trouble(7))
    assertTrue("Play services" in trouble(1))
    assertTrue("account" in trouble(5))
    assertTrue("number 13" in trouble(13))
    assertTrue("did not work." in PlayDoor.explain(IllegalStateException("secret")))
  }

  @Test
  fun `the sign-in asks for reading and nothing else`() {
    assertEquals(listOf("https://www.googleapis.com/auth/gmail.readonly"), PlayDoor.request("").requestedScopes.map { it.scopeUri })
    assertNull(PlayDoor.request("").account)
    assertFalse(PlayDoor.request("").isOfflineAccessRequested)
    assertEquals("sam@mail.example", PlayDoor.request("sam@mail.example").account!!.name)
  }

  /** The real sign-in, on a phone without Google Play services. */
  @Test
  fun `without Google on the phone the real sign-in says so`() {
    val answer = onPhone { PlayDoor(context).knock("") }

    assertTrue((answer as GoogleDoor.Answer.Shut).message, "Google Play services" in answer.message)
  }

  // --- Tools ---

  private fun withMailbox(test: suspend CoroutineScope.(Mailbox) -> Unit) = onPhone {
    // It watches the vault for as long as it lives.
    val life = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    try {
      val box = Mailbox(context, life, Gmail(context, door, google.http))
      waitUntil { box.isKnown }
      test(box)
    } finally {
      life.cancel()
    }
  }

  private suspend fun settle(box: Mailbox) = waitUntil { !box.isBusy }

  private suspend fun waitUntil(isTrue: () -> Boolean) {
    val end = System.nanoTime() + 8_000_000_000
    while (!isTrue()) {
      check(System.nanoTime() < end) { "This never comes." }
      delay(10)
    }
  }
}
