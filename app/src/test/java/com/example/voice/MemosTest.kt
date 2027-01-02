package com.example.voice

import android.Manifest
import android.app.Application
import android.util.Base64
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Quiet
import com.example.data.VaultFiles
import com.example.ui.MemosCard
import com.example.ui.theme.MyApplicationTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.Security
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class MemosTest {
  @get:Rule val keyStore = PhoneKeyStore()
  @get:Rule val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val memos = Memos(context)
  private val files = VaultFiles(context)
  private val sound = ByteArray(48_000) { (it % 100).toByte() }
  private val job = Job()

  @After fun end() = job.cancel()

  private fun save(id: String = "memo-1", name: String = "Call with the clinic") = runBlocking {
    val key = files.newKey()
    files.Writer(id, key).use { it.write(sound) }
    Memo(id, name, 1, 1_000, Base64.encodeToString(key, Base64.NO_WRAP)).also { memos.add(it) }
  }

  @Test
  fun `a memo comes out as an ordinary sound file of 24,000 values a second`() = runBlocking {
    val out = ByteArrayOutputStream().also { memos.export(save(), it) }.toByteArray()
    val head = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)

    assertEquals("RIFF", String(out, 0, 4))
    assertEquals("WAVE", String(out, 8, 4))
    assertEquals(24_000, head.getInt(24))
    assertEquals(16, head.getShort(34).toInt())
    assertEquals(sound.size, head.getInt(40))
    assertEquals(sound.toList(), out.drop(44))
  }

  @Test
  fun `deleting a memo deletes its sound and its key`() = runBlocking {
    val memo = save()
    save("memo-2")
    memos.delete(memo)

    assertEquals(listOf("memo-2"), memos.all.first().map { it.id })
    assertFalse(File(context.filesDir, "vault_files/memo-1").exists())
  }

  @Test
  fun `a memo can have a name of its own, and the newest stands first`() = runBlocking {
    val memo = save()
    save("memo-2")
    memos.rename(memo, "Good news")

    assertEquals(listOf("memo-2" to "Call with the clinic", "memo-1" to "Good news"), memos.all.first().map { it.id to it.name })
  }

  @Test
  fun `a damaged note about a memo is skipped`() = assertNull(Memo.of("{\"id\":"))

  @Test
  fun `nothing is recorded without the user's permission`() {
    val recorder = MemoRecorder(context, CoroutineScope(Dispatchers.Default + job))

    assertFalse(recorder.mayListen())
    assertFalse(recorder.start())
    assertNull(recorder.length.value)
  }

  @Test
  fun `while it records, everything else is quiet, and stopping keeps the memo`() {
    shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    val recorder = MemoRecorder(context, CoroutineScope(Dispatchers.Default + job))

    assertTrue(recorder.start())
    assertFalse("only one at a time", recorder.start())
    assertTrue(Quiet.isListening.value)
    waitUntil { (recorder.length.value ?: 0) > 0 }
    assertEquals("not in the list before it is over", 0, runBlocking { memos.all.first().size })
    recorder.stop()
    waitUntil { !Quiet.isListening.value }
    waitUntil { runBlocking { memos.all.first().size == 1 } }

    assertNull(recorder.length.value)
    assertTrue(runBlocking { memos.all.first() }.single().length > 0)
  }

  /** Its key went into the vault before the first word. */
  @Test
  fun `a memo that was cut off by an empty battery can still be heard`() = runBlocking {
    val key = files.newKey()
    memos.add(Memo("memo-9", "Long call", 9, 0, Base64.encodeToString(key, Base64.NO_WRAP)))
    files.Writer("memo-9", key).use { it.write(sound) }

    val memo = memos.all.first().single()
    assertEquals(1_000L, memo.length)
    assertEquals(sound.size + 44, ByteArrayOutputStream().also { memos.export(memo, it) }.size())
  }

  @Test
  fun `if the vault does not take the key, nothing is recorded, and the user is told`() {
    shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    Security.removeProvider("AndroidKeyStore")
    var isTold = false
    MemoRecorder(context, CoroutineScope(Dispatchers.Default + job), onShut = { isTold = true }).start()
    waitUntil { isTold && !Quiet.isListening.value }

    assertFalse(File(context.filesDir, "vault_files").list().orEmpty().any { it.startsWith("memo") })
  }

  private fun waitUntil(isSo: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000
    while (!isSo()) {
      assertTrue("took too long", System.currentTimeMillis() < end)
      Thread.sleep(10)
    }
  }

  // --- The card ---

  private fun show() {
    rule.setContent { MyApplicationTheme { MemosCard() } }
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("min", substring = true)).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun `deleting takes two taps`() {
    save()
    show()
    rule.onNodeWithTag("memo_delete").performClick()
    rule.onNodeWithTag("memo_delete").assertTextContains("TAP AGAIN", substring = true)
    assertEquals(1, runBlocking { memos.all.first() }.size)

    rule.onNodeWithTag("memo_delete").performClick()
    rule.waitUntil(5_000) { runBlocking { memos.all.first().isEmpty() } }
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Nothing recorded yet.")).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun `a memo whose sound is broken says so instead of crashing`() {
    save()
    File(context.filesDir, "vault_files/memo-1").writeBytes(ByteArray(100) { 1 })
    show()
    rule.onNodeWithTag("memo_share").performClick()

    rule.waitUntil(5_000) { rule.onAllNodes(hasText("can't be read", substring = true)).fetchSemanticsNodes().isNotEmpty() }
  }
}
