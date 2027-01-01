package com.example.grab

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** A picture or a file that was just taken and waits above the keys. */
class Catch(val file: File, val uri: Uri, val type: String) {
    val name: String get() = file.name
    val isPicture get() = type.startsWith("image/")

    /** Small, for the preview. */
    fun preview(side: Int): Bitmap? {
        if (!isPicture) return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        if (size.outWidth <= 0) return null
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = (minOf(size.outWidth, size.outHeight) / side).coerceAtLeast(1) })
    }
}

/**
 * What was just grabbed. It lies in the app's own cache, where other apps only see what the user hands over, and it is thrown away when
 * the user is done with it, or after a day.
 */
class Catches(private val context: Context) {
    val all: StateFlow<List<Catch>> = files.asStateFlow()

    /** Words that were read from a picture. */
    val words: StateFlow<String?> = text.asStateFlow()

    private val folder = File(context.cacheDir, FOLDER)

    /** An empty place for a new file, in a folder of its own so that it can keep its name. */
    fun place(name: String): File = File(folder, UUID.randomUUID().toString()).run {
        mkdirs()
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().takeLast(100)
        // Two dots alone would be the folder above.
        File(this, if (clean.all { it == '.' }) "file" else clean)
    }

    fun uriOf(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.debugdrop", file)

    fun add(file: File, type: String) = files.update { it + Catch(file, uriOf(file), type) }

    fun add(new: String) {
        text.value = new.trim().ifEmpty { null }
    }

    suspend fun add(picture: Bitmap, name: String) = withContext(Dispatchers.IO) {
        val file = place(name)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        add(file, "image/png")
    }

    /** Copies a file that the user has picked. Returns why it did not work, or null. */
    suspend fun add(source: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        try {
            val (name, size) = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) to (if (it.isNull(1)) -1 else it.getLong(1)) else null
            } ?: (null to -1L)
            if (size > BIGGEST) return@withContext TOO_BIG
            val type = resolver.getType(source) ?: typeOf(name.orEmpty())
            val file = place(name ?: "file.${MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "bin"}")
            resolver.openInputStream(source)?.use { input -> file.outputStream().use { input.copyTo(it) } } ?: return@withContext UNREADABLE
            add(file, type)
            null
        } catch (_: IOException) {
            UNREADABLE
        } catch (_: SecurityException) {
            UNREADABLE
        }
    }

    fun drop(one: Catch) {
        files.update { it - one }
        one.file.parentFile?.deleteRecursively()
    }

    /** Done with them, but another app may still be reading. They go with the next cleaning. */
    fun release() {
        files.value = emptyList()
    }

    fun dropWords() {
        text.value = null
    }

    fun dropAll() {
        files.value = emptyList()
        text.value = null
        folder.deleteRecursively()
    }

    /** Throws away what is older than a day. */
    suspend fun clean(now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val kept = files.value.mapNotNull { it.file.parentFile }.toSet()
        folder.listFiles()?.filter { it !in kept && now - it.lastModified() > DAY }?.forEach { it.deleteRecursively() }
        Unit
    }

    companion object {
        /** In the cache. Also stands in res/xml/debug_drop_paths.xml. */
        const val FOLDER = "catches"

        /** In bytes. More would fill up the phone for a moment. */
        const val BIGGEST = 200L * 1024 * 1024
        const val TOO_BIG = "That file is too large to paste. Share it from its own app, or sort it with BATCH."
        private const val UNREADABLE = "I could not open that file."
        private const val DAY = 86_400_000L

        private val files = MutableStateFlow(emptyList<Catch>())
        private val text = MutableStateFlow<String?>(null)

        fun typeOf(name: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

        /** Lets the user send files to another app. With [app], that app is asked first. */
        fun share(context: Context, catches: List<Catch>, app: String? = null): Boolean {
            if (catches.isEmpty()) return false
            val uris = ArrayList(catches.map { it.uri })
            val type = catches.map { it.type }.distinct().singleOrNull() ?: if (catches.all { it.isPicture }) "image/*" else "*/*"
            val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.size == 1) send.putExtra(Intent.EXTRA_STREAM, uris.single()) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            send.clipData = android.content.ClipData.newUri(context.contentResolver, "files", uris.first()).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
            fun open(intent: Intent) = try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
            return app != null && open(Intent(send).setPackage(app)) || open(Intent.createChooser(send, null))
        }
    }
}
