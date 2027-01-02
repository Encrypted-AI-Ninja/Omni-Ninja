package com.example.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import com.example.grab.TextReader
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Reads the words in pictures and documents on the phone itself. Nothing of it leaves the phone. */
class Words(private val context: Context, private val storage: Storage, private val eyes: TextReader = TextReader.of(context), private val pdf: PdfReader = PhonePdf(storage, eyes)) {
    /** Null if this kind of file holds no words that can be read here, or if it did not work. */
    suspend fun read(address: String, format: Format?): String? = withContext(Dispatchers.IO) {
        try {
            when {
                format == null -> null
                format == Format.Pdf -> pdf.read(address)
                format == Format.Svg || format.isText -> storage.read(address).use { Signatures.plainText(it.upTo(MOST)) }
                format == Format.Rtf -> storage.read(address).use { it.upTo(MOST) }.decodeToString().replace(Regex("\\\\[a-z]+-?\\d* ?|[{}]"), " ")
                format.isZip -> storage.read(address).use { inZip(it, format) }
                format.kind == FileKind.Photos -> picture(address)?.let { eyes.read(it) }
                else -> null
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: OutOfMemoryError) {
            null // A picture that is made to be too large.
        }
    }

    private fun picture(address: String): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        storage.read(address).use { BitmapFactory.decodeStream(it, null, size) }
        val longest = maxOf(size.outWidth, size.outHeight)
        if (longest <= 0) return null
        // Half the size for as long as small print stays readable.
        val step = generateSequence(1) { it * 2 }.first { longest / (it * 2) < LONGEST_SIDE }
        return storage.read(address).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) }
    }

    /** The words of a document that is a zip with pages in it. Of an ordinary zip, the names of its files. */
    private fun inZip(stream: InputStream, format: Format): String {
        val words = StringBuilder()
        val zip = ZipInputStream(stream)
        var left = BIGGEST_ZIP
        try {
            while (words.length < MOST && left > 0) {
                val entry = zip.nextEntry ?: break
                if (format == Format.Zip) words.append(entry.name.replace('/', ' ')).append('\n')
                val isPage = when (format) {
                    Format.Docx -> entry.name.startsWith("word/") && entry.name.endsWith(".xml") && PARTS.any { it in entry.name }
                    Format.Xlsx -> entry.name == "xl/sharedStrings.xml"
                    Format.Pptx -> entry.name.startsWith("ppt/slides/slide") || entry.name.startsWith("ppt/notesSlides/")
                    Format.Odt, Format.Ods, Format.Odp -> entry.name == "content.xml"
                    Format.Epub -> entry.name.endsWith("html") || entry.name.endsWith("htm")
                    else -> false
                }
                if (isPage) {
                    val page = zip.upTo(MOST * 4)
                    left -= page.size
                    words.append(withoutTags(page.decodeToString())).append('\n')
                }
                // What is skipped is unpacked, too. Nobody has to wait for a bomb.
                val buffer = ByteArray(16 * 1024)
                while (left > 0) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    left -= count
                }
            }
        } catch (_: IOException) {
            // Damaged from here on. What came before counts.
        } catch (_: IllegalArgumentException) {
            // A name in it is no text.
        }
        return words.take(MOST).toString()
    }

    private companion object {
        /** In letters. A project, a key or a seed phrase further back is not found. */
        const val MOST = 400_000
        const val BIGGEST_ZIP = 64L * 1024 * 1024

        /** In pixels. */
        const val LONGEST_SIDE = 1_400
        val PARTS = listOf("document", "header", "footer", "footnotes", "comments")

        /** Paragraphs, lines and cells become spaces, and letters in one word stay together. */
        fun withoutTags(page: String): String =
            page.replace(Regex("</(w:p|text:p|text:h|a:p|si|p|div|h\\d|td|li|title)>|<(w:br|w:tab|text:tab|text:line-break|br)[ />][^>]*>?"), "\n")
                .replace(Regex("<(style|script)[ >].*?</\\1>", RegexOption.DOT_MATCHES_ALL), " ")
                .replace(Regex("<[^>]*>"), "")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    }
}

/** Reads the words in a PDF. */
fun interface PdfReader {
    suspend fun read(address: String): String?
}

/** Android 15 and newer hand the words of a PDF over. Before that, and for scans, its pages are looked at like pictures. */
private class PhonePdf(private val storage: Storage, private val eyes: TextReader) : PdfReader {
    override suspend fun read(address: String): String? = try {
        storage.descriptor(address).use { file ->
            PdfRenderer(file).use { pdf ->
                val words = StringBuilder()
                val hasWords = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                var looks = PAGES_TO_LOOK_AT
                for (i in 0 until minOf(pdf.pageCount, if (hasWords) PAGES_WITH_WORDS else PAGES_TO_LOOK_AT)) {
                    currentCoroutineContext().ensureActive()
                    pdf.openPage(i).use { page ->
                        val own = if (hasWords) page.textContents.joinToString("\n") { it.text } else ""
                        words.append(own).append('\n')
                        // Scanners often put one line of real text on each page, such as their own name.
                        if (own.count(Char::isLetterOrDigit) < FEW && looks-- > 0) words.append(eyes.read(draw(page)).orEmpty()).append('\n')
                    }
                }
                words.toString()
            }
        }
    } catch (_: IllegalArgumentException) {
        null // It comes in a stream that can't jump.
    } catch (_: IllegalStateException) {
        null
    } catch (_: SecurityException) {
        null // It wants a password.
    }

    private fun draw(page: PdfRenderer.Page): Bitmap {
        val zoom = WIDE.toFloat() / page.width.coerceAtLeast(1)
        val picture = Bitmap.createBitmap(WIDE, (page.height * zoom).toInt().coerceIn(1, WIDE * 3), Bitmap.Config.ARGB_8888)
        // A PDF has no paper of its own, and black letters on nothing can't be read.
        picture.eraseColor(Color.WHITE)
        page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return picture
    }

    private companion object {
        const val PAGES_WITH_WORDS = 60
        /** Letters. With fewer, a page is rather a picture. */
        const val FEW = 50
        const val PAGES_TO_LOOK_AT = 4
        const val WIDE = 1_400
    }
}
