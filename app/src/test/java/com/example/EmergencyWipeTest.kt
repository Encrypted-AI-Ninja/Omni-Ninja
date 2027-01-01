package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.CompanionDatabase
import com.example.data.SlangTerm
import com.example.data.Vault
import com.example.ui.CompanionViewModel
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class EmergencyWipeTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()

  /** The secrets go first, not after the three second show, in case the app is closed during it. */
  @Test
  fun `code red wipe erases the secrets at once`() {
    runBlocking { Vault(application).write("note", "my secret") }

    CompanionViewModel(application).executeEmergencyWipe()

    val deadline = System.currentTimeMillis() + 5_000
    while (System.currentTimeMillis() < deadline && phoneKeyStore.size > 0) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals("the key survived", 0, phoneKeyStore.size)
    assertNull("the secret survived", runBlocking { Vault(application).read("note") })
  }

  @Test
  fun `code red wipe erases learned slang without crashing`() {
    val dao = CompanionDatabase.getDatabase(application).companionDao()
    runBlocking { dao.insertSlang(SlangTerm(term = "Flaminga", definition = "A cursed glitch.")) }

    val viewModel = CompanionViewModel(application)
    viewModel.executeEmergencyWipe()

    // The wipe runs on the main looper and hops to background threads for database work.
    val deadline = System.currentTimeMillis() + 10_000
    while (System.currentTimeMillis() < deadline && !wipeReportedComplete(viewModel)) {
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
      Thread.sleep(20)
    }

    assertTrue("wipe never finished", wipeReportedComplete(viewModel))
    assertFalse("loading spinner left running", viewModel.isChatLoading.value)
    val terms = runBlocking { withContext(Dispatchers.IO) { dao.getAllSlangFlow().first() } }
    assertFalse("learned slang survived the wipe", terms.any { it.term == "Flaminga" })
  }

  private fun wipeReportedComplete(viewModel: CompanionViewModel) =
    viewModel.chatMessages.value.any { it.text.contains("CLEANSE COMPLETE") }
}
