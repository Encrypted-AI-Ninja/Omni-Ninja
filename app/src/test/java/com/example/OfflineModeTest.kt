package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.ui.CompanionViewModel
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineModeTest {

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val gemini = FakeBrain("Gemini")
  private val sentToGemini get() = gemini.asked.map { it.text }

  /** Without this, the offline tests would also pass if nothing ever reached Gemini. */
  @Test
  fun `online chat, scans and call summaries reach Gemini`() {
    val viewModel = newViewModel()

    viewModel.triggerDocumentScan("Aflac Injury Claim Form.pdf")
    viewModel.toggleCallConsent()
    viewModel.simulatePostCallProcessing()
    viewModel.sendMessage("What is next?")

    waitUntil("all three requests") { sentToGemini.size == 3 }
  }

  @Test
  fun `offline chat is answered without sending the message`() {
    val viewModel = newViewModel().apply { toggleOfflineSlm() }

    viewModel.sendMessage("My diagnosis is private")

    waitUntil("the ninja to answer") {
      viewModel.chatMessages.value.last().sender == "Ninja" && !viewModel.isChatLoading.value
    }
    assertEquals(emptyList<String>(), sentToGemini)
  }

  @Test
  fun `offline document scan sends nothing and leaves nothing to sign`() {
    val viewModel = newViewModel().apply { toggleOfflineSlm() }

    viewModel.triggerDocumentScan("Aflac Injury Claim Form.pdf")
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(emptyList<String>(), sentToGemini)
    assertNull(viewModel.currentDocumentName.value)
    assertEquals(0, viewModel.adminStep.value)
  }

  @Test
  fun `offline call summary sends nothing and keeps the call notes`() {
    val viewModel = newViewModel().apply { toggleOfflineSlm() }
    viewModel.toggleCallConsent()
    viewModel.flagTimestampNote()

    viewModel.simulatePostCallProcessing()
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(emptyList<String>(), sentToGemini)
    assertTrue("call was ended", viewModel.isCallConsentActive.value)
    assertEquals(1, viewModel.callNotes.value.size)
  }

  @Test
  fun `going offline cancels a chat request that is still running`() {
    var cancelled = false
    val viewModel = newViewModel {
      try {
        awaitCancellation()
      } finally {
        cancelled = true
      }
    }
    viewModel.sendMessage("Wait, do not send this")
    waitUntil("the request to start") { sentToGemini.isNotEmpty() }

    viewModel.toggleOfflineSlm()

    waitUntil("the request to be cancelled") { cancelled }
    waitUntil("the spinner to stop") { !viewModel.isChatLoading.value }
    val reply = viewModel.chatMessages.value.last()
    assertEquals("Ninja", reply.sender)
    assertFalse("claims a message that went out was not sent", reply.text.contains("nothing was sent"))
  }

  @Test
  fun `going offline mid-scan closes the document instead of offering it to sign`() {
    val viewModel = newViewModel { awaitCancellation() }
    viewModel.triggerDocumentScan("Aflac Injury Claim Form.pdf")
    waitUntil("the scan to start") { sentToGemini.isNotEmpty() }

    viewModel.toggleOfflineSlm()

    waitUntil("the document to close") { viewModel.currentDocumentName.value == null }
    assertEquals(0, viewModel.adminStep.value)
    assertNull(viewModel.scannedDocSummary.value)
  }

  @Test
  fun `offline mode is still on after the app restarts`() {
    newViewModel().toggleOfflineSlm()

    assertTrue(newViewModel().offlineSlmActive.value)
  }

  private fun newViewModel(respond: suspend () -> String = { "Gemini reply" }): CompanionViewModel {
    gemini.respond = { BrainReply.Answer(respond()) }
    return CompanionViewModel(application, Brains(application, gemini, FakeBrain("Claude")))
  }

  private fun waitUntil(what: String, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!condition()) {
      assertTrue("timed out waiting for $what", System.currentTimeMillis() < deadline)
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(10)
    }
  }
}
