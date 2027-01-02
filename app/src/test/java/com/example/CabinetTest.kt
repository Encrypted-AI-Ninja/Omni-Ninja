package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.Cabinet
import com.example.data.Vault
import com.example.data.VaultFiles
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CabinetTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val folder = File(application.filesDir, "vault_files")
  private val files get() = folder.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

  private fun cabinet() = Cabinet(application, "test")

  private fun read() = runBlocking { cabinet().all.first().mapValues { it.value.lines } }

  @Test
  fun `what goes in comes out after a restart`() = runBlocking {
    assertTrue(cabinet().change { it["may"] = listOf("one", "two 🥷"); it["june"] = listOf("three") })

    assertEquals(mapOf("may" to listOf("one", "two 🥷"), "june" to listOf("three")), read())
  }

  @Test
  fun `nothing on the disk can be read, not even the name of a page`() = runBlocking {
    cabinet().change { it["secret-month"] = listOf("my secret words") }

    val disk = files.entries.joinToString { it.key + String(it.value.toByteArray(), Charsets.ISO_8859_1) } + application.getSharedPreferences(Vault.FILE, 0).all
    assertFalse("secret" in disk)
    assertFalse("words" in disk)
  }

  /** That is what keeps a long list fast. */
  @Test
  fun `a change writes only the page that changed, and never over an old file`() = runBlocking {
    cabinet().change { it["may"] = listOf("one"); it["june"] = listOf("two") }
    val before = files

    cabinet().change { it["may"] = it["may"] + "more" }

    val kept = files.keys intersect before.keys
    assertEquals("only the page for June stays", 1, kept.size)
    assertEquals(2, files.size)
    assertEquals(before[kept.single()], files[kept.single()])
    assertEquals(listOf("one", "more"), read()["may"])
  }

  @Test
  fun `a page that stays the same is not written again, and an empty one goes`() = runBlocking {
    cabinet().change { it["may"] = listOf("one"); it["june"] = listOf("two") }
    val before = files

    cabinet().change { it["may"] = listOf("one") }
    assertEquals(before.keys, files.keys)

    cabinet().change { it["may"] = emptyList() }
    assertEquals(mapOf("june" to listOf("two")), read())
    assertEquals(1, files.size)
  }

  @Test
  fun `when the key store does not answer, nothing is lost and no file is left behind`() = runBlocking {
    cabinet().change { it["may"] = listOf("one") }
    val before = files

    phoneKeyStore.failOnce()
    assertFalse(cabinet().change { it["may"] = listOf("other") })

    assertEquals(before, files)
    assertEquals(mapOf("may" to listOf("one")), read())
  }

  @Test
  fun `a change that breaks off leaves everything as it was`() = runBlocking {
    cabinet().change { it["may"] = listOf("one") }

    assertFalse(cabinet().change { it["may"] = listOf("other"); error("broken") })

    assertEquals(mapOf("may" to listOf("one")), read())
    assertEquals(1, files.size)
  }

  @Test
  fun `a file that was cut off or changed counts as damaged, and the others stay`() = runBlocking {
    cabinet().change { it["may"] = List(9_000) { line -> "line $line of a long page" } }
    val long = folder.listFiles()!!.single()
    cabinet().change { it["june"] = listOf("two") }

    long.writeBytes(long.readBytes().copyOf(70_000)) // The first piece is whole.
    val cut = cabinet().all.first().getValue("may")
    assertFalse(cut.isWhole)
    assertTrue("what was readable is gone", cut.lines.size > 1_000)
    assertEquals("line 0 of a long page", cut.lines.first())

    long.writeBytes(ByteArray(500) { 7 })
    assertFalse(cabinet().all.first().getValue("may").isWhole)
    long.delete()
    val all = cabinet().all.first()
    assertFalse(all.getValue("may").isWhole)
    assertTrue(all.getValue("june").isWhole)
  }

  @Test
  fun `many changes at the same time all count`() = runBlocking {
    (1..20).map { number -> async { cabinet().change { it["may"] = it["may"] + "$number" } } }.awaitAll()

    assertEquals((1..20).map { "$it" }.toSet(), read()["may"]!!.toSet())
    assertEquals(1, files.size)
  }

  @Test
  fun `clearing takes the files along, but not those of others`() = runBlocking {
    Cabinet(application, "other").change { it["x"] = listOf("stays") }
    VaultFiles(application).Writer("memo-1", ByteArray(32)).use { it.write(byteArrayOf(1)) }
    cabinet().change { it["may"] = listOf("one") }

    cabinet().clear()

    assertEquals(emptyMap<String, List<String>>(), read())
    assertEquals(2, files.size)
    assertEquals(listOf("stays"), Cabinet(application, "other").all.first().getValue("x").lines)
  }
}
