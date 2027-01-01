package com.example.dictionary

import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.debug.forgetSharedFolders
import com.example.dictionary.SyncResult.Failed
import com.example.dictionary.SyncResult.Repaired
import com.example.dictionary.SyncResult.Same
import com.example.dictionary.SyncResult.TooNew
import com.example.dictionary.SyncResult.Written
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The dictionary's file in the folders that go to the computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DictionarySyncTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val dictionary = LivingDictionary(app)
  private val sync = DictionarySync(app)
  private val bridge by lazy { SyncedFolder.add(app, "08_OmniNinja_Proton_Bridge") }
  private val drive by lazy { SyncedFolder.add(app, "Drive") }
  private val jobs = app.getSystemService(JobScheduler::class.java)

  @Before fun start() = forgetSharedFolders()

  // --- Writing ---

  @Test
  fun `the file holds the words, but nothing private`() {
    add("cal vara", "Kalvara")
    add("my mail", "somebody@example.com")
    sync.pick(SyncPlace.Bridge, bridge.uri)

    assertEquals(mapOf(SyncPlace.Bridge to Written), sync())

    assertEquals(listOf("cal vara"), inFile(bridge).entries.map { it.heard })
    assertFalse("example.com" in bridge.file.readText())
    assertEquals(listOf(BookFormat.FILE), bridge.root.list()!!.toList())
    assertTrue(sync.lastSync > 0)
  }

  @Test
  fun `without news, nothing is written`() {
    add("cal vara", "Kalvara")
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync()
    bridge.done.clear()

    assertEquals(mapOf(SyncPlace.Bridge to Same), sync())
    runBlocking { dictionary.learn(listOf(Finding.Used(Entry.idOf("cal vara", "Kalvara")))) }
    assertEquals("when it was last used is no news", mapOf(SyncPlace.Bridge to Same), sync())
    assertEquals(emptyList<String>(), bridge.done)
  }

  @Test
  fun `the new version only takes the place of the old one when it is complete`() {
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync()
    add("cal vara", "Kalvara")
    bridge.done.clear()

    sync()

    val new = "${BookFormat.FILE}.new"
    assertEquals(listOf("create $new", "write $new", "delete ${BookFormat.FILE}", "rename to ${BookFormat.FILE}"), bridge.done)
    assertEquals(listOf("cal vara"), inFile(bridge).entries.map { it.heard })
  }

  @Test
  fun `a folder that can't rename gets the file written over the old one`() {
    bridge.canRename = false
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync()
    add("cal vara", "Kalvara")

    assertEquals(mapOf(SyncPlace.Bridge to Written), sync())

    assertEquals(listOf("cal vara"), inFile(bridge).entries.map { it.heard })
    assertEquals(listOf(BookFormat.FILE), bridge.root.list()!!.toList())
  }

  @Test
  fun `a change that was cut short is picked up again`() {
    File(bridge.root, "${BookFormat.FILE}.new").writeText(BookFormat.write(Book(listOf(Entry("sick", "Seek", isAnywhere = true, isTyped = true, changed = 5))), forThisPhone = false))
    sync.pick(SyncPlace.Bridge, bridge.uri)

    sync()

    assertEquals(listOf("sick"), inFile(bridge).entries.map { it.heard })
    assertEquals(listOf(BookFormat.FILE), bridge.root.list()!!.toList())
  }

  // --- Merging ---

  @Test
  fun `what the computer has added comes to the phone, and both folders get everything`() {
    add("cal vara", "Kalvara")
    bridge.file.writeText(fromComputer(Entry("ninja sick", "Ninja Seek", isAnywhere = true, isTyped = true, changed = 5)))
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync.pick(SyncPlace.Drive, drive.uri)

    assertEquals(mapOf(SyncPlace.Bridge to Written, SyncPlace.Drive to Written), sync())

    val all = setOf("cal vara", "ninja sick")
    for (book in listOf(book(), inFile(bridge), inFile(drive))) assertEquals(all, book.entries.map { it.heard }.toSet())
  }

  @Test
  fun `what was deleted on one side goes on the other, too`() {
    add("cal vara", "Kalvara")
    add("sick", "Seek")
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync()

    runBlocking { dictionary.delete(book().entries.single { it.heard == "sick" }) }
    sync()
    assertEquals(listOf("cal vara"), inFile(bridge).entries.map { it.heard })

    val onComputer = inFile(bridge)
    bridge.file.writeText(BookFormat.write(onComputer.without(onComputer.entries.single().id, System.currentTimeMillis() + 5), forThisPhone = false))
    Thread.sleep(10)
    sync()
    assertEquals(emptyList<Entry>(), book().entries)
  }

  @Test
  fun `what the computer writes in the same moment is not lost`() {
    add("cal vara", "Kalvara")
    bridge.file.writeText(fromComputer())
    bridge.writeMeanwhile(fromComputer(Entry("sick", "Seek", isAnywhere = true, isTyped = true, changed = 5)))
    sync.pick(SyncPlace.Bridge, bridge.uri)

    assertEquals(mapOf(SyncPlace.Bridge to Written), sync())

    assertEquals(setOf("cal vara", "sick"), inFile(bridge).entries.map { it.heard }.toSet())
    assertEquals(setOf("cal vara", "sick"), book().entries.map { it.heard }.toSet())
  }

  @Test
  fun `a word that the user keeps on the phone goes from the file`() {
    add("jim bow", "Jimbo")
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync()
    runBlocking { dictionary.save("jim bow", "Jimbo", "", isAnywhere = true, staysHere = true, old = book().entries.single()) }

    sync()

    assertFalse("jim" in bridge.file.readText().lowercase())
    assertEquals(1, book().entries.size)
  }

  // --- Trouble ---

  @Test
  fun `a damaged file is kept and replaced`() {
    add("cal vara", "Kalvara")
    bridge.file.writeText("{ half a fi")
    sync.pick(SyncPlace.Bridge, bridge.uri)

    assertEquals(mapOf(SyncPlace.Bridge to Repaired), sync())

    assertEquals(listOf("cal vara"), inFile(bridge).entries.map { it.heard })
    assertEquals("{ half a fi", File(bridge.root, "living_voice_dictionary_damaged.json").readText())
  }

  @Test
  fun `a file from a newer app is left alone`() {
    val newer = """{"format": "living_voice_dictionary", "version": 99}"""
    bridge.file.writeText(newer)
    sync.pick(SyncPlace.Bridge, bridge.uri)

    assertEquals(mapOf(SyncPlace.Bridge to TooNew), sync())
    assertEquals(newer, bridge.file.readText())
  }

  @Test
  fun `one broken folder does not stop the other`() {
    add("cal vara", "Kalvara")
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync.pick(SyncPlace.Drive, drive.uri)
    bridge.isBroken = true

    assertEquals(mapOf(SyncPlace.Bridge to Failed, SyncPlace.Drive to Written), sync())
    assertEquals(1, inFile(drive).entries.size)
  }

  @Test
  fun `nothing leaves the app in offline mode, in incognito or without pathway B`() {
    sync.pick(SyncPlace.Bridge, bridge.uri)
    for (switch in listOf(SavedSwitch.offlineMode(app) to true, SavedSwitch.incognito(app) to true, Pathways(app).handoff to false)) {
      switch.first.isOn = switch.second
      assertNotNull(sync.stop)
      assertEquals(emptyMap<SyncPlace, SyncResult>(), sync())
      switch.first.isOn = !switch.second
    }
    assertEquals(emptyList<String>(), bridge.root.list()!!.toList())
    assertNull(sync.stop)
  }

  // --- By itself ---

  @Test
  fun `a change plans a sync some minutes later, and more changes only move it`() {
    sync.pick(SyncPlace.Bridge, bridge.uri)
    add("cal vara", "Kalvara")
    assertEquals("it is off at first", 0, jobs.allPendingJobs.size)

    sync.isAutomatic.isOn = true
    add("sick", "Seek")
    add("sugar taint", "Sugartaint")
    assertEquals(listOf(DictionarySyncJob.SOONEST), jobs.allPendingJobs.map { it.minLatencyMillis })

    jobs.cancelAll()
    runBlocking { dictionary.learn(listOf(Finding.Used(Entry.idOf("sick", "Seek")))) }
    add("my mail", "somebody@example.com")
    assertEquals("nobody else would see these changes", 0, jobs.allPendingJobs.size)
  }

  @Test
  fun `the job syncs`() {
    add("cal vara", "Kalvara")
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync.isAutomatic.isOn = true
    add("sick", "Seek")

    val service = Robolectric.buildService(DictionarySyncJob::class.java).create().get()
    val job = org.robolectric.util.ReflectionHelpers.newInstance(android.app.job.JobParameters::class.java)
    service.onStartJob(job)

    val end = System.currentTimeMillis() + 10_000
    while (!bridge.file.exists() || BookFormat.read(bridge.file.readText()) !is BookFormat.Reading.Good) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(10)
      check(System.currentTimeMillis() < end)
    }
    assertEquals(2, inFile(bridge).entries.size)
  }

  // --- Folders ---

  @Test
  fun `folders are remembered, have a readable name and can be forgotten`() {
    assertNull(sync.nameOf(SyncPlace.Bridge))
    assertTrue(sync.pick(SyncPlace.Bridge, bridge.uri))

    assertEquals("08 OmniNinja Proton Bridge", DictionarySync(app).nameOf(SyncPlace.Bridge))
    assertEquals(1, app.contentResolver.persistedUriPermissions.size)

    sync.forget(SyncPlace.Bridge)
    assertFalse(sync.hasFolder)
    assertEquals(0, app.contentResolver.persistedUriPermissions.size)
    assertEquals(emptyMap<SyncPlace, SyncResult>(), sync())
  }

  @Test
  fun `after Code Red, no folder is known any more and nothing is planned`() {
    sync.pick(SyncPlace.Bridge, bridge.uri)
    sync.isAutomatic.isOn = true
    add("cal vara", "Kalvara")

    sync.forgetAll()

    assertEquals(listOf(false, false, 0), listOf(sync.hasFolder, sync.isAutomatic.isOn, jobs.allPendingJobs.size))
  }

  // --- Sharing ---

  @Test
  fun `SHARE hands the same file to another app`() {
    add("cal vara", "Kalvara")
    add("my mail", "somebody@example.com")

    assertTrue(runBlocking { sync.share() })

    val send = IntentCompat.getParcelableExtra(shadowOf(app).nextStartedActivity, Intent.EXTRA_INTENT, Intent::class.java)!!
    assertEquals("application/json", send.type)
    val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
    assertEquals(BookFormat.FILE, uri.lastPathSegment)
    val text = app.contentResolver.openInputStream(uri)!!.bufferedReader().readText()
    assertEquals(listOf("cal vara"), (BookFormat.read(text) as BookFormat.Reading.Good).book.entries.map { it.heard })
  }

  private fun sync() = runBlocking { sync.sync() }

  private fun book() = runBlocking { dictionary.load() }

  private fun add(heard: String, meant: String) = assertNull(runBlocking { dictionary.save(heard, meant, "", isAnywhere = true, staysHere = false) })

  private fun inFile(folder: SyncedFolder) = (BookFormat.read(folder.file.readText()) as BookFormat.Reading.Good).book

  private fun fromComputer(vararg entries: Entry) = BookFormat.write(Book(entries.toList(), Book.FIRST.noise), forThisPhone = false)
}
