package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The text in a file that the user picked. Null if it can't be opened. Reads no more than [most] bytes. */
suspend fun readText(context: Context, uri: Uri, most: Int): String? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { it.readUpTo(most) }?.decodeToString()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

private fun InputStream.readUpTo(most: Int): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (result.size() < most) {
        val count = read(buffer, 0, minOf(buffer.size, most - result.size()))
        if (count < 0) break
        result.write(buffer, 0, count)
    }
    return result.toByteArray()
}

/** A document or a picture that the user picked for an AI to read. */
class PickedFile(val name: String, val type: String, private val bytes: ByteArray) {
    fun inBase64(): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    /** Null if it is no picture. */
    fun picture(): Bitmap? = if (type == PDF) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    override fun toString() = "$name ($type)"

    /** What came out of reading it. */
    sealed interface Reading {
        class Done(val file: PickedFile) : Reading

        class Problem(val message: String) : Reading
    }

    companion object {
        const val PDF = "application/pdf"
        const val PICTURES = "image/*"

        /** In bytes. The servers take no more in one piece. */
        private const val BIGGEST = 14 * 1024 * 1024

        /** In pixels. Small print is still readable, and the picture costs less. */
        private const val LONGEST_SIDE = 2_000

        suspend fun read(context: Context, uri: Uri): Reading = withContext(Dispatchers.IO) {
            val files = context.contentResolver
            try {
                val name = files.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Picked file"
                val bytes = files.openInputStream(uri)?.use { it.readUpTo(BIGGEST + 1) } ?: throw IOException("no content")
                when {
                    bytes.size > BIGGEST -> Reading.Problem("That file is too big. Up to 14 MB fit.")
                    bytes.startsWith("%PDF") -> Reading.Done(PickedFile(name, PDF, bytes))
                    else -> shrink(bytes)?.let { Reading.Done(PickedFile(name, "image/jpeg", it)) }
                        ?: Reading.Problem("I can only read PDF files and pictures.")
                }
            } catch (_: IOException) {
                Reading.Problem(UNREADABLE)
            } catch (_: SecurityException) {
                Reading.Problem(UNREADABLE)
            }
        }

        private const val UNREADABLE = "I could not open that file."

        private fun ByteArray.startsWith(text: String) = size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }

        /** Every picture that the phone can show becomes a JPEG that both AIs can read. Null if it is no picture. */
        private fun shrink(bytes: ByteArray): ByteArray? {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            val longest = maxOf(size.outWidth, size.outHeight)
            if (longest <= 0) return null
            val rough = BitmapFactory.Options().apply { inSampleSize = (longest / LONGEST_SIDE).coerceAtLeast(1) }
            val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, rough) ?: return null
            val scale = (LONGEST_SIDE.toFloat() / maxOf(picture.width, picture.height)).coerceAtMost(1f)
            val change = Matrix().apply {
                postScale(scale, scale)
                postRotate(turnOf(bytes.inputStream()))
            }
            val small = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, change, true)
            return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        }

        /** Cameras often save a picture sideways and only note how to turn it. */
        internal fun turnOf(picture: InputStream): Float = try {
            when (ExifInterface(picture).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: IOException) {
            0f
        }
    }
}
