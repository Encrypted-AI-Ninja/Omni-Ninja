package com.example

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.BrainReply
import com.example.data.LocalBrain
import com.example.data.LocalBrain.State
import com.example.data.LocalModel
import com.example.data.LocalModel.Status
import com.example.data.LocalModel.Trouble
import com.example.data.Pathways
import com.example.data.Question
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalBrainTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val model = FakeModel()
  private var visits = 0

  /** Our own screen steps in front of the other app. */
  private val brain =
    LocalBrain(context, model) { work ->
      visits++
      model.isInFront = true
      work().also { model.isInFront = false }
    }

  @Before
  fun switchOn() {
    Pathways(context).local.isOn = true
  }

  // --- Is it there? ---

  @Test
  fun `a phone without an AI of its own says so, and the switch does nothing`() = runBlocking {
    model.status = Status.Missing
    brain.look()

    assertEquals(State.Missing, brain.state.value)
    assertFalse(brain.isInCharge())
  }

  @Test
  @Config(sdk = [25])
  fun `a phone that is too old for the library is never asked`() = runBlocking {
    assertNull(LocalModel.ofThisPhone(context))
    val brain = LocalBrain(context)
    brain.look()

    assertEquals(State.Missing, brain.state.value)
    assertFalse(brain.isInCharge())
  }

  @Test
  fun `a phone on which Google's library finds nothing counts as one without`() = runBlocking {
    // One for the app and one for the keyboard.
    repeat(2) {
      val brain = LocalBrain(context)
      brain.look()
      assertEquals(State.Missing, brain.state.value)
    }
  }

  @Test
  @Config(shadows = [WatchedLibrary::class])
  fun `the app does not wait while Google's library starts`() = runBlocking {
    LocalBrain(context).look()

    assertNotNull(WatchedLibrary.startedOn)
    assertNotSame(Looper.getMainLooper().thread, WatchedLibrary.startedOn)
  }

  @Test
  fun `it is only in charge while its switch is on`() = runBlocking {
    assertTrue(brain.isInCharge())
    Pathways(context).local.isOn = false
    assertFalse(brain.isInCharge())
  }

  @Test
  fun `it stays in charge while it can't answer, so that no text slips into the cloud`() = runBlocking {
    model.status = Status.CanDownload
    assertTrue(brain.isInCharge())
    assertTrue("needs a download" in problem())

    model.status = Status.Silent
    assertTrue(brain.isInCharge())
    assertTrue("could not answer" in problem())
    assertEquals(emptyList<String>(), model.asked)
  }

  // --- Download ---

  @Test
  fun `the download shows how far it is, and then the AI is ready`() = runBlocking {
    model.status = Status.CanDownload
    brain.look()
    assertEquals(State.CanDownload(null), brain.state.value)

    val seen = mutableListOf<State>()
    model.download = flow {
      emit(0.25f)
      seen += brain.state.value
      model.status = Status.Ready
    }
    brain.download()

    assertEquals(listOf<State>(State.Downloading(0.25f)), seen)
    assertEquals(State.Ready, brain.state.value)
  }

  @Test
  fun `a download that fails says why, and can be tried again`() = runBlocking {
    model.status = Status.CanDownload
    model.download = flow { throw Trouble(Trouble.Kind.DiskFull) }
    brain.download()

    val state = brain.state.value as State.CanDownload
    assertTrue(state.problem!!, "free space" in state.problem!!)
  }

  // --- Answers ---

  @Test
  fun `it answers on the phone itself`() = runBlocking {
    val reply = brain.ask(Question("Text: i has cheezburger", "Fix the typos."))

    assertEquals(BrainReply.Answer("Local reply"), reply)
    assertEquals(listOf("Fix the typos.\n\nText: i has cheezburger"), model.asked)
    assertEquals(0, visits)
  }

  @Test
  fun `where Android only serves the app in front, a screen of ours steps in front`() = runBlocking {
    model.needsFront = true

    assertEquals(BrainReply.Answer("Local reply"), brain.ask(Question("hello", "Be nice.")))
    assertEquals(1, visits)
  }

  @Test
  fun `a user who leaves that screen gets no answer, but a reason`() = runBlocking {
    model.needsFront = true
    val brain = LocalBrain(context, model) { null }

    val reply = brain.ask(Question("hello", "Be nice.")) as BrainReply.Problem
    assertTrue(reply.message, "stopped" in reply.message)
  }

  @Test
  fun `each trouble has its own words`() = runBlocking {
    for ((kind, words) in mapOf(
      Trouble.Kind.Busy to "busy",
      Trouble.Kind.BatteryLimit to "battery",
      Trouble.Kind.TooLong to "too long",
      Trouble.Kind.CutOff to "too long",
      Trouble.Kind.Other to "could not answer",
    )) {
      model.trouble = kind
      assertTrue("$kind: ${problem()}", words in problem())
    }
  }

  @Test
  fun `an empty answer is none`() = runBlocking {
    model.reply = " "
    assertTrue("could not answer" in problem())
  }

  // --- Zero network ---

  @Test
  fun `Google's library can't report home`() {
    val service = ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
    val addresses = context.packageManager.getServiceInfo(service, PackageManager.GET_META_DATA).metaData?.keySet().orEmpty()

    assertEquals(emptyList<String>(), addresses.filter { it.startsWith("backend:") })
  }

  private suspend fun problem() = (brain.ask(Question("hello", "Be nice.")) as BrainReply.Problem).message
}

/** Google's library, with an eye on who starts it. */
@Implements(Generation::class)
class WatchedLibrary {
  @RealObject private lateinit var library: Generation

  @Implementation
  fun getClient(): GenerativeModel {
    startedOn = Thread.currentThread()
    return Shadow.directlyOn(library, Generation::class.java, "getClient")
  }

  companion object {
    var startedOn: Thread? = null
  }
}
