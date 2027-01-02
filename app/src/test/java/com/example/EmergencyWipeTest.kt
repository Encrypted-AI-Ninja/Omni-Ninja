package com.example

import android.app.AlarmManager
import android.app.Application
import android.net.Uri
import android.os.Environment
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.claims.Bill
import com.example.claims.Bills
import com.example.claims.CallFolder
import com.example.claims.CallNote
import com.example.claims.Calls
import com.example.claims.Claim
import com.example.claims.Claims
import com.example.claims.Day
import com.example.claims.Found
import com.example.claims.Ledger
import com.example.claims.PaymentApps
import com.example.claims.Payments
import com.example.claims.Rhythm
import com.example.data.CompanionDatabase
import com.example.data.SlangTerm
import com.example.data.Vault
import com.example.debug.DebugDrop
import com.example.debug.PhoneFiles
import com.example.dictionary.DictionarySync
import com.example.dictionary.LivingDictionary
import com.example.dictionary.SyncPlace
import com.example.debug.PickedFolder
import com.example.ui.CompanionViewModel
import java.io.File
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

    waitUntil("the key survived") { phoneKeyStore.size == 0 }
    assertNull("the secret survived", runBlocking { Vault(application).read("note") })
  }

  @Test
  fun `code red wipe forgets the voice dictionary and its folders`() {
    val dictionary = LivingDictionary(application)
    runBlocking { dictionary.save("cal vara", "Kalvara", "", isAnywhere = true, staysHere = false) }
    DictionarySync(application).pick(SyncPlace.Bridge, Uri.parse("content://com.example.nobody/tree/folder"))

    CompanionViewModel(application).executeEmergencyWipe()

    waitUntil("the folder is still known") { !DictionarySync(application).hasFolder }
    assertTrue("the words survived", runBlocking { dictionary.load() }.entries.isEmpty())
  }

  @Test
  fun `code red wipe empties the caches, and takes the user's clips and papers along`() {
    val files = listOf(File(application.cacheDir, "voice-1.wav"), File(application.filesDir, "ninja_clips/1_Flip.webp"), File(application.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "letter.pdf"))
    files.forEach { it.parentFile!!.mkdirs(); it.writeText("private") }

    CompanionViewModel(application).executeEmergencyWipe()

    waitUntil("something private survived") { files.none(File::exists) }
  }

  @Test
  fun `code red wipe erases money, bills, claims and calls, and switches off their ears`() {
    val day = Day.parse("2130-05-31")!!
    runBlocking {
      Ledger(application).add(listOf(Found(day, "Gym", -1)), "x")
      Bills(application).save(Bill("b", "Gym", 1, Rhythm.Month, day))
      Claims(application).save(Claim("c", "My claim"))
      Calls(application).add(CallNote.make("Hello", null, day)!!)
      PaymentApps(application).set("com.example.pay", true)
    }
    Payments.switch(application).isOn = true
    val folder = PickedFolder.add(application, "calls")
    CallFolder(application).pick(folder.uri)
    val clock = shadowOf(application.getSystemService(AlarmManager::class.java))
    assertTrue("no alarm to begin with", clock.scheduledAlarms.isNotEmpty())

    CompanionViewModel(application).executeEmergencyWipe()

    waitUntil("files are left") { File(application.filesDir, "vault_files").listFiles().isNullOrEmpty() && phoneKeyStore.size == 0 }
    assertFalse("still listens", Payments.switch(application).isOn)
    assertTrue("the alarm is still set", clock.scheduledAlarms.isEmpty())
    assertTrue("still may read the folder", application.contentResolver.persistedUriPermissions.isEmpty())
    runBlocking {
      assertEquals(0, Ledger(application).months.first().size + Bills(application).all.first().size + Claims(application).all.first().size + Calls(application).all.first().size + PaymentApps(application).all.first().size)
    }
  }

  @Test
  fun `code red wipe erases the debug drop`() {
    PhoneFiles.add(application)
    val viewModel = CompanionViewModel(application)
    viewModel.chopDebugDrop()
    waitUntil("no drop") { viewModel.debugDrop.value != null }

    viewModel.executeEmergencyWipe()

    waitUntil("the app still offers the drop") { viewModel.debugDrop.value == null }
    assertNull("the files survived", DebugDrop(application).latest())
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

  /** Without letting time pass, so that nothing has to wait for the three second show. */
  private fun waitUntil(otherwise: String, isTrue: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 10_000
    while (!isTrue()) {
      assertTrue(otherwise, System.currentTimeMillis() < deadline)
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
  }

  private fun wipeReportedComplete(viewModel: CompanionViewModel) =
    viewModel.chatMessages.value.any { it.text.contains("CLEANSE COMPLETE") }
}
