package com.example

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.BrainReply
import com.example.data.BrainReply.Answer
import com.example.data.BrainReply.Problem
import com.example.data.PickedFile
import com.example.data.Question
import com.example.data.SavedSlotFour
import com.example.data.SlotFour
import com.example.data.SlotFourBrain
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SlotFourTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val server = FakeChatServer(chatAnswer("Lumo reply"))
  private val slot = SavedSlotFour(application)
  private val brain = SlotFourBrain(application, server.chat)

  @Test
  fun `Lumo gets a plain question with the token`() {
    assertNull(save("https://lumo-api.proton.me/v1/chat/completions", "lumo-lite", "my-token"))

    assertEquals(Answer("Lumo reply"), ask(Question("Hello?", "Be kind.")))

    val request = server.requests.single()
    assertEquals("https://lumo-api.proton.me/v1/chat/completions", request.url.toString())
    assertEquals("Bearer my-token", request.header("Authorization"))
    val body = JSONObject(server.sent().substringAfterLast("\n"))
    assertEquals("lumo-lite", body["model"])
    assertEquals("Hello?", body.getJSONArray("messages").getJSONObject(1)["content"])
  }

  @Test
  fun `a computer at home needs no token`() {
    assertNull(save("http://192.168.1.10:11434/v1", "gemma4", ""))

    ask(Question("Hello?", "Be kind."))

    assertNull(server.requests.single().header("Authorization"))
  }

  /** Without https, everybody on the way could read the questions. */
  @Test
  fun `only a computer at home may do without https`() {
    for (good in listOf("https://ai.example.com/v1", "http://localhost:8080/v1", "http://10.0.0.5/v1", "http://172.16.3.4/v1", "http://ryzen.local:1234/v1")) {
      assertNull(good, SavedSlotFour.whyNot(good))
    }
    for (bad in listOf("http://ai.example.com/v1", "http://172.32.0.1/v1", "http://192.169.1.1/v1", "http://8.8.8.8", "ftp://192.168.1.1", "nonsense", "https://me:secret@example.com", "http://192.168.1.10.evil.com/v1")) {
      assertNotNull(bad, SavedSlotFour.whyNot(bad))
      assertNotNull(bad, save(bad, "m", ""))
    }
    assertNull(runBlocking { slot.get() })
  }

  @Test
  fun `the check says which models there are`() {
    save("https://ai.example.com/v1", "gemma5", "")
    server.respond = { 200 to """{"data":[{"id":"gemma4:latest"},{"id":"qwen4"}]}""" }
    val wrong = check()
    assertTrue("$wrong", wrong is Problem && "gemma4:latest, qwen4" in wrong.message)

    save("https://ai.example.com/v1", "gemma4", "")
    assertEquals(Answer("Slot 4 answers."), check())
    assertEquals("GET https://ai.example.com/v1/models", server.requests.last().let { "${it.method} ${it.url}" })
  }

  @Test
  fun `a picture goes along, a PDF is refused before it leaves`() {
    save("https://ai.example.com/v1", "gemma4", "")
    val reply = ask(Question("Read it.", "Be kind.", file = file("%PDF-1.7 a letter")))

    assertTrue("$reply", reply is Problem && "PDF" in reply.message)
    assertEquals(0, server.requests.size)
  }

  @Test
  fun `the token is encrypted, and goes when the slot is emptied or the phone takes it`() {
    save("https://ai.example.com/v1", "gemma4", "my-secret-token")
    val files = application.dataDir.walk().filter { it.isFile }
    assertFalse(files.any { "my-secret-token" in it.readText() || "ai.example.com" in it.readText() })

    runBlocking { slot.savePhone() }
    assertEquals(SlotFour.Phone, runBlocking { slot.get() })
    runBlocking { slot.remove() }
    assertNull(runBlocking { slot.get() })
    assertTrue("${ask(Question("Hello?", ""))}", "empty" in (ask(Question("Hello?", "")) as Problem).message)
  }

  private fun file(content: String): PickedFile {
    val uri = Uri.parse("content://files/letter.pdf")
    shadowOf(application.contentResolver).registerInputStreamSupplier(uri) { content.byteInputStream() }
    return (runBlocking { PickedFile.read(application, uri) } as PickedFile.Reading.Done).file
  }

  private fun save(address: String, model: String, key: String) = runBlocking { slot.save(address, model, key) }

  private fun ask(question: Question): BrainReply = runBlocking { brain.ask(question) }

  private fun check(): BrainReply = runBlocking { brain.checkKey() }
}
