package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.PickedFile
import com.example.data.PickedFile.Reading
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PickedFileTest {

  private val application = ApplicationProvider.getApplicationContext<Application>()

  /** A photo of a letter has far more pixels than an AI can use, and every one of them costs. */
  @Test
  fun `a big photo gets smaller and keeps its shape`() {
    val photo = read(jpeg(4_000, 3_000))

    assertEquals("image/jpeg", photo.type)
    assertEquals(2_000 to 1_500, photo.size())
  }

  @Test
  fun `a small picture stays as big as it is, whatever its format`() {
    val png = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).inFormat(Bitmap.CompressFormat.PNG)

    val picture = read(png)

    assertEquals("image/jpeg", picture.type)
    assertEquals(30 to 20, picture.size())
  }

  @Test
  fun `a photo that the camera saved sideways is turned upright`() {
    assertEquals(20 to 30, read(jpeg(30, 20).withNote(turn = 6)).size())
  }

  @Test
  fun `what is neither a PDF nor a picture, too big or gone is refused in plain words`() {
    assertTrue("PDF files and pictures" in problem("PK a zip file".toByteArray()))
    assertTrue("PDF files and pictures" in problem(ByteArray(0)))
    assertTrue("too big" in problem("%PDF".toByteArray() + ByteArray(14 * 1024 * 1024)))

    val gone = Uri.parse("content://files/gone")
    shadowOf(application.contentResolver).registerInputStreamSupplier(gone) { throw IOException("gone") }
    assertTrue("could not open" in (read(gone) as Reading.Problem).message)
  }

  private fun read(content: ByteArray) = (read(uriOf(content)) as Reading.Done).file

  private fun problem(content: ByteArray) = (read(uriOf(content)) as Reading.Problem).message

  private fun read(uri: Uri) = runBlocking { PickedFile.read(application, uri) }

  private fun uriOf(content: ByteArray) =
    Uri.parse("content://files/picked").also { shadowOf(application.contentResolver).registerInputStreamSupplier(it) { content.inputStream() } }

  private fun PickedFile.size(): Pair<Int, Int> {
    val bytes = Base64.decode(inBase64(), Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size).let { it.width to it.height }
  }

  private fun jpeg(width: Int, height: Int) =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }.inFormat(Bitmap.CompressFormat.JPEG)

  private fun Bitmap.inFormat(format: Bitmap.CompressFormat) =
    ByteArrayOutputStream().also { compress(format, 80, it) }.toByteArray()

  /** Adds the camera's note about how to turn the picture, right behind the start of the file. */
  private fun ByteArray.withNote(turn: Int): ByteArray {
    val tiff = "MM".toByteArray() + bytes(0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, turn, 0, 0, 0, 0, 0, 0)
    val note = "Exif".toByteArray() + bytes(0, 0) + tiff
    return copyOf(2) + bytes(0xFF, 0xE1, 0, note.size + 2) + note + copyOfRange(2, size)
  }

  private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
