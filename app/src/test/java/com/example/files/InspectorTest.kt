package com.example.files

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.grab.TextReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class InspectorTest {

  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val disk = TemporaryFolder()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val storage = PhoneStorage(context)
  private val now = time(2027, 1, 31)

  /** What the phone reads in every picture, and in every PDF. */
  private var inPictures: String? = ""
  private var inPdfs: String? = ""

  private val inspector = Inspector(context, storage, Words(context, storage, TextReader { inPictures }, PdfReader { inPdfs }), screens = setOf(1080 to 2400, 2076 to 2152)) { now }

  private fun time(year: Int, month: Int, day: Int) = Calendar.getInstance().apply { clear(); set(year, month - 1, day, 12, 0) }.timeInMillis

  private fun file(name: String, bytes: ByteArray, changed: Long = time(2026, 12, 24)) = File(disk.root, name).apply {
    parentFile!!.mkdirs()
    writeBytes(bytes)
    setLastModified(changed)
  }

  private fun found(name: String, bytes: ByteArray, changed: Long = time(2026, 12, 24)) = runBlocking { inspector.look(file(name, bytes, changed).path, Rules(Projects.BUILT_IN)) }

  private fun look(name: String, bytes: ByteArray, changed: Long = time(2026, 12, 24)) = found(name, bytes, changed)!!.item

  // --- Kinds ---

  @Test
  fun `a screenshot is told from a photo by its name, its folder or the size of the screen`() {
    assertEquals(FileKind.Screenshots, look("Screenshot_20270102-101500.png", Samples.png(30, 30)).kind)
    assertEquals(FileKind.Screenshots, look("screen shot 3.jpg", Samples.jpeg()).kind)
    assertEquals(FileKind.Screenshots, look("Pictures/Screenshots/1000012.png", Samples.png(30, 30)).kind)
    assertEquals(FileKind.Screenshots, look("1000012.png", Samples.png(1080, 2400)).kind)
    assertEquals("turned", FileKind.Screenshots, look("1000013.png", Samples.png(2152, 2076)).kind)
    assertEquals(FileKind.Photos, look("1000014.png", Samples.png(1024, 1024)).kind)
    assertEquals(FileKind.Photos, look("holiday.jpg", Samples.jpeg()).kind)
  }

  @Test
  fun `a picture with the notes of a camera is a photo, whatever its size and name say`() {
    assertEquals(FileKind.Photos, look("photo.jpg", Samples.jpeg(camera = "Google", width = 1080, height = 2400)).kind)
    assertEquals(FileKind.Photos, look("photo of a screenshot.jpg", Samples.jpeg(camera = "Google")).kind)
  }

  @Test
  fun `a lying file goes where it belongs, with the right name`() {
    val item = look("letter.pdf", Samples.png(40, 40))
    assertEquals(FileKind.Photos, item.kind)
    assertEquals("letter.png", item.newName)
    assertEquals("This is a PNG picture, not a PDF. I gave the copy the right ending.", item.notes.first())
  }

  @Test
  fun `empty and damaged files are shown and not sorted away`() {
    val empty = look("empty.pdf", ByteArray(0))
    assertEquals(FileKind.Other to null, empty.kind to empty.project)
    assertTrue("This file is empty." in empty.notes)
    assertEquals("empty.pdf", empty.newName)
  }

  @Test
  fun `a file that is gone is no file`() = runBlocking {
    assertNull(inspector.look(File(disk.root, "gone.pdf").path, Rules(Projects.BUILT_IN)))
    assertNull("nor is a folder", inspector.look(disk.newFolder("folder").path, Rules(Projects.BUILT_IN)))
  }

  // --- Days ---

  @Test
  fun `the day is the one of the camera, then the one in the name, then the one of the file`() {
    assertEquals("2026-08-09", look("IMG_20270102.jpg", Samples.jpeg(camera = "Google", taken = "2026:08:09 10:11:12")).date)
    assertEquals("2026-05-06", look("VID_20270102.mp4", Samples.movie("isom", "vide", made = time(2026, 5, 6) / 1_000)).date)
    assertEquals("2027-01-02", look("IMG_20270102.jpg", Samples.jpeg()).date)
    assertEquals("2026-12-24", look("letter.txt", bytes("Hello there")).date)
  }

  @Test
  fun `without any day it is today, and the user hears about it`() {
    val item = look("letter.txt", bytes("Hello there"), changed = 0)
    assertEquals("2027-01-31", item.date)
    assertTrue("I don't know its day, so I took today." in item.notes)
  }

  // --- Words ---

  @Test
  fun `the words in pictures, PDFs and documents are read`() {
    inPictures = "BIGFOOT TEES OFF"
    inPdfs = "Social Security Administration"
    assertEquals("Crew Golf", look("1.png", Samples.png(40, 40)).project)
    assertEquals("SSA", look("2.pdf", bytes("%PDF-1.4")).project)
    assertEquals("Aflac", look("3.docx", Samples.docx("Dear member,", "your Af", "lac &amp; more", "<w:t>A</w:t><w:t>flac</w:t> claim")).project)
    assertEquals("Dinosaur", look("4.txt", bytes("A triceratops walks by.")).project)
    assertEquals("Travelers", look("5.odt", Samples.zip("mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to "<text:p>Travelers</text:p><text:p>Insurance</text:p>")).project)
    assertEquals("the names in an archive", "Medical", look("6.zip", Samples.zip("papers/mri results.pdf" to "x")).project)
  }

  @Test
  fun `a render with a private paper in the picture is private`() {
    inPictures = "Patient name: Jane Sample"
    val item = look("viking_04.png", Samples.png(40, 40))
    assertEquals("Medical" to true, item.project to item.isPrivate)
  }

  @Test
  fun `what could not be read is said, and its name still counts`() {
    inPdfs = null
    val item = look("aflac.pdf", bytes("%PDF-1.4"))
    assertEquals("Aflac", item.project)
    assertTrue("I could not read what is in it." in item.notes)
  }

  @Test
  fun `videos and music go by their name alone`() {
    val item = look("dinosaur widescreen.mp4", Samples.movie("isom", "vide"))
    assertEquals("Dinosaur" to emptyList<String>(), item.project to item.notes)
  }

  @Test
  fun `a secret is found in a picture, a document and a name`() {
    inPictures = "my key\nsk-ant-api03-abcdEFGH12345678"
    assertEquals(Secrets.KEY, look("raccoon.png", Samples.png(40, 40)).secret)
    assertEquals(Secrets.KEY, look("a.docx", Samples.docx("pst_abcdefgh12345")).secret)
    assertEquals(Secrets.PRIVATE_KEY, look("server.pem", bytes("-----BEGIN PRIVATE KEY-----\nMIIE")).secret)
    assertEquals(Secrets.KEY, look("ghp_abcdefghijklmnop1234.txt", bytes("x y z")).secret)
    assertNull(look("b.docx", Samples.docx("nothing to see")).secret)
  }

  /** A few kilobytes that unpack to gigabytes. */
  @Test
  fun `a zip bomb is not unpacked to its end`() {
    val bomb = Samples.zip("[Content_Types].xml" to "x", "word/document.xml" to "a".repeat(100), "word/media/big.bin" to "0".repeat(90_000_000))
    val start = System.nanoTime()
    look("bomb.docx", bomb)
    assertTrue((System.nanoTime() - start) / 1_000_000 < 15_000)
  }

  @Test
  fun `broken documents are no crash`() {
    val docx = Samples.docx("Aflac")
    for (size in listOf(10, 60, docx.size / 2, docx.size - 5)) look("cut$size.docx", docx.copyOf(size))
    look("a.gz", ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(1) } }.toByteArray())
    look("cut.jpg", Samples.jpeg(camera = "Google", taken = "2026:08:09 10:11:12").copyOf(60))
  }

  @Test
  fun `the excerpt for a brain is short`() {
    assertEquals(300, found("long.txt", bytes("word ".repeat(1_000)))!!.excerpt!!.length)
    assertFalse(found("two.txt", bytes("a\n\n\nb"))!!.excerpt!!.contains('\n'))
  }
}
