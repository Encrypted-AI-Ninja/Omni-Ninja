package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.FakeGoogle.Companion.answer
import com.example.FakeGoogle.Companion.error
import com.example.data.Gemini
import com.example.data.Question
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.BrainReply.Answer
import com.example.data.BrainReply.Problem
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val google = FakeGoogle()
  private val gemini = Gemini(application, google.api)

  @Test
  fun `a question goes out with the saved key in the header and comes back as an answer`() {
    saveKey("AIza-test-key")

    assertEquals(Answer("Gemini reply"), ask("Hello?"))

    val request = google.requests.single()
    assertEquals("AIza-test-key", request.header("x-goog-api-key"))
    assertFalse("the key is in the address, where logs can see it", "AIza-test-key" in request.url.toString())
    assertTrue(request.url.toString(), request.url.encodedPath.endsWith("/gemini-3.8-flash:generateContent"))
    assertTrue(google.sent(), """"contents":[{"role":"user","parts":[{"text":"Hello?"}]}]""" in google.sent())
    assertTrue(google.sent(), """"systemInstruction":{"parts":[{"text":"Be kind."}]}""" in google.sent())
  }

  @Test
  fun `without a key nothing is sent and the reply says where the key goes`() {
    val reply = ask("Hello?")

    assertTrue(reply.toString(), reply is Problem && "Tactical" in reply.message)
    assertEquals(0, google.requests.size)
  }

  @Test
  fun `a long answer that arrives in pieces is put together`() {
    saveKey()
    google.respond = { 200 to answer("First half, ", "second half.") }

    assertEquals(Answer("First half, second half."), ask())
  }

  @Test
  fun `Gemini's private thoughts are not part of the answer`() {
    saveKey()
    google.respond = {
      200 to """{"candidates":[{"content":{"parts":[{"text":"Hmm, let me see.","thought":true},{"text":"Yes."}]}}]}"""
    }

    assertEquals(Answer("Yes."), ask())
  }

  @Test
  fun `a reply without text is a problem and not an empty answer`() {
    saveKey()

    for (body in listOf("{}", """{"promptFeedback":{"blockReason":"SAFETY"}}""", answer(" "), """{"candidates":[{"finishReason":"SAFETY"}]}""")) {
      google.respond = { 200 to body }
      assertTrue(body, ask() is Problem)
    }
  }

  @Test
  fun `each refusal from Google says in plain words what is wrong`() {
    saveKey()
    val refusals =
      mapOf(
        (400 to error(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key.", "API_KEY_INVALID")) to "doesn't work",
        (401 to error(401, "UNAUTHENTICATED")) to "doesn't work",
        (403 to error(403, "PERMISSION_DENIED")) to "doesn't work",
        (402 to error(402, "FAILED_PRECONDITION")) to "credit",
        (429 to error(429, "RESOURCE_EXHAUSTED")) to "limit",
        (503 to error(503, "UNAVAILABLE")) to "overloaded",
        (500 to "not even JSON") to "overloaded",
        (404 to error(404, "NOT_FOUND")) to "update",
        (400 to error(400, "INVALID_ARGUMENT", "Request is too long.")) to "400",
      )

    for ((refusal, words) in refusals) {
      google.respond = { refusal }
      val reply = ask()
      assertTrue("$refusal gives $reply", reply is Problem && words in reply.message)
    }
  }

  @Test
  fun `no internet and garbled replies do not crash`() {
    saveKey()

    google.respond = { throw IOException("no route to host") }
    val offTheGrid = ask()
    assertTrue(offTheGrid.toString(), offTheGrid is Problem && "internet" in offTheGrid.message)

    google.respond = { 200 to "<html>Sign in to the hotel Wi-Fi</html>" }
    assertTrue(ask() is Problem)
    google.respond = { 200 to """{"candidates":"none"}""" }
    assertTrue(ask() is Problem)
  }

  @Test
  fun `cancelling a question also stops the request`() = runBlocking {
    saveKey()
    google.respond = {
      while (!google.calls.single().isCanceled()) Thread.sleep(5)
      throw IOException("Canceled")
    }
    var reply: BrainReply? = null
    val question = launch(Dispatchers.Default) { reply = gemini.ask(Question("Hello?", "Be kind.")) }
    while (google.calls.isEmpty()) delay(5)

    question.cancelAndJoin()

    assertTrue("still waiting for Google", google.calls.single().isCanceled())
    assertNull("reported as a problem", reply)
  }

  /** Android adds spaces and line breaks when text is copied from a web page. */
  @Test
  fun `a key pasted with spaces and line breaks is cleaned up`() {
    saveKey("  AIza-test\n-key \n")

    ask()

    assertEquals("AIza-test-key", google.requests.single().header("x-goog-api-key"))
  }

  @Test
  fun `text that cannot be a key is not saved and never lands in the log`() {
    assertNotNull(runBlocking { BrainKey(application, Brain.Gemini).save("my sécret kéy") })
    assertNotNull(runBlocking { BrainKey(application, Brain.Gemini).save("  \n ") })

    assertTrue(ask() is Problem)
    assertEquals(0, google.requests.size)
    assertFalse(ShadowLog.getLogs().any { "cret" in it.msg || "cret" in it.throwable?.message.orEmpty() })
  }

  @Test
  fun `checking a key asks about the model and sends no text`() {
    saveKey("AIza-test-key")
    google.respond = { 200 to """{"name":"models/gemini-3.8-flash"}""" }

    assertTrue(runBlocking { gemini.checkKey() } is Answer)

    val request = google.requests.single()
    assertEquals("GET", request.method)
    assertTrue(request.url.encodedPath.endsWith("/models/gemini-3.8-flash"))
    assertEquals("AIza-test-key", request.header("x-goog-api-key"))
  }

  @Test
  fun `removing the key takes it off the phone`() {
    saveKey()

    runBlocking { BrainKey(application, Brain.Gemini).remove() }

    assertTrue(ask() is Problem)
    assertEquals(0, google.requests.size)
  }

  private fun saveKey(key: String = "AIza-test-key") =
    assertNull(runBlocking { BrainKey(application, Brain.Gemini).save(key) })

  private fun ask(question: String = "Hello?"): BrainReply = runBlocking { gemini.ask(Question(question, "Be kind.")) }
}
