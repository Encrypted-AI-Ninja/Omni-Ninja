package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.BrainReply.Answer
import com.example.data.BrainReply.Problem
import com.example.data.Claude
import com.example.data.ClaudeClient
import com.example.data.Question
import com.example.data.Turn
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClaudeTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val anthropic = FakeAnthropic()
  private val claude = Claude(application, anthropic.api)
  private val body
    get() = JSONObject(anthropic.sent().substringAfterLast("\n"))

  @Test
  fun `a question goes out the way Anthropic wants it and comes back as an answer`() {
    saveKey("sk-ant-test-key")

    assertEquals(Answer("Claude reply"), ask(Question("Hello?", "Be kind.")))

    val request = anthropic.requests.single()
    assertEquals("https://api.anthropic.com/v1/messages", request.url.toString())
    assertEquals("sk-ant-test-key", request.header("x-api-key"))
    assertEquals("2026-10-21", request.header("anthropic-version"))
    assertEquals("claude-opus-5-6", body["model"])
    assertEquals("""[{"role":"user","content":[{"type":"text","text":"Hello?"}]}]""", body["messages"].toString())
    assertEquals("Be kind.", body.getJSONArray("system").getJSONObject(0)["text"])
    assertEquals("medium", body.getJSONObject("output_config")["effort"])
    for (refused in listOf("temperature", "top_p", "top_k", "thinking")) assertFalse(refused, body.has(refused))
  }

  /** If Claude's own filter stops a harmless question, Anthropic asks another Claude model. */
  @Test
  fun `a question that Claude declines may go to another Claude`() {
    saveKey()

    ask()

    assertEquals("default", body["fallbacks"])
    assertEquals("server-side-fallback-2026-07-01", anthropic.requests.single().header("anthropic-beta"))
  }

  @Test
  fun `small work on a text gets less thinking`() {
    saveKey()

    ask(Question("teh", "Fix it.", isQuick = true))

    assertEquals("low", body.getJSONObject("output_config")["effort"])
  }

  /** What never changes comes first and is kept on Anthropic's side for five minutes. That makes the next question cheaper. */
  @Test
  fun `the conversation and what is true right now go along`() {
    saveKey()
    val history = listOf(Turn(true, "My name is Doysh."), Turn(false, "Hi Doysh."))

    ask(Question("Who am I?", "Be kind.", context = "It is raining.", history = history))

    assertEquals(
      listOf("user: My name is Doysh.", "assistant: Hi Doysh.", "user: Who am I?"),
      body.getJSONArray("messages").let { messages ->
        List(messages.length()) { i ->
          messages.getJSONObject(i).let { "${it["role"]}: ${it.getJSONArray("content").getJSONObject(0)["text"]}" }
        }
      },
    )
    val system = body.getJSONArray("system")
    assertEquals("ephemeral", system.getJSONObject(0).getJSONObject("cache_control")["type"])
    assertEquals("It is raining.", system.getJSONObject(1)["text"])
    assertFalse(system.getJSONObject(1).has("cache_control"))
  }

  @Test
  fun `without a key nothing is sent and the reply says where the key goes`() {
    val reply = ask()

    assertTrue(reply.toString(), reply is Problem && "Tactical" in reply.message)
    assertEquals(0, anthropic.requests.size)
  }

  @Test
  fun `an answer that was declined, cut off or is empty is a problem`() {
    saveKey()
    val troubles =
      mapOf(
        claudeAnswer("", "refusal") to "declined",
        claudeAnswer("Half an ans", "max_tokens") to "too long",
        claudeAnswer(" ") to "no answer",
        "{}" to "no answer",
        """{"content":"none"}""" to "no answer",
        "<html>Sign in to the hotel Wi-Fi</html>" to "can't reach",
      )

    for ((answer, words) in troubles) {
      anthropic.respond = { 200 to answer }
      val reply = ask()
      assertTrue("$answer gives $reply", reply is Problem && words in reply.message)
    }
  }

  @Test
  fun `each refusal from Anthropic says in plain words what is wrong`() {
    saveKey()
    val refusals =
      mapOf(
        (401 to claudeError("authentication_error")) to "doesn't work",
        (402 to claudeError("billing_error")) to "credit",
        (403 to claudeError("permission_error")) to "may not use",
        (404 to claudeError("not_found_error")) to "may not use",
        (413 to claudeError("request_too_large")) to "too long",
        (429 to claudeError("rate_limit_error")) to "Try again in a while",
        (429 to claudeError("rate_limit_error", "enforced_spend_limit_reached")) to "spending limit",
        (500 to claudeError("api_error")) to "overloaded",
        (529 to "not even JSON") to "overloaded",
        (400 to claudeError("invalid_request_error")) to "400",
      )

    for ((refusal, words) in refusals) {
      anthropic.respond = { refusal }
      val reply = ask()
      assertTrue("$refusal gives $reply", reply is Problem && words in reply.message)
    }
  }

  @Test
  fun `no internet does not crash`() {
    saveKey()
    anthropic.respond = { throw IOException("no route to host") }

    val reply = ask()

    assertTrue(reply.toString(), reply is Problem && "internet" in reply.message)
  }

  /** Claude thinks before it writes, and a phone forgets a connection on which nothing happens. */
  @Test
  fun `Claude gets minutes to answer, and the connection is kept alive`() {
    assertTrue(ClaudeClient.http.readTimeoutMillis >= 300_000)
    assertTrue(ClaudeClient.http.pingIntervalMillis in 1_000..30_000)
  }

  @Test
  fun `checking a key asks about the model and sends no text`() {
    saveKey("sk-ant-test-key")
    anthropic.respond = { 200 to """{"type":"model","id":"claude-opus-5-6"}""" }

    assertTrue(runBlocking { claude.checkKey() } is Answer)

    val request = anthropic.requests.single()
    assertEquals("GET https://api.anthropic.com/v1/models/claude-opus-5-6", "${request.method} ${request.url}")
    assertEquals("sk-ant-test-key", request.header("x-api-key"))
  }

  @Test
  fun `a key in the wrong box is not saved`() {
    val forClaude = runBlocking { BrainKey(application, Brain.Claude).save("AIza-test-key") }
    val forGemini = runBlocking { BrainKey(application, Brain.Gemini).save("sk-ant-test-key") }

    assertTrue(forClaude, "belongs in the box for Cypher" in forClaude!!)
    assertTrue(forGemini, "Claude" in forGemini!!)
    assertNull(runBlocking { BrainKey(application, Brain.Claude).get() ?: BrainKey(application, Brain.Gemini).get() })
  }

  @Test
  fun `something that is no key at all says what one looks like`() {
    val problem = runBlocking { BrainKey(application, Brain.Claude).save("hello") }
    assertTrue(problem, "sk-ant-" in problem!!)
  }

  private fun saveKey(key: String = "sk-ant-test-key") =
    assertNull(runBlocking { BrainKey(application, Brain.Claude).save(key) })

  private fun ask(question: Question = Question("Hello?", "Be kind.")): BrainReply = runBlocking { claude.ask(question) }
}
