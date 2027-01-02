package com.example.files

import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * The first wall: what a file is, by its first bytes. What it calls itself counts only where the bytes leave it open.
 *
 * @property format null if the bytes are of no kind that is known here
 * @property made when a video was made, in milliseconds, if that stands in it
 * @property isCut true if the file ends before it should
 */
class Signature(val format: Format?, val made: Long? = null, private val isEmpty: Boolean = false, private val isCut: Boolean = false) {
    val kind: FileKind get() = format?.kind ?: FileKind.Other

    /** The name for the copy: the same one, with a wrong ending corrected. */
    fun nameFor(name: String): String {
        val format = format ?: return name
        val extension = extensionOf(name)
        val claimed = Format.claimedBy(extension)
        return when {
            extension.lowercase() in format.extensions -> name
            extension.isEmpty() -> "$name.${format.extensions[0]}"
            extension.lowercase() in JUNK -> name.dropLast(extension.length) + format.extensions[0]
            claimed == null -> if (format.isLoose) name else "$name.${format.extensions[0]}"
            isCut && claimed.isZip && format == Format.Zip -> name
            claimed.isText && format.isText -> name
            // With a password, the newer office programs also write into the old container.
            format == Format.OldOffice && claimed in setOf(Format.Docx, Format.Xlsx, Format.Pptx) -> name
            else -> name.dropLast(extension.length) + format.extensions[0]
        }
    }

    /** What the user should know about a file with this name, or null if all is well. */
    fun trouble(name: String): String? {
        val extension = extensionOf(name)
        val claimed = Format.claimedBy(extension)
        return when {
            isEmpty -> "This file is empty."
            format == null && claimed != null -> "It calls itself ${claimed.label}, but it is not one. It may be damaged."
            format == null -> "I don't know this kind of file."
            isCut && claimed != null && claimed != format && nameFor(name) == name -> "It calls itself ${claimed.label}, but I only found the beginning of ${format.label}. It may be damaged."
            nameFor(name) == name -> null
            claimed == null -> "It had no ending. I gave the copy .${extensionOf(nameFor(name))}."
            else -> "This is ${format.label}, not ${claimed.label}. I gave the copy the right ending."
        }
    }

    private companion object {
        /** Endings that say nothing. */
        val JUNK = setOf("bin", "tmp", "temp", "dat", "file", "unknown", "download", "crdownload", "part")
    }
}

/** Knows files by their first bytes. */
object Signatures {
    /** How much is read from the beginning, in bytes. */
    private const val HEAD = 8 * 1024

    /** How much is read at most to look into a file whose stream can't jump, such as one that comes from a cloud. */
    private const val PATIENCE = 1024L * 1024

    /** @param open opens the file from its beginning, as often as needed */
    fun look(name: String, open: () -> InputStream): Signature = try {
        val head = open().use { it.upTo(HEAD) }
        val claimed = Format.claimedBy(extensionOf(name))
        when (val first = first(head)) {
            null -> Signature(textOf(head, claimed), isEmpty = head.isEmpty())
            Format.Zip -> insideZip(open)
            Format.Mp4 -> insideMovie(open, claimed)
            else -> Signature(first)
        }
    } catch (_: IOException) {
        Signature(null)
    } catch (_: SecurityException) {
        Signature(null)
    }

    /** True if files of this name can't be made smaller. */
    fun isPacked(name: String) = Format.claimedBy(extensionOf(name))?.let { it.kind in setOf(FileKind.Photos, FileKind.Videos, FileKind.Audio, FileKind.Archives) && it !in setOf(Format.Bmp, Format.Svg, Format.Wav) } == true

