package com.example.claims

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.grab.TextReader
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Turns the pages of a PDF into pictures. */
fun interface PageCamera {
    /** Hands over one page after another with its number, counted from 1, and how many there are. Throws what Android throws for a file it can't open. */
    suspend fun shoot(context: Context, file: Uri, each: suspend (page: Bitmap, number: Int, of: Int) -> Unit)

    companion object {
        private var own: PageCamera? = null

        fun get(): PageCamera = own ?: AndroidPageCamera

        /** For tests. */
        internal fun use(camera: PageCamera?) {
            own = camera
        }
    }
}

/** With Android's own PDF reader. */
private object AndroidPageCamera : PageCamera {
    /** In pixels. Small print is readable then, and an old phone still has room for it. */
    private const val LONGEST_SIDE = 2_700f

    override suspend fun shoot(context: Context, file: Uri, each: suspend (Bitmap, Int, Int) -> Unit) = withContext(Dispatchers.IO) {
        val door = context.contentResolver.openFileDescriptor(file, "r") ?: throw IOException("no content")
        door.use {
            PdfRenderer(it).use { pdf ->
                for (number in 0 until pdf.pageCount) {
                    val picture = pdf.openPage(number).use { page ->
                        val scale = LONGEST_SIDE / maxOf(page.width, page.height, 1)
                        Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { paper ->
                            paper.eraseColor(Color.WHITE)
                            page.render(paper, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    try {
                        each(picture, number + 1, pdf.pageCount)
                    } finally {
                        picture.recycle()
                    }
                }
            }
        }
    }
}

/** What came out of opening a statement. */
sealed interface Opened {
    class AsTable(val table: Table) : Opened

    /** @property pages the words on each page, line by line */
    class AsPages(val pages: List<String>) : Opened

    class Problem(val message: String) : Opened
}

/** Opens a statement that the user has picked: a CSV file or a PDF. Everything happens on the phone. */
class StatementReader(private val context: Context) {
    fun nameOf(file: Uri): String = try {
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: RuntimeException) {
        null
    } ?: "Statement"

    /** @param onPage is told which page is being read, and of how many */
    suspend fun open(file: Uri, onPage: (Int, Int) -> Unit = { _, _ -> }): Opened {
        val bytes = readBytes(context, file, BIGGEST + 1) ?: return Opened.Problem("I could not open that file.")
        fun begins(mark: String) = bytes.size >= mark.length && mark.indices.all { bytes[it] == mark[it].code.toByte() }
        return when {
            begins("%PDF") -> readPages(file, onPage)
            begins("PK") -> Opened.Problem("I can't read that kind of spreadsheet. Ask your bank for the list as CSV or as PDF.")
            bytes.size > BIGGEST -> Opened.Problem("That file is too big for a statement. Try fewer months at once.")
            else -> withContext(Dispatchers.Default) { Letters.of(bytes)?.let { Table.of(it) } }?.let(Opened::AsTable) ?: Opened.Problem("I can't find a list in that file. Pick a CSV file or a PDF from your bank.")
        }
    }

    private suspend fun readPages(file: Uri, onPage: (Int, Int) -> Unit): Opened {
        val eyes = TextReader.of(context)
        val pages = mutableListOf<String>()
        try {
            PageCamera.get().shoot(context, file) { picture, number, of ->
                if (of > MOST_PAGES) throw Enough("That PDF has more than $MOST_PAGES pages. Pick one month at a time.")
                onPage(number, of)
                pages += eyes.readLines(picture) ?: throw Enough("This phone can't read the words on a page. Ask your bank for the list as CSV.")
            }
        } catch (e: Enough) {
            return Opened.Problem(e.words)
        } catch (_: SecurityException) {
            return Opened.Problem("That PDF has a password. Save a copy without one, then pick it again.")
        } catch (_: IOException) {
            return Opened.Problem(NOT_FROM_THERE)
        } catch (_: IllegalArgumentException) {
            return Opened.Problem(NOT_FROM_THERE) // Some apps hand a file over in a way that can't be turned back to its beginning.
        } catch (_: OutOfMemoryError) {
            return Opened.Problem("This phone has no room for a page of that size. Close some apps and try again.")
        }
        return Opened.AsPages(pages)
    }

    /** There is no point in looking at the other pages. */
    private class Enough(val words: String) : IOException()

    private companion object {
        /** In bytes. */
        const val BIGGEST = 8 * 1024 * 1024
        const val MOST_PAGES = 40
        const val NOT_FROM_THERE = "I can't open that PDF. Save it in Downloads first, then pick it there."
    }
}
