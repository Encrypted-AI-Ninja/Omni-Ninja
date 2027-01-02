package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.Blackout
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.Pathways
import com.example.data.SurvivalLog
import com.example.data.SurvivalLog.Kind
import com.example.ui.CompanionViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BlackoutTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val blackout = Blackout(application)
  private val pathway = Pathways(application).blackout
  private var time = 1_000L
  private val log = SurvivalLog(application) { time }

  @Before fun startOnline() = PhoneNetwork.connect()

  @Test
  fun `it is a blackout without a network, and with a Wi-Fi that leads nowhere`() {
    assertFalse(blackout.isNow)

    PhoneNetwork.cut()
    assertTrue(blackout.isNow)
    PhoneNetwork.connect(leadsOut = false)
    assertTrue(blackout.isNow)
    PhoneNetwork.connect()
    assertFalse(blackout.isNow)

    PhoneNetwork.cut()
    pathway.isOn = false
    assertFalse(blackout.isNow)
  }

  @Test
  fun `the log says when the network went and when it came back`() = keepingLog {
    assertEquals(emptyList<Kind>(), kinds())

    PhoneNetwork.cut()
    wait(11_000)
    assertEquals(listOf(Kind.Lost), kinds())
    PhoneNetwork.connect()
    wait(1)
    assertEquals(listOf(Kind.Back, Kind.Lost), kinds())
  }

  @Test
  fun `a short hiccup is no blackout`() = keepingLog {
    PhoneNetwork.cut()
    wait(5_000)
    PhoneNetwork.connect()
    wait(60_000)

    assertEquals(emptyList<Kind>(), kinds())
  }

  /** The app and the keyboard both watch the network. */
  @Test
  fun `two watchers write it down once`() = keepingLog {
    backgroundScope.launch { Blackout(application).keepLog() }
    wait(1)

    PhoneNetwork.cut()
    wait(11_000)
    PhoneNetwork.connect()
    wait(1)

    assertEquals(listOf(Kind.Back, Kind.Lost), kinds())
  }

  @Test
  fun `nothing is written down while the pathway is off`() = keepingLog {
    pathway.isOn = false
    wait(1)

    PhoneNetwork.cut()
    wait(60_000)

    assertEquals(emptyList<Kind>(), kinds())
  }

  @Test
  fun `the log keeps notes with their time, newest first, and nobody can read them on the disk`() = runBlocking {
    log.add(Kind.Note, "Filled the\nwater bottles, 2 x 5 l")
    time = 2_000
    log.add(Kind.Unsent, "How do I purify water?")

    assertEquals(
      listOf(
        SurvivalLog.Entry(2_000, Kind.Unsent, "How do I purify water?"),
        SurvivalLog.Entry(1_000, Kind.Note, "Filled the\nwater bottles, 2 x 5 l"),
      ),
      log.all.first(),
    )
    val files = application.dataDir.walk().filter { it.isFile }.joinToString("") { it.readText() }
    assertFalse("water" in files)
  }

  @Test
  fun `a full log forgets the oldest`() = runBlocking {
    repeat(203) { log.add(Kind.Note, "$it") }

    assertEquals((202 downTo 3).map { "$it" }, log.all.first().map { it.text })
  }

  @Test
  fun `a question that could not be sent is kept`() {
    val viewModel = viewModelWhereBrains { BrainReply.Problem("I can't get through.") }
    PhoneNetwork.cut()

    viewModel.sendMessage("How do I purify water?")

    waitUntil("the answer") { "survival log" in viewModel.chatMessages.value.last().text }
    assertEquals(listOf("How do I purify water?"), runBlocking { log.all.first() }.filter { it.kind == Kind.Unsent }.map { it.text })
  }

  @Test
  fun `a question that failed for another reason is not`() {
    val viewModel = viewModelWhereBrains { BrainReply.Problem("The key does not work.") }

    viewModel.sendMessage("How do I purify water?")

    waitUntil("the answer") { viewModel.chatMessages.value.last().text == "The key does not work." }
    assertEquals(emptyList<Kind>(), kinds())
  }

  private fun kinds() = runBlocking { log.all.first() }.map { it.kind }

  private fun keepingLog(test: suspend TestScope.() -> Unit) = runTest {
    backgroundScope.launch { blackout.keepLog() }
    wait(1)
    test()
  }

  /** The vault works on threads of its own, which know nothing of the test's clock. */
  private fun TestScope.wait(millis: Long) {
    settle()
    advanceTimeBy(millis)
    settle()
  }

  private fun TestScope.settle() = repeat(5) {
    runCurrent()
    shadowOf(Looper.getMainLooper()).idle()
    Thread.sleep(20)
    runCurrent()
  }

  private fun viewModelWhereBrains(respond: suspend () -> BrainReply): CompanionViewModel {
    val gemini = FakeBrain("Gemini").apply { this.respond = { respond() } }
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