    private fun first(head: ByteArray): Format? = when {
        head.starts(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n') -> Format.Png
        head.starts(0xFF, 0xD8, 0xFF) -> Format.Jpeg
        head.says("GIF87a") || head.says("GIF89a") -> Format.Gif
        head.says("RIFF") && head.says("WEBP", 8) -> Format.WebP
        head.says("RIFF") && head.says("WAVE", 8) -> Format.Wav
        head.says("RIFF") && head.says("AVI ", 8) -> Format.Avi
        head.says("ftyp", 4) -> movie(head)
        head.starts(0x1A, 0x45, 0xDF, 0xA3) -> if (String(head, 0, minOf(head.size, 64), Charsets.ISO_8859_1).contains("webm")) Format.WebM else Format.Matroska
        head.says("OggS") -> Format.Ogg
        head.says("fLaC") -> Format.Flac
        head.says("#!AMR") -> Format.Amr
        head.says("MThd") -> Format.Midi
        head.says("ID3") || isMp3(head) -> Format.Mp3
        head.size > 3 && head[0].toInt() == -1 && (head[1].toInt() and 0xF6) == 0xF0 && (head[2].toInt() and 0x3C) shr 2 < 13 -> Format.Aac
        String(head, 0, minOf(head.size, 1024), Charsets.ISO_8859_1).contains("%PDF-") -> Format.Pdf
        head.starts('P', 'K', 3, 4) || head.starts('P', 'K', 5, 6) -> Format.Zip
        head.starts('7', 'z', 0xBC, 0xAF, 0x27, 0x1C) -> Format.SevenZip
        head.starts('R', 'a', 'r', '!', 0x1A, 7) -> Format.Rar
        head.starts(0x1F, 0x8B, 8) -> Format.Gzip
        head.says("ustar", 257) -> Format.Tar
        head.starts(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) -> Format.OldOffice
        head.says("{\\rtf") -> Format.Rtf
        head.starts('I', 'I', 42, 0) || head.starts('M', 'M', 0, 42) -> Format.Tiff
        head.says("BM") && head.size > 13 && (6..9).all { head[it].toInt() == 0 } -> Format.Bmp
        else -> null
    }

    /** Pictures, sounds and videos of this family tell them apart by four letters, the brand. */
    private fun movie(head: ByteArray): Format? {
        val size = ByteBuffer.wrap(head).int
        if (head.size < 12 || size < 16) return null
        val brands = (listOf(8) + (16 until minOf(size, head.size - 3) step 4)).map { String(head, it, 4, Charsets.ISO_8859_1) }
        return when {
            brands[0] in HEIC_BRANDS || brands[0] in GENERAL_PICTURES && brands.any { it in HEIC_BRANDS } && brands.none { it in AVIF_BRANDS } -> Format.Heic
            brands[0] in AVIF_BRANDS || brands[0] in GENERAL_PICTURES && brands.any { it in AVIF_BRANDS } -> Format.Avif
            brands[0] in GENERAL_PICTURES -> Format.Heic
            brands[0] == "qt  " -> Format.Mov
            brands[0].startsWith("3g") -> Format.ThreeGp
            brands[0].startsWith("M4A") || brands[0].startsWith("M4B") || brands[0].startsWith("M4P") -> Format.M4a
            else -> Format.Mp4
        }
    }

    private val HEIC_BRANDS = setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "hevm", "hevs")
    private val AVIF_BRANDS = setOf("avif", "avis")
    private val GENERAL_PICTURES = setOf("mif1", "msf1", "miaf")

