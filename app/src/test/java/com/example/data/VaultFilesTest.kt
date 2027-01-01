package com.example.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultFilesTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val files = VaultFiles(context)
  private val disk = File(context.filesDir, "vault_files")
  private val sound = ByteArray(150_000) { (it * 31 % 251).toByte() }

  private fun read(name: String, key: ByteArray) = ByteArrayOutputStream().also { out -> files.read(name, key, out::write) }.toByteArray()

  private fun save(name: String, bytes: ByteArray = sound) = files.newKey().also { key -> files.Writer(name, key).use { file -> bytes.toList().chunked(7_001).forEach { file.write(it.toByteArray()) } } }

  @Test
  fun `what goes in comes out again, whatever its size`() {
    for (size in listOf(0, 1, 65_535, 65_536, 65_537, 150_000)) {
      val part = sound.copyOf(size)
      assertArrayEquals("$size", part, read("memo", save("memo", part)))
    }
  }

  @Test
  fun `on the disk there is nothing to read`() {
    save("memo", "the quick brown fox jumps over the lazy dog".repeat(50).toByteArray())

    assertFalse("quick brown fox" in File(disk, "memo").readText(Charsets.ISO_8859_1))
  }

  @Test
  fun `the wrong key and a changed file are noticed`() {
    val key = save("memo")
    assertThrows(IOException::class.java) { read("memo", files.newKey()) }

    val file = File(disk, "memo")
    val bytes = file.readBytes()
    file.writeBytes(bytes.copyOf().also { it[1_000] = (it[1_000] + 1).toByte() })
    assertThrows(IOException::class.java) { read("memo", key) }

    // Two pieces of the same length that have changed places.
    val piece = 4 + 65_536 + 16
    file.writeBytes(bytes.copyOfRange(piece, piece * 2) + bytes.copyOfRange(0, piece) + bytes.copyOfRange(piece * 2, bytes.size))
    assertThrows(IOException::class.java) { read("memo", key) }
  }

  @Test
  fun `a file that was cut off can be read up to there`() {
    val key = save("memo")
    val file = File(disk, "memo")
    file.writeBytes(file.readBytes().copyOf(100_000))

    assertArrayEquals(sound.copyOf(65_536), read("memo", key))
  }

  @Test
  fun `no name leads out of the folder`() {
    assertThrows(IllegalArgumentException::class.java) { files.delete("../databases/ronin") }
    assertThrows(IllegalArgumentException::class.java) { files.Writer("a/b", files.newKey()) }
  }

  @Test
  fun `forgotten files go, known ones stay, and Code Red takes all of them`() {
    save("one")
    save("two")
    files.deleteAllBut(setOf("one"))
    assertEquals(listOf("one"), disk.list()!!.toList())
    assertTrue(files.length("one") > sound.size)

    files.eraseAll()
    assertFalse(disk.exists())
  }
}
