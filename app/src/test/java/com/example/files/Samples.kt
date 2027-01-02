package com.example.files

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Puts numbers, texts and arrays in a row. */
fun bytes(vararg parts: Any): ByteArray = ByteArrayOutputStream().apply {
  for (part in parts) when (part) {
    is Int -> write(part)
    is String -> write(part.toByteArray())
    is ByteArray -> write(part)
  }
}.toByteArray()

/** Small but real files. */
object Samples {
  private fun int(number: Long) = ByteBuffer.allocate(4).putInt(number.toInt()).array()

  private fun box(type: String, content: ByteArray, size: Long = content.size + 8L) = bytes(int(size), type, content)

  fun ftyp(brand: String, vararg others: String) = box("ftyp", bytes(brand, 0, 0, 0, 1, *others))

  /** An MP4 with these tracks. [gap] is how much picture and sound lies in front of its table of contents. */
  fun movie(brand: String, vararg tracks: String, made: Long? = null, gap: Int = 0): ByteArray {
    val seconds = if (made == null) 0 else made + 2_082_844_800
    val mvhd = box("mvhd", bytes(0, 0, 0, 0, int(seconds), int(seconds), ByteArray(88)))
    val traks = tracks.map { box("trak", bytes(box("tkhd", ByteArray(84)), box("mdia", bytes(box("mdhd", ByteArray(24)), box("hdlr", bytes(ByteArray(8), it, ByteArray(13))))))) }
    val moov = box("moov", bytes(mvhd, *traks.toTypedArray()))
    val mdat = if (gap in 1..10_000_000) box("mdat", ByteArray(gap)) else if (gap > 0) box("mdat", ByteArray(0), gap.toLong()) else ByteArray(0)
    return bytes(ftyp(brand, "mp41"), mdat, moov)
  }

  /** A black picture that Android can open. */
  fun png(width: Int, height: Int): ByteArray {
    fun chunk(type: String, content: ByteArray) = bytes(int(content.size.toLong()), type, content, int(CRC32().apply { update(type.toByteArray()); update(content) }.value))
    val raw = ByteArray((width + 1) * height)
    val packed = ByteArray(raw.size / 100 + 1_000)
    val size = Deflater().run { setInput(raw); finish(); deflate(packed) }
    return bytes(0x89, "PNG\r\n", 0x1A, "\n", chunk("IHDR", bytes(int(width.toLong()), int(height.toLong()), 8, 0, 0, 0, 0)), chunk("IDAT", packed.copyOf(size)), chunk("IEND", ByteArray(0)))
  }

  /** The beginning of a JPEG. With a [camera], it has the notes of a camera in it. */
  fun jpeg(camera: String? = null, taken: String? = null, width: Int = 400, height: Int = 300): ByteArray {
    val exif = if (camera == null && taken == null) ByteArray(0) else exif(camera ?: "", taken ?: "").let { bytes(0xFF, 0xE1, (it.size + 2) shr 8, (it.size + 2) and 0xFF, it) }
    val size = bytes(0xFF, 0xC0, 0, 11, 8, height shr 8, height and 0xFF, width shr 8, width and 0xFF, 1, 1, 0x11, 0)
    return bytes(0xFF, 0xD8, exif, size, 0xFF, 0xDA, 0, 8, 1, 1, 0, 0, 63, 0, 0x55, 0xFF, 0xD9)
  }

  private fun exif(camera: String, taken: String): ByteArray {
    val name = camera.toByteArray() + 0
    val time = taken.toByteArray() + 0
    val first = 8 + 2 + 2 * 12 + 4
    val detail = first + name.size
    fun entry(tag: Int, type: Int, count: Int, value: Int) = ByteBuffer.allocate(12).putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(value).array()
    return bytes(
      "Exif", 0, 0, "MM", 0, 42, int(8),
      0, 2, entry(0x010F, 2, name.size, first), entry(0x8769, 4, 1, detail), int(0), name,
      0, 1, entry(0x9003, 2, time.size, detail + 2 + 12 + 4), int(0), time,
    )
  }

  fun wav() = bytes("RIFF", 36, 0, 0, 0, "WAVEfmt ", 16, 0, 0, 0, 1, 0, 1, 0, 0xC0, 0x5D, 0, 0, 0x80, 0xBB, 0, 0, 2, 0, 16, 0, "data", 0, 0, 0, 0)

  /** Two frames without any tag in front: 128 kbit/s, 44.1 kHz. */
  fun mp3() = bytes(0xFF, 0xFB, 0x90, 0x00, ByteArray(413), 0xFF, 0xFB, 0x90, 0x00, ByteArray(413))

  fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
    ZipOutputStream(out).use { zip ->
      for ((name, text) in entries) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray())
      }
    }
  }.toByteArray()

  fun docx(vararg paragraphs: String) = zip(
    "[Content_Types].xml" to "<Types/>",
    "word/document.xml" to "<w:document><w:body>${paragraphs.joinToString("") { "<w:p><w:r><w:t>$it</w:t></w:r></w:p>" }}</w:body></w:document>",
  )
}
