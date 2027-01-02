package com.example.paper

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One sheet after another: letter size, in points. */
internal const val PAGE_WIDE = 612
internal const val PAGE_HIGH = 792
internal const val MARGIN = 54

/** Makes PDF files on the phone itself, out of words or pictures. */
object PdfMaker {
    /** Words on as many pages as they need, with the title and the page number on each. */
    fun write(words: String, title: String, out: java.io.OutputStream, now: Date = Date()) {
        val document = PdfDocument()
        try {
            val pen = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f }
            val layout = StaticLayout.Builder.obtain(words, 0, words.length, pen, PAGE_WIDE - 2 * MARGIN).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2.5f, 1f).build()
            val pages = pages(List(layout.lineCount) { layout.getLineBottom(it) }, PAGE_HIGH - 2 * MARGIN)
            pages.forEachIndexed { i, lines ->
                document.page(i) { canvas ->
                    margins(canvas, title, now, i + 1, pages.size)
                    val top = layout.getLineTop(lines.first)
                    canvas.clipRect(0, MARGIN, PAGE_WIDE, MARGIN + layout.getLineBottom(lines.last) - top)
                    canvas.translate(MARGIN.toFloat(), (MARGIN - top).toFloat())
                    layout.draw(canvas)
                }
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    /** One picture on each page, as large as it fits. */
    fun write(pictures: Sequence<Bitmap>, out: java.io.OutputStream): Int {
        val document = PdfDocument()
        var count = 0
        try {
            for (picture in pictures) {
                val small = picture.forPage()
                document.page(count++) { canvas ->
                    val room = RectF(24f, 24f, PAGE_WIDE - 24f, PAGE_HIGH - 24f)
                    val way = Matrix().apply { setRectToRect(RectF(0f, 0f, small.width.toFloat(), small.height.toFloat()), room, Matrix.ScaleToFit.CENTER) }
                    canvas.drawBitmap(small, way, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
            if (count > 0) document.writeTo(out)
        } finally {
            document.close()
        }
        return count
    }

    /** As large as a page needs it, and no larger: Android keeps the pictures of all pages until the whole file is written. */
    private fun Bitmap.forPage(): Bitmap {
        val shrink = minOf(1f, SIDE / maxOf(width, height))
        val small = Bitmap.createBitmap((width * shrink).toInt().coerceAtLeast(1), (height * shrink).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
        Canvas(small).apply {
            drawColor(Color.WHITE)
            drawBitmap(this@forPage, null, RectF(0f, 0f, small.width.toFloat(), small.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return small
    }

    private fun PdfDocument.page(number: Int, draw: (Canvas) -> Unit) {
        val page = startPage(PdfDocument.PageInfo.Builder(PAGE_WIDE, PAGE_HIGH, number + 1).create())
        draw(page.canvas)
        finishPage(page)
    }

    private fun margins(canvas: Canvas, title: String, now: Date, page: Int, of: Int) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = 0xFF666666.toInt(); typeface = Typeface.DEFAULT }
        canvas.drawText(title.take(70), MARGIN.toFloat(), 34f, pen)
        pen.textAlign = Paint.Align.RIGHT
        canvas.drawText(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(now), (PAGE_WIDE - MARGIN).toFloat(), 34f, pen)
        canvas.drawText("Page $page of $of", (PAGE_WIDE - MARGIN).toFloat(), PAGE_HIGH - 26f, pen)
    }

    /** Which lines stand on which page. No line is cut in two. @param bottoms where each line ends */
    internal fun pages(bottoms: List<Int>, room: Int): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var first = 0
        var top = 0
        bottoms.forEachIndexed { i, bottom ->
            if (bottom - top > room && i > first) {
                out += first until i
                first = i
                top = bottoms[i - 1]
            }
        }
        if (bottoms.isNotEmpty()) out += first..bottoms.lastIndex
        return out.map { it.first..it.last }
    }

    /** With the time in front, so that the files stand in order: 2027-01-31_1405_Aflac letter.pdf */
    fun nameOf(title: String, now: Date = Date()): String {
        val clean = title.replace(Regex("[^\\p{L}\\p{N} ._-]+"), " ").replace(Regex("\\s+"), " ").trim().take(60).trim().ifEmpty { "Document" }
        return "${SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(now)}_$clean.pdf"
    }

    /** Puts a finished file into Downloads, in a folder of our own. Returns where it is, in words, or null. */
    suspend fun keep(context: Context, file: File): String? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val about = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                }
                val place = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, about) ?: return@withContext null
                context.contentResolver.openOutputStream(place)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return@withContext null
                "Downloads, in the folder $FOLDER"
            } else {
                val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: return@withContext null
                file.copyTo(File(folder, file.name), overwrite = true)
                "the app's own folder on this phone"
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null // No room, or a phone that is stubborn about its folders.
        }
    }

    /** The longer side of a picture, in dots. */
    private const val SIDE = 1_400f
    const val FOLDER = "Omni Ninja PDFs"
}
