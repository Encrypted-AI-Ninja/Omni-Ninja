package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.BrainReply.Answer
import com.example.data.BrainReply.Problem
import com.example.data.Question
import com.example.data.Turn
import com.example.data.Vector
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
class VectorTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val openAi = FakeChatServer()
  private val vector = Vector(application, openAi.chat)
  private val body
    get() = JSONObject(openAi.sent().substringAfterLast("\n"))

  @Test
  fun `a question goes out the way OpenAI wants it and comes back as an answer`() {
    saveKey()

    val question = Question("Who am I?", "Be kind.", "It is raining.", listOf(Turn(true, "I am Doysh."), Turn(false, "Hi Doysh.")))
    assertEquals(Answer("Vector reply"), ask(question))

    val request = openAi.requests.single()
    assertEquals("https://api.openai.com/v1/chat/completions", request.url.toString())
    assertEquals("Bearer sk-proj-test-key", request.header("Authorization"))
    assertEquals("gpt-6.2-sol", body["model"])
    assertEquals("medium", body["reasoning_effort"])
    assertEquals(false, body["store"])
    assertEquals(
      """[{"role":"system","content":"Be kind.\n\nIt is raining."},{"role":"user","content":"I am Doysh."},{"role":"assistant","content":"Hi Doysh."},{"role":"user","content":"Who am I?"}]""",
      body["messages"].toString(),
    )
    for (refused in listOf("temperature", "max_tokens")) assertFalse(refused, body.has(refused))
  }

  @Test
  fun `small work on a text gets less thinking`() {
    saveKey()
    ask(Question("teh", "Fix it.", isQuick = true))

    assertEquals("low", body["reasoning_effort"])
  }

  @Test
  fun `a key is checked without a question`() {
    saveKey()
    openAi.respond = { 200 to "{}" }

    assertEquals(Answer("The key works."), runBlocking { vector.checkKey() })

    assertEquals("GET https://api.openai.com/v1/models/gpt-6.2-sol", openAi.requests.single().let { "${it.method} ${it.url}" })
  }

  @Test
  fun `without a key nothing is sent and the reply says where the key goes`() {
    val reply = ask()

    assertTrue("$reply", reply is Problem && "Tactical" in reply.message)
    assertEquals(0, openAi.requests.size)
  }

  @Test
  fun `every kind of trouble is put into plain words`() {
    saveKey()
    val troubles =
      mapOf(
        (401 to "{}") to "doesn't work",
        (404 to "{}") to "may not use the model",
        (429 to """{"error":{"code":"insufficient_quota"}}""") to "no credit",
        (429 to """{"error":{"code":"rate_limit_exceeded"}}""") to "Too many questions",
        (503 to "") to "overloaded",
        (200 to chatAnswer("Half an ans", "length")) to "too long",
        (200 to chatAnswer("", "content_filter")) to "declined",
        (200 to chatAnswer("", refusal = "\"I can't.\"")) to "declined",
        (200 to chatAnswer(" ")) to "no answer",
        (200 to "{}") to "no answer",
        (200 to "<html>Sign in to the hotel Wi-Fi</html>") to "no answer",
      )
    for ((answer, words) in troubles) {
      openAi.respond = { answer }
      val reply = ask()
      assertTrue("$answer: $reply", reply is Problem && words in reply.message)
    }
    openAi.respond = { throw IOException("no network") }
    assertTrue("${ask()}", "can't reach" in (ask() as Problem).message)
  }

  @Test
  fun `a key in the wrong box says where it belongs`() {
    val wrong = runBlocking { BrainKey(application, Brain.Claude).save("sk-proj-abc") }
    assertTrue("$wrong", "belongs in the box for Vector" in wrong!!)
    val other = runBlocking { BrainKey(application, Brain.OpenAi).save("AIza-abc") }
    assertTrue("$other", "belongs in the box for Cypher" in other!!)
    val none = runBlocking { BrainKey(application, Brain.OpenAi).save("hello") }
    assertTrue("$none", "can't be a key for Vector" in none!!)
  }

  private fun saveKey() = assertNull(runBlocking { BrainKey(application, Brain.OpenAi).save("sk-proj-test-key") })

  private fun ask(question: Question = Question("Hello?", "Be kind.")): BrainReply = runBlocking { vector.ask(question) }
}