    /** Kilobits in a second, for the third layer: MPEG 1, then MPEG 2. */
    private val RATES = listOf(
        listOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320),
        listOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160),
    )
    private val HERTZ = listOf(44_100, 48_000, 32_000)

    /** An MP3 without a note in front starts with sound right away. Two bytes look like it by chance, so the next frame has to fit, too. */
    private fun isMp3(head: ByteArray, at: Int = 0, more: Boolean = true): Boolean {
        if (head.size < at + 4 || head[at].toInt() != -1) return false
        val (b, c) = head[at + 1].toInt() and 0xFF to (head[at + 2].toInt() and 0xFF)
        val version = b shr 3 and 3
        if (b and 0xE0 != 0xE0 || version == 1 || b shr 1 and 3 != 1 || c shr 4 !in 1..14 || c shr 2 and 3 == 3) return false
        val isFirst = version == 3
        val hertz = HERTZ[c shr 2 and 3] / (if (isFirst) 1 else if (version == 2) 2 else 4)
        val length = (if (isFirst) 144 else 72) * RATES[if (isFirst) 0 else 1][c shr 4] * 1_000 / hertz + (c shr 1 and 1)
        val next = at + length
        return !more || next + 4 > head.size || isMp3(head, next, more = false)
    }

    private fun insideZip(open: () -> InputStream): Signature {
        val names = mutableSetOf<String>()
        var isCut = false
        var left = PATIENCE * 4
        open().use { stream ->
            val zip = ZipInputStream(stream)
            val buffer = ByteArray(16 * 1024)
            try {
                while (left > 0 && names.size < 500) {
                    val entry = zip.nextEntry ?: break
                    names += entry.name
                    if (entry.name == "mimetype") {
                        val type = zip.upTo(100).decodeToString().trim()
                        MIMES.entries.find { type.startsWith(it.key) }?.let { return Signature(it.value) }
                    }
                    formatOf(names)?.let { return Signature(it) }
                    while (left > 0) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        left -= count
                    }
                }
            } catch (_: ZipException) {
                isCut = true
            } catch (_: IOException) {
                isCut = true
            } catch (_: IllegalArgumentException) {
                isCut = true // A name in it is no text.
            }
        }
        return Signature(Format.Zip, isCut = isCut)
    }

    private val MIMES = mapOf(
        "application/vnd.oasis.opendocument.text" to Format.Odt,
        "application/vnd.oasis.opendocument.spreadsheet" to Format.Ods,
        "application/vnd.oasis.opendocument.presentation" to Format.Odp,
        "application/epub+zip" to Format.Epub,
    )

    private fun formatOf(names: Set<String>): Format? = when {
        names.any { it.startsWith("word/") } -> Format.Docx
        names.any { it.startsWith("xl/") } -> Format.Xlsx
        names.any { it.startsWith("ppt/") } -> Format.Pptx
        "AndroidManifest.xml" in names && (names.any { it.endsWith(".dex") } || "resources.arsc" in names) -> Format.Apk
        else -> null
    }

    /** Phones write recordings and videos with the same first bytes. Only the tracks tell them apart. */
    private fun insideMovie(open: () -> InputStream, claimed: Format?): Signature {
        val tracks = Tracks()
        open().use { stream ->
            try {
                tracks.walk(Jumper(stream, PATIENCE), Long.MAX_VALUE)
            } catch (_: IOException) {
                // Cut off. What was found until here counts.
            }
        }
        val isSound = if (tracks.hasPicture || tracks.hasSound) !tracks.hasPicture else claimed == Format.M4a
        return Signature(if (isSound) Format.M4a else Format.Mp4, tracks.made)
    }

    /** Jumps over what nobody needs. A file on the phone can really jump. Others have to be read, so there is an end to the patience. */
    private class Jumper(private val stream: InputStream, private var patience: Long) {
        private val canJump = (stream as? FileInputStream)?.let { file -> runCatching { file.channel.position() }.isSuccess } == true
        var at = 0L
            private set

        fun jump(count: Long) {
            var left = count
            while (left > 0) {
                if (!canJump && patience <= 0) throw IOException("too far away")
                val done = stream.skip(if (canJump) left else minOf(left, 64 * 1024L))
                if (done <= 0) {
                    if (stream.read() < 0) throw IOException("the end")
                    left -= 1
                    at += 1
                    patience -= 1
                } else {
                    left -= done
                    at += done
                    patience -= done
                }
            }
        }

        fun read(count: Int): ByteArray = stream.upTo(count).also {
            at += it.size
            patience -= it.size
            if (it.size < count) throw IOException("the end")
        }
    }

    private class Tracks {
        var hasPicture = false
            private set
        var hasSound = false
            private set
        var made: Long? = null
            private set

        /** The file is made of boxes in boxes. Each says how long it is and what is in it. */
        fun walk(file: Jumper, end: Long) {
            while (file.at + 8 <= end) {
                val start = file.at
                val head = ByteBuffer.wrap(file.read(8))
                val short = head.int.toLong() and 0xFFFFFFFFL
                val type = String(head.array(), 4, 4, Charsets.ISO_8859_1)
                val size = if (short == 1L) ByteBuffer.wrap(file.read(8)).long else short
                val until = if (size == 0L) end else start + size
                if (until <= file.at - 1) return
                when (type) {
                    "moov", "trak", "mdia" -> walk(file, until)
                    "mvhd" -> {
                        val begin = ByteBuffer.wrap(file.read(12))
                        val seconds = if (begin.get(0).toInt() == 1) begin.getLong(4) else begin.getInt(4).toLong() and 0xFFFFFFFFL
                        // Counted from 1904.
                        made = ((seconds - 2_082_844_800) * 1_000).takeIf { it > 0 }
                    }
                    "hdlr" -> when (String(file.read(12), 8, 4, Charsets.ISO_8859_1)) {
                        "vide" -> hasPicture = true
                        "soun" -> hasSound = true
                    }
                }
                if (type == "moov" || size == 0L) return
                file.jump(until - file.at)
            }
        }
    }

    private fun textOf(head: ByteArray, claimed: Format?): Format? {
        val text = plainText(head) ?: return null
        val begin = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').take(1_000).lowercase()
        return when {
            text.isBlank() -> null
            begin.startsWith("<!doctype html") || begin.startsWith("<html") || begin.startsWith("<?xml") && "<html" in begin -> Format.Html
            begin.startsWith("<svg") || begin.startsWith("<?xml") && "<svg" in begin -> Format.Svg
            Regex("^\\{\\s*(\"|\\})|^\\[\\s*([\\[{\"\\]\\d-]|true|false|null)").containsMatchIn(begin) -> Format.Json
            claimed == Format.Csv || isTable(text) -> Format.Csv
            else -> Format.Text
        }
    }

    private fun isTable(text: String): Boolean {
        // The last line may be cut off.
        val lines = text.lines().dropLast(1).filter { it.isNotBlank() }.take(20)
        return lines.size >= 2 && listOf(',', ';', '\t').any { mark -> lines.map { line -> line.count { it == mark } }.distinct().singleOrNull()?.let { it >= 2 } == true }
    }

    /** The head as text. Null if it is none. */
    internal fun plainText(head: ByteArray): String? {
        if (head.isEmpty()) return null
        if (head.starts(0xFF, 0xFE)) return String(head, 2, head.size - 2, Charsets.UTF_16LE)
        if (head.starts(0xFE, 0xFF)) return String(head, 2, head.size - 2, Charsets.UTF_16BE)
        if (head.any { it in 0..8 || it in 14..26 || it in 28..31 || it.toInt() == 127 }) return null
        val out = CharBuffer.allocate(head.size)
        // The head may end in the middle of a letter, which is no mistake.
        if (!Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(head), out, false).isError) return out.apply { flip() }.toString()
        // An older way of writing, where every byte is a letter.
        return if (head.count { it < 0 } * 4 < head.size) String(head, Charsets.ISO_8859_1) else null
    }

    private fun ByteArray.starts(vararg start: Any) = size >= start.size && start.indices.all { i -> this[i] == start[i].let { if (it is Char) it.code else it as Int }.toByte() }

    private fun ByteArray.says(text: String, at: Int = 0) = size >= at + text.length && text.indices.all { this[at + it] == text[it].code.toByte() }
}

/** The beginning of it, or all if it is shorter. */
internal fun InputStream.upTo(most: Int): ByteArray {
    val result = ByteArrayOutputStream(minOf(most, 64 * 1024))
    val buffer = ByteArray(minOf(most, 64 * 1024))
    while (result.size() < most) {
        val count = read(buffer, 0, minOf(buffer.size, most - result.size()))
        if (count < 0) break
        result.write(buffer, 0, count)
    }
    return result.toByteArray()
}
