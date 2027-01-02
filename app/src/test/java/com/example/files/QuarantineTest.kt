package com.example.files

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuarantineTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val disk = TemporaryFolder()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val quarantine = Quarantine(context)
  private val inVault = File(context.filesDir, "vault_files")
  private lateinit var file: File

  @Before
  fun makeFile() {
    file = disk.newFile("wallet.txt").apply { writeText("secret words ".repeat(20_000)) }
  }

  private fun all() = runBlocking { Quarantine(context).all.first() }

  private fun lock() = runBlocking { quarantine.lock(file.path, file.name, Secrets.SEED_PHRASE)!! }

  @Test
  fun `a locked file is encrypted, listed after a restart, and the original is still there`() {
    lock()

    val one = all().single()
    assertEquals("wallet.txt", one.name)
    assertTrue(one.isOriginalThere && file.exists())
    assertFalse(inVault.listFiles()!!.single().readText(Charsets.ISO_8859_1).contains("secret"))
  }

  @Test
  fun `the original goes when the user says so, and only then`() = runBlocking {
    val one = lock()

    assertNull(quarantine.removeOriginal(one))

    assertFalse(file.exists())
    assertFalse(all().single().isOriginalThere)
  }

  @Test
  fun `the original stays if the locked copy is damaged`() = runBlocking {
    val one = lock()
    inVault.listFiles()!!.single().run { writeBytes(readBytes().also { it[1_000] = (it[1_000] + 1).toByte() }) }

    assertNotNull(quarantine.removeOriginal(one))

    assertTrue(file.exists())
  }

  @Test
  fun `the original stays if it has changed since then`() = runBlocking {
    val one = lock()
    file.appendText("and more")

    assertNotNull(quarantine.removeOriginal(one))

    assertTrue(file.exists())
  }

  @Test
  fun `if the user took the original away by hand, that is fine`() = runBlocking {
    val one = lock()
    file.delete()
    assertNull(quarantine.removeOriginal(one))
    assertFalse(all().single().isOriginalThere)
  }

  @Test
  fun `a file comes out again exactly as it was, and is off the list then`() = runBlocking {
    val before = file.readText()
    val one = lock()
    val place = disk.newFile("out.txt")

    assertNull(quarantine.restore(one, place.path))

    assertEquals(before, place.readText())
    assertEquals(0, all().size)
    assertEquals(0, inVault.listFiles()!!.size)
  }

  @Test
  fun `if it can't be written, the locked copy stays`() = runBlocking {
    val one = lock()
    assertNotNull(quarantine.restore(one, File(disk.root, "no/such/folder/out.txt").path))
    assertEquals(1, all().size)
    assertEquals(1, inVault.listFiles()!!.size)
  }

  @Test
  fun `deleting takes the file and its key`() = runBlocking {
    quarantine.delete(lock())
    assertEquals(0, all().size)
    assertEquals(0, inVault.listFiles()!!.size)
  }

  @Test
  fun `the same file is not locked up twice`() {
    lock()
    lock()
    assertEquals(1, all().size)
    assertEquals(1, inVault.listFiles()!!.size)
  }

  @Test
  fun `if the vault can't keep the key, nothing is promised and nothing is left behind`() = runBlocking {
    keyStore.failOnce()
    assertNull(quarantine.lock(file.path, file.name, Secrets.KEY))
    assertEquals(0, inVault.listFiles().orEmpty().size)
    assertTrue(file.exists())
  }

  @Test
  fun `a file that breaks off while it is read is not locked up`() = runBlocking {
    val broken = object : Storage by PhoneStorage(context) {
      override fun read(address: String) = object : java.io.InputStream() {
        override fun read(): Int = throw IOException("gone")
      }
    }
    assertNull(Quarantine(context, broken).lock(file.path, file.name, Secrets.KEY))
    assertEquals(0, all().size)
  }
}
