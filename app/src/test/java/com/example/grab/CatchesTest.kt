package com.example.grab

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.debug.forgetSharedFolders
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatchesTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val catches = Catches(context)
  private val folder = File(context.cacheDir, Catches.FOLDER)

  @Before fun begin() = forgetSharedFolders()

  @After fun end() = catches.dropAll()

  private fun file(name: String, text: String = "hello") = catches.place(name).apply { writeText(text) }

  @Test
  fun `two files with the same name don't get into each other's way`() {
    val one = file("letter.pdf", "one")
    val two = file("letter.pdf", "two")

    assertEquals("letter.pdf", two.name)
    assertNotEquals(one.path, two.path)
    assertEquals("one", one.readText())
  }

  @Test
  fun `a name can't lead out of the folder`() {
    for (name in listOf("../../databases/x", "a/b\\c", "..", "", "x".repeat(300), "a\u0000b\n.png")) {
      val file = catches.place(name)
      assertTrue("$name became ${file.path}", file.canonicalPath.startsWith(folder.canonicalPath + "/"))
      file.writeText("x")
    }
  }

  @Test
  fun `a picked file is copied with its name and its type`() = runBlocking {
    val uri = Uri.parse("content://files/letter.txt")
    shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream("Dear clinic".toByteArray()))

    assertNull(catches.add(uri))

    val one = catches.all.value.single()
    assertEquals("Dear clinic", one.file.readText())
    assertEquals("content", one.uri.scheme)
    assertFalse(one.isPicture)
    assertNull(one.preview(100))
  }

  @Test
  fun `a file that can't be opened says so, and leaves nothing`() = runBlocking {
    val uri = Uri.parse("content://files/broken")
    shadowOf(context.contentResolver)
      .registerInputStream(
        uri,
        object : InputStream() {
          override fun read(): Int = throw IOException("gone")
        },
      )

    assertNotNull(catches.add(uri))
    assertEquals(0, catches.all.value.size)
  }

  @Test
  fun `a picture has a small preview, and a damaged one has none`() = runBlocking {
    catches.add(Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888), "screen.png")
    val preview = catches.all.value.single().preview(100)!!
    assertTrue(preview.height in 75..150)

    catches.add(file("damaged.png"), "image/png")
    assertNull(catches.all.value.last().preview(100))
  }

  @Test
  fun `dropping throws the file away, but one that another app may still read stays for a day`() = runBlocking {
    catches.add(file("one.txt"), "text/plain")
    val one = catches.all.value.single()
    catches.drop(one)
    assertFalse(one.file.exists())

    catches.add(file("two.txt"), "text/plain")
    val two = catches.all.value.single()
    catches.release()
    catches.clean()
    assertTrue(two.file.exists())
    catches.clean(System.currentTimeMillis() + 90_000_000)
    assertFalse(two.file.exists())
  }

  @Test
  fun `what still waits above the keys is never cleaned away`() = runBlocking {
    catches.add(file("one.txt"), "text/plain")
    catches.clean(System.currentTimeMillis() + 90_000_000)

    assertTrue(catches.all.value.single().file.exists())
  }

  @Test
  fun `several files go out together, with the right to read them`() {
    catches.add(file("one.png"), "image/png")
    catches.add(file("two.jpg"), "image/jpeg")
    assertTrue(Catches.share(context, catches.all.value))

    val window = shadowOf(context).nextStartedActivity
    val send = window.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
    assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
    assertEquals("image/*", send.type)
    assertEquals(2, send.clipData!!.itemCount)
    assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertFalse("nothing to share", Catches.share(context, emptyList()))
  }

  @Test
  fun `empty words are no catch`() {
    catches.add("  \n")
    assertNull(catches.words.value)
    catches.add(" Hello ")
    assertEquals("Hello", catches.words.value)
  }
}
