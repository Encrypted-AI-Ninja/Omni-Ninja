package com.example.debug

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Log
import androidx.annotation.RequiresApi
import com.example.data.Pathways
import com.example.data.Scrubber
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Chops what the phone knows about the app into five text files without secrets, and a zip that holds all of them. They land in
 * the phone's Documents folder and in the folders that the user has picked. Nothing is sent.
 */
class DebugDrop(private val context: Context, private val readLog: () -> List<String> = Logcat::read) {

    /**
     * @property place where the user finds the files, or null if the phone did not take them
     * @property missed who did not get them, because the picked folder does not answer
     */
    class Drop(val files: List<File>, val zip: File, val time: Long, val place: String?, val missed: List<Handoff> = emptyList())

    /** From here the files are shared. The next drop takes their place. */
    private val own = File(context.cacheDir, SHARED)

    private val place = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> "${Environment.DIRECTORY_DOCUMENTS}/$FOLDER"
        else -> "Android/data/${context.packageName}/files/${Environment.DIRECTORY_DOCUMENTS}/$FOLDER"
    }

    suspend fun chop(): Drop = withContext(Dispatchers.IO) {
        oneAtATime.withLock {
            val scrubber = Scrubber()
            own.mkdirs()
            val files = DebugReports(context, readLog).write().map { report ->
                // Half a secret would no longer look like one. So they are hidden before anything is cut.
                val text = scrubber.hide(report.text).lines().joinToString("\n", transform = Logcat::shorten)
                File(own, report.name).apply { writeText(text) }
            }
            val zip = File(own, ZIP).also { pack(files, it) }
            Drop(files, zip, zip.lastModified(), if (save(files + zip)) place else null, if (Pathways(context).handoff.isOn) DropFolders(context).fill(files + zip) else emptyList())
        }
    }

    /** The last one, as long as Android has not cleaned it away. */
    fun latest(): Drop? {
        val files = own.listFiles()?.filter { it.extension == "txt" }?.sorted().orEmpty()
        val zip = File(own, ZIP)
        return if (files.size == PIECES && zip.exists()) Drop(files, zip, zip.lastModified(), place) else null
    }

    /** Takes the files off the phone. Copies in the folders of other apps stay, because they are out of this app's hands. */
    suspend fun erase() {
        withContext(Dispatchers.IO) {
            oneAtATime.withLock {
                own.deleteRecursively()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) eraseDocuments() else ownDocuments()?.deleteRecursively()
            }
        }
    }

    /** Without compression, so that every tool can look into it. Such a zip has to know size and checksum beforehand. */
    private fun pack(files: List<File>, zip: File) = ZipOutputStream(zip.outputStream().buffered()).use { out ->
        for (file in files) {
            val bytes = file.readBytes()
            out.putNextEntry(
                ZipEntry(file.name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                },
            )
            out.write(bytes)
        }
    }

    private fun save(files: List<File>): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            for (file in files) saveInDocuments(file)
        } else {
            val folder = ownDocuments() ?: throw IOException("no storage")
            for (file in files) file.copyTo(File(folder, file.name), overwrite = true)
        }
        true
    } catch (e: IOException) {
        Log.w(TAG, "The files could not be saved", e)
        false
    }

    private fun ownDocuments(): File? = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)?.let { File(it, FOLDER) }

    /** Android only gives an app its own files here, so a file that somebody else put into the folder stays. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun eraseDocuments() {
        try {
            context.contentResolver.delete(DOCUMENTS, "${MediaColumns.RELATIVE_PATH}=?", arrayOf("$place/"))
        } catch (e: RuntimeException) {
            // There is more to erase than this. It must not stop here.
            Log.w(TAG, "The files in Documents could not be erased", e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveInDocuments(file: File) {
        val phone = context.contentResolver
        val old = phone.query(
            DOCUMENTS,
            arrayOf(MediaColumns._ID),
            "${MediaColumns.RELATIVE_PATH}=? AND ${MediaColumns.DISPLAY_NAME}=?",
            arrayOf("$place/", file.name),
            null,
        )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(DOCUMENTS, it.getLong(0)) else null }
        if (old != null) {
            try {
                return write(file, old)
            } catch (_: IOException) {
                // The user has thrown the file away, and the phone's list still names it.
                phone.delete(old, null, null)
            }
        }
        val new = phone.insert(
            DOCUMENTS,
            ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, file.name)
                put(MediaColumns.MIME_TYPE, typeOf(file))
                put(MediaColumns.RELATIVE_PATH, "$place/")
                put(MediaColumns.IS_PENDING, 1)
            },
        ) ?: throw IOException("Android does not take ${file.name}")
        write(file, new)
        phone.update(new, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
    }

    private fun write(file: File, target: Uri) {
        val out = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no way into ${file.name}")
        out.use { file.inputStream().use { from -> from.copyTo(it) } }
    }

    companion object {
        /** The part of the cache that other apps may read, one file at a time. Also stands in debug_drop_paths.xml. */
        private const val SHARED = "debug_drop"
        private const val FOLDER = "OmniNinja_Debug_Drop"
        private const val ZIP = "$FOLDER.zip"
        private const val PIECES = 5
        private const val TAG = "RoninDebugChopper"

        private val DOCUMENTS: Uri
            @RequiresApi(Build.VERSION_CODES.Q)
            get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        /** The app and the worker could both be at it. */
        /** Taken and given back in the background, so that nobody waits for a main thread that is busy or gone. */
        private val oneAtATime = Mutex()

        fun typeOf(file: File) = if (file.extension == "zip") "application/zip" else "text/plain"
    }
}
