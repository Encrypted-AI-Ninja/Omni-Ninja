package com.example.debug

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.net.Uri
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.SurvivalLog
import com.example.ime.Macro
import com.example.ime.Macros
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DebugDropTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val phoneFiles = PhoneFiles.add(context)
  private var log = listOf(line("Vault", "ready"))
  private val debugDrop = DebugDrop(context) { log }

  @Before
  fun forgetCrashes() {
    CrashKeeper.forget(context)
  }

  // --- The files ---

  @Test
  fun `five text files and a zip that holds the same, uncompressed`() = runBlocking {
    val drop = debugDrop.chop()

    assertEquals(NAMES, drop.files.map { it.name })
    for (file in drop.files) assertTrue(file.name, file.readText().lines().size > 3)
    ZipFile(drop.zip).use { zip ->
      val entries = zip.entries().toList()
      assertEquals(NAMES, entries.map { it.name })
      assertEquals(setOf(ZipEntry.STORED), entries.map { it.method }.toSet())
      for ((entry, file) in entries.zip(drop.files)) assertEquals(file.readText(), zip.getInputStream(entry).readBytes().decodeToString())
    }
  }

  @Test
  fun `they land in the phone's Documents folder, and the next drop takes their place`() = runBlocking {
    debugDrop.chop()
    log = listOf(line("Vault", "the second drop"))
    val drop = debugDrop.chop()

    assertEquals("Documents/OmniNinja_Debug_Drop", drop.place)
    assertEquals(6, phoneFiles.entries.size)
    for (name in NAMES + "OmniNinja_Debug_Drop.zip") {
      val entry = phoneFiles.find(name).single()
      assertEquals("Documents/OmniNinja_Debug_Drop/", entry.values.getAsString("relative_path"))
      assertEquals("still hidden from others", 0, entry.values.getAsInteger("is_pending"))
      assertTrue(name, entry.file.readBytes().contentEquals(File(drop.zip.parentFile, name).readBytes()))
    }
    assertTrue("the second drop" in phoneFiles.find(NAMES[4]).single().file.readText())
  }

  @Test
  fun `a file that the user has thrown away is written anew`() = runBlocking {
    debugDrop.chop()
    phoneFiles.find(NAMES[0]).single().file.delete()

    assertEquals("Documents/OmniNinja_Debug_Drop", debugDrop.chop().place)
    assertTrue(phoneFiles.find(NAMES[0]).single().file.readText().isNotEmpty())
  }

  @Test
  @Config(sdk = [28])
  fun `an older phone keeps them in the app's own folder, without asking for a permission`() = runBlocking {
    val drop = debugDrop.chop()

    val folder = File(context.getExternalFilesDir("Documents"), "OmniNinja_Debug_Drop")
    assertEquals(NAMES + "OmniNinja_Debug_Drop.zip", folder.list()!!.sorted())
    assertTrue(drop.place!!, drop.place!!.endsWith("files/Documents/OmniNinja_Debug_Drop"))
  }

  @Test
  fun `the last drop is still known after a restart`() = runBlocking {
    assertNull(debugDrop.latest())
    val drop = debugDrop.chop()

    assertEquals(drop.files, DebugDrop(context).latest()!!.files)
  }

  @Test
  fun `erasing takes each copy off the phone, and nothing else`() = runBlocking {
    val drop = debugDrop.chop()
    phoneFiles.insert(Uri.parse("content://media/external_primary/file"), ContentValues().apply { put("relative_path", "Documents/") })

    debugDrop.erase()

    assertFalse("still in the app", drop.zip.parentFile!!.exists())
    assertNull(debugDrop.latest())
    assertEquals(listOf("Documents/"), phoneFiles.entries.values.map { it.values.getAsString("relative_path") })
  }

  @Test
  @Config(sdk = [28])
  fun `erasing takes them out of an older phone's folder, too`() = runBlocking {
    debugDrop.chop()

    debugDrop.erase()

    assertEquals(emptyList<String>(), context.getExternalFilesDir("Documents")!!.list()!!.toList())
  }

  // --- What is in them ---

  @Test
  fun `secrets never get into the files, and the same one keeps the same name`() = runBlocking {
    log = listOf(
      line("Claude", "key sk-ant-api03-abcdefghij refused"),
      line("Gemini", "key AQ.Ab8RN6abcdefghij and mail ninja@example.com"),
      line("Claude", "again sk-ant-api03-abcdefghij, claim number 4471-889-02, pst_abcdefgh1234"),
    )
    val all = debugDrop.chop().files.joinToString("\n") { it.readText() }

    for (secret in listOf("sk-ant-api03", "AQ.Ab8", "ninja@example.com", "4471-889-02", "pst_abc")) assertFalse(secret, secret in all)
    assertTrue("key [KEY-1] refused" in all)
    assertTrue("again [KEY-1]" in all)
  }

  @Test
  fun `the user's own texts and keys are never mentioned`() = runBlocking {
    BrainKey(context, Brain.Gemini).save("MyPrivateGeminiKey")
    SurvivalLog(context).add(SurvivalLog.Kind.Note, "Water is in the cellar")
    Macros(context).save(listOf(Macro("m", "My secret macro")))

    val files = debugDrop.chop().files.map { it.readText() }

    for (secret in listOf("MyPrivateGeminiKey", "cellar", "secret macro")) assertFalse(secret, files.any { secret in it })
    assertTrue(files[2], "Cypher (Google Gemini) key: saved" in files[2])
    assertTrue(files[2], "Sugartaint (Anthropic Claude) key: none" in files[2])
    assertTrue(files[2], "1 entry" in files[2])
  }

  @Test
  fun `Android's reasons for the last ends of the app come first`() = runBlocking {
    end(ApplicationExitInfo.REASON_ANR, "Input dispatching timed out", time = 2_000)
    end(ApplicationExitInfo.REASON_LOW_MEMORY, "", time = 1_000)

    val text = debugDrop.chop().files[0].readText()

    assertTrue(text, text.indexOf("ANR") in 0 until text.indexOf("LOW_MEMORY"))
    assertTrue(text, "Input dispatching timed out" in text)
  }

  @Test
  @Config(sdk = [29])
  fun `an older phone says that Android keeps no reasons there`() = runBlocking {
    assertTrue("since Android 11" in debugDrop.chop().files[0].readText())
  }

  @Test
  fun `the last crash is in the report with all its lines`() = runBlocking {
    var wentOn = false
    CrashKeeper.keep(context, Thread.currentThread(), IllegalStateException("the star broke", IOException("no steel"))) { _, _ -> wentOn = true }

    val text = debugDrop.chop().files[0].readText()

    assertTrue("Android must hear of it too", wentOn)
    assertTrue(text, "IllegalStateException: the star broke" in text)
    assertTrue(text, "Caused by: java.io.IOException: no steel" in text)
    assertTrue(text, "DebugDropTest" in text)
    assertTrue("below the long traces of a freeze nobody finds it", text.indexOf("the star broke") < text.indexOf("ANDROID'S REASONS"))
  }

  @Test
  fun `each line of the log goes where it belongs`() = runBlocking {
    log = listOf(line("Vault", "vault news"), line("Choreographer", "Skipped 40 frames!"), line("Something", "other news"))
    val files = debugDrop.chop().files.map { it.readText() }

    assertTrue("vault news" in files[2] && "vault news" !in files[3])
    assertTrue("Skipped 40 frames!" in files[3] && "Skipped 40 frames!" !in files[2])
    for (news in log) assertTrue(news, news in files[4])
  }

  @Test
  fun `a long log keeps its end, and repeated lines are counted`() = runBlocking {
    log = List(5_000) { line("Tag", "number $it") } + List(700) { line("Tag", "the same again") } + line("Tag", "the end")
    val start = System.currentTimeMillis()
    val text = debugDrop.chop().files[4].readText()

    assertFalse("number 100\n" in text)
    assertTrue("number 4999" in text)
    assertEquals(1, Regex("the same again").findAll(text).count())
    assertTrue(text.takeLast(400), "699 more like this" in text)
    assertTrue("the end" in text)
    assertTrue("took ${System.currentTimeMillis() - start} ms", System.currentTimeMillis() - start < 15_000)
  }

  @Test
  fun `a line of the log that goes on and on is cut short, but the crash never is`() = runBlocking {
    val endless = "IssueDrawCommandsStart=1136743611482, ".repeat(20)
    CrashKeeper.keep(context, Thread.currentThread(), IllegalStateException(endless), null)
    log = listOf(line("HWUI", "Davey! duration=11371ms; $endless"))

    val files = debugDrop.chop().files.map { it.readText() }

    assertTrue(files[0], endless in files[0])
    for (text in files.drop(3)) {
      assertTrue(text, "Davey! duration=11371ms" in text)
      assertTrue(text, text.lines().all { it.length <= 310 })
    }
  }

  @Test
  fun `a secret where the line is cut leaves no half of itself behind`() = runBlocking {
    for (place in 200..300 step 5) {
      log = listOf(line("HWUI", "sk-ant-api03-abcdefghij1234567890 ".padStart(place, '.') + "and so on, ".repeat(30)))
      val text = debugDrop.chop().files[4].readText()

      assertFalse(text, Regex("sk-|api03|abcdef") in text)
    }
  }

  @Test
  fun `a log that can't be read does not stop the rest`() = runBlocking {
    val drop = DebugDrop(context) { throw IOException("no logcat here") }.chop()

    assertTrue("could not be read" in drop.files[4].readText())
    assertTrue(drop.files[1].readText(), "Android 16" in drop.files[1].readText())
  }

  private fun end(reason: Int, text: String, time: Long) {
    shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
      ApplicationExitInfoBuilder.newBuilder().setReason(reason).setDescription(text).setTimestamp(time).setPackageUid(Process.myUid())
        .setProcessName(context.packageName).build(),
    )
  }

  private fun line(tag: String, text: String) = "01-01 12:00:00.000  4711  4711 W $tag: $text"

  private companion object {
    val NAMES = listOf(
      "01_Crash_And_ExitReason.txt",
      "02_Device_And_Hinge_State.txt",
      "03_Workers_And_Vault_Events.txt",
      "04_Keyboard_And_Overlay_UI.txt",
      "05_Trimmed_Logcat_Tail.txt",
    )
  }
}
