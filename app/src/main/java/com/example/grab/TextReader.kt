package com.example.grab

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Reads the words in a picture. */
fun interface TextReader {
    /** Null if it does not work on this phone. Empty if there are no words. */
    suspend fun read(picture: Bitmap): String?

    /** The same line by line, straight across the page, for bank statements and other tables. */
    suspend fun readLines(picture: Bitmap): String? = read(picture)

    companion object {
        private var own: TextReader? = null

        fun of(context: Context): TextReader = own ?: Tesseract(context.applicationContext).also { own = it }

        /** For tests. */
        internal fun use(reader: TextReader?) {
            own = reader
        }
    }
}

/** Google's old open-source reader, with its English eyes in the app itself. Works without any network, and no picture leaves the phone. */
private class Tesseract(private val context: Context) : TextReader {
    private val lock = Mutex()

    override suspend fun read(picture: Bitmap): String? = look(picture, isTable = false)?.let(::tidy)

    override suspend fun readLines(picture: Bitmap): String? = look(picture, isTable = true)

    private suspend fun look(picture: Bitmap, isTable: Boolean): String? = withContext(Dispatchers.Default) {
        lock.withLock {
            try {
                val folder = File(context.filesDir, "tess")
                val eyes = File(folder, "tessdata/$LANGUAGE.traineddata")
                if (!eyes.exists()) {
                    eyes.parentFile?.mkdirs()
                    val draft = File(folder, "draft")
                    context.assets.open("tess/$LANGUAGE.traineddata").use { input -> draft.outputStream().use { input.copyTo(it) } }
                    draft.renameTo(eyes)
                }
                val reader = TessBaseAPI()
                try {
                    if (!reader.init(folder.path, LANGUAGE, TessBaseAPI.OEM_LSTM_ONLY)) return@withLock null
                    // One block. Otherwise it may read the table column by column.
                    if (isTable) reader.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                    reader.setImage(if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false))
                    reader.utF8Text.orEmpty()
                } finally {
                    reader.recycle()
                }
            } catch (e: Throwable) { // Also a missing native library.
                Log.w("TextReader", "Can't read pictures", e)
                null
            }
        }
    }

    private companion object {
        const val LANGUAGE = "eng"
    }
}

/** Joins the lines of a paragraph, and the words that were cut at the end of a line. */
internal fun tidy(text: String): String =
    text.lines().joinToString("\n") { it.trim() }
        .split(Regex("\\n\\s*\\n+"))
        .map { part -> part.trim().replace(Regex("(?<=\\p{Ll})-\\n(?=\\p{Ll})"), "").let { if (isList(it)) it else it.replace("\n", " ") } }
        .filter { it.isNotBlank() }
        .joinToString("\n\n")

/** Short lines are an address, a table or a list. They stay as they are. */
private fun isList(part: String) = part.lines().let { lines -> lines.size > 1 && lines.dropLast(1).all { it.length < 34 } }
