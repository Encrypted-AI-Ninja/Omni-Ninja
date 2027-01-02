package com.example.files

import com.example.files.FileKind.Archives
import com.example.files.FileKind.Audio
import com.example.files.FileKind.Documents
import com.example.files.FileKind.Other
import com.example.files.FileKind.Photos
import com.example.files.FileKind.Videos
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignaturesTest {

  private fun look(bytes: ByteArray, name: String = "file") = Signatures.look(name) { bytes.inputStream() }

  @Test
  fun `every kind of file is known by its first bytes, whatever it is called`() {
    val all = mapOf(
      Samples.png(100, 50) to Format.Png,
      Samples.jpeg() to Format.Jpeg,
      bytes("GIF89a", 1, 0, 1, 0) to Format.Gif,
      bytes("RIFF", 20, 0, 0, 0, "WEBPVP8 ") to Format.WebP,
      Samples.ftyp("heic", "mif1") to Format.Heic,
      Samples.ftyp("mif1", "heic") to Format.Heic,
      Samples.ftyp("avif", "mif1") to Format.Avif,
      Samples.ftyp("mif1", "avif") to Format.Avif,
      Samples.ftyp("qt  ") to Format.Mov,
      Samples.ftyp("3gp4") to Format.ThreeGp,
      Samples.ftyp("M4A ") to Format.M4a,
      Samples.movie("isom", "vide", "soun") to Format.Mp4,
      bytes(0x1A, 0x45, 0xDF, 0xA3, 0x93, 0x42, 0x82, 0x88, "matroska") to Format.Matroska,
      bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x82, 0x84, "webm") to Format.WebM,
      bytes("RIFF", 20, 0, 0, 0, "AVI LIST") to Format.Avi,
      Samples.wav() to Format.Wav,
      bytes("ID3", 3, 0, 0, 0, 0, 0, 0) to Format.Mp3,
      Samples.mp3() to Format.Mp3,
      bytes(0xFF, 0xF1, 0x50, 0x80, 0, 0, 0, 0) to Format.Aac,
      bytes("OggS", 0, 2, ByteArray(20), "\u0001vorbis") to Format.Ogg,
      bytes("fLaC", 0, 0, 0, 34) to Format.Flac,
      bytes("#!AMR\n", 4) to Format.Amr,
      bytes("%PDF-1.7\n") to Format.Pdf,
      bytes("\r\n\r\n%PDF-1.4\n") to Format.Pdf,
      Samples.zip("[Content_Types].xml" to "x", "word/document.xml" to "x") to Format.Docx,
      Samples.zip("[Content_Types].xml" to "x", "_rels/.rels" to "x", "xl/workbook.xml" to "x") to Format.Xlsx,
      Samples.zip("[Content_Types].xml" to "x", "ppt/presentation.xml" to "x") to Format.Pptx,
      Samples.zip("mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to "x") to Format.Odt,
      Samples.zip("mimetype" to "application/epub+zip") to Format.Epub,
      Samples.zip("classes.dex" to "x", "AndroidManifest.xml" to "x") to Format.Apk,
      Samples.zip("holiday/beach.jpg" to "x") to Format.Zip,
      bytes("PK", 5, 6, ByteArray(18)) to Format.Zip,
      bytes("7z", 0xBC, 0xAF, 0x27, 0x1C) to Format.SevenZip,
      bytes("Rar!", 0x1A, 7, 0) to Format.Rar,
      bytes("{\\rtf1 Hello}") to Format.Rtf,
      bytes("  <!DOCTYPE html><html>") to Format.Html,
      bytes("{\"name\": \"squirrel\", \"holes\": [1, 2]}") to Format.Json,
      bytes("date,place,holes\n2027-01-02,Hill,18\n2027-01-03,Lake,9\n") to Format.Csv,
      bytes("<?xml version=\"1.0\"?>\n<svg width=\"4\">") to Format.Svg,
      bytes("Dear Sir or Madam,\nthis is a letter.") to Format.Text,
    )
    for ((sample, format) in all) assertEquals(format, look(sample).format)
  }

  @Test
  fun `each kind of file has its own place`() {
    assertEquals(
      mapOf(
        Photos to listOf("Png", "Jpeg", "Gif", "WebP", "Heic", "Avif", "Bmp", "Tiff", "Svg"),
        Videos to listOf("Mp4", "Mov", "ThreeGp", "Matroska", "WebM", "Avi"),
        Audio to listOf("Wav", "Mp3", "M4a", "Ogg", "Flac", "Aac", "Amr", "Midi"),
        Documents to listOf("Pdf", "Docx", "Xlsx", "Pptx", "Odt", "Ods", "Odp", "Epub", "OldOffice", "Rtf", "Html", "Json", "Csv", "Text"),
        Archives to listOf("Zip", "Apk", "SevenZip", "Rar", "Gzip", "Tar"),
      ),
      Format.entries.groupBy({ it.kind }, { it.name }),
    )
  }

  @Test
  fun `a lying extension is caught and corrected`() {
    fun corrected(name: String, bytes: ByteArray) = look(bytes, name).nameFor(name)

    assertEquals("claim letter.png", corrected("claim letter.pdf", Samples.png(10, 10)))
    assertEquals("holiday.jpg", corrected("holiday.PNG", Samples.jpeg()))
    assertEquals("song.wav", corrected("song.mp3", Samples.wav()))
    assertEquals("a download that failed", "statement.html", corrected("statement.pdf", bytes("<html><body>Please log in</body></html>")))
    assertEquals("an app in disguise", "photo.jpg.apk", corrected("photo.jpg.zip", Samples.zip("AndroidManifest.xml" to "x", "classes.dex" to "x")))
    assertEquals("a letter in a plain zip's name", "letter.docx", corrected("letter.zip", Samples.zip("[Content_Types].xml" to "x", "word/document.xml" to "x")))
  }

  @Test
  fun `a name without a real extension gets one`() {
    fun corrected(name: String, bytes: ByteArray) = look(bytes, name).nameFor(name)

    assertEquals("scan.png", corrected("scan", Samples.png(10, 10)))
    assertEquals("scan.png", corrected("scan.bin", Samples.png(10, 10)))
    assertEquals("scan.png", corrected("scan.crdownload", Samples.png(10, 10)))
    assertEquals("Invoice No. 5.pdf", corrected("Invoice No. 5", bytes("%PDF-1.7")))
    assertEquals("notes.txt", corrected("notes", bytes("Buy nuts for the squirrel.")))
  }

  @Test
  fun `an honest extension stays as it is`() {
    fun corrected(name: String, bytes: ByteArray) = look(bytes, name).nameFor(name)

    for ((name, bytes) in listOf(
      "holiday.JPEG" to Samples.jpeg(),
      "letter.docm" to Samples.zip("[Content_Types].xml" to "x", "word/document.xml" to "x"),
      "main.kt" to bytes("fun main() = println(\"hello\")"),
      "settings.txt" to bytes("{\"a\": 1}"),
      "comic.cbz" to Samples.zip("1.jpg" to "x"),
      "drawing.kra" to Samples.zip("mimetype" to "application/x-krita"),
      "table.tsv" to bytes("a\tb\n1\t2\n"),
      "old letter.doc" to bytes(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1),
      "what.is.this" to ByteArray(40) { (it * 37 + 128).toByte() },
    )) assertEquals(name, corrected(name, bytes))
  }

  @Test
  fun `only a lie is reported`() {
    assertNull(look(Samples.jpeg(), "holiday.jpg").trouble("holiday.jpg"))
    assertEquals("This is a PNG picture, not a PDF. I gave the copy the right ending.", look(Samples.png(1, 1), "letter.pdf").trouble("letter.pdf"))
    assertEquals("It had no ending. I gave the copy .png.", look(Samples.png(1, 1), "scan").trouble("scan"))
  }

  @Test
  fun `empty, cut off and damaged files are never taken for what they say`() {
    for ((name, bytes) in listOf(
      "empty.jpg" to ByteArray(0),
      "cut.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
      "cut.mp4" to bytes(0, 0, 0, 0x18, "fty"),
      "damaged.pdf" to ByteArray(500) { (it * 31 + 200).toByte() },
    )) {
      val look = look(bytes, name)
      assertNull(name, look.format)
      assertEquals(name, Other, look.kind)
      assertEquals("nothing is renamed on a guess", name, look.nameFor(name))
      assertTrue(name, look.trouble(name)!!.isNotEmpty())
    }
    assertEquals("This file is empty.", look(ByteArray(0), "empty.jpg").trouble("empty.jpg"))
    assertEquals("It calls itself a PNG picture, but it is not one. It may be damaged.", look(byteArrayOf(0x89.toByte(), 0x50), "cut.png").trouble("cut.png"))
  }

  @Test
  fun `a zip that is cut off in the middle is still a zip, and not a crash`() {
    val whole = Samples.zip("[Content_Types].xml" to "x".repeat(5_000), "word/document.xml" to (1..3_000).joinToString())

    assertEquals(Format.Docx, look(whole.copyOf(whole.size / 2), "a.docx").format)
    assertEquals(Format.Zip, look(whole.copyOf(40), "a.docx").format)
    assertEquals("the name is kept, because nothing speaks against it", "a.docx", look(whole.copyOf(40), "a.docx").nameFor("a.docx"))
  }

  /** Phones write their voice recordings with the same first bytes as their videos. */
  @Test
  fun `a recording without a picture is audio, even if its first bytes look like a video`() {
    assertEquals(Format.M4a, look(Samples.movie("isom", "soun"), "Recording 3.m4a").format)
    assertEquals(Format.M4a, look(Samples.movie("mp42", "soun", gap = 300_000), "Recording 3.m4a").format)
    assertEquals(Format.Mp4, look(Samples.movie("mp42", "vide", "soun", gap = 300_000), "VID_1.mp4").format)
  }

  @Test
  fun `where the tracks can't be reached, the name decides between a video and a recording`() {
    val cut = Samples.movie("isom", "soun").copyOf(40)

    assertEquals(Format.M4a, look(cut, "Recording.m4a").format)
    assertEquals(Format.Mp4, look(cut, "clip.mp4").format)
  }

  @Test
  fun `a movie knows when it was made`() {
    assertEquals(1_800_000_000_000, look(Samples.movie("isom", "vide", made = 1_800_000_000), "a.mp4").made)
    assertNull("many apps write nothing there", look(Samples.movie("isom", "vide", made = null), "a.mp4").made)
  }

  /** Sixty large videos would otherwise be read twice. */
  @Test
  fun `no more than the beginning is read from a large file that can't be skipped`() {
    val stream = Endless(Samples.movie("isom", "vide", gap = 2_000_000_000).copyOf(100))

    Signatures.look("big.mp4") { stream }

    assertTrue("${stream.count} bytes", stream.count < 2_000_000)
  }

  @Test
  fun `a file that can't be opened in the middle of reading counts as unknown`() {
    val broken = object : InputStream() {
      override fun read(): Int = throw java.io.IOException("gone")
    }

    assertNull(Signatures.look("a.png") { broken }.format)
  }

  @Test
  fun `text in other alphabets is text, and random bytes are not`() {
    assertEquals(Format.Text, look(bytes("Привет, мир. 你好。 ¿Qué tal?")).format)
    assertEquals(Format.Text, look(bytes(0xFF, 0xFE, "H", 0, "i", 0, "!", 0)).format)
    val long = "é".repeat(50_000).toByteArray()
    assertEquals("cut in the middle of a letter", Format.Text, look(byteArrayOf('a'.code.toByte()) + long).format)
    assertNull(look(ByteArray(300) { (it * 91 + 7).toByte() }).format)
  }

  /** A stream that never ends and can't be skipped, like one from a cloud. */
  private class Endless(private val start: ByteArray) : InputStream() {
    var count = 0L

    override fun read(): Int = (if (count < start.size) start[count.toInt()].toInt() and 0xFF else 0).also { count++ }

    override fun skip(n: Long): Long = super.skip(n)
  }
}
