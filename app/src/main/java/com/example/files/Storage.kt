package com.example.files

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.grab.Catches
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * What can be told about a file or a folder without opening it.
 *
 * @property size in bytes, or -1 if nobody knows
 * @property changed in milliseconds, or null if nobody knows
 */
class About(val address: String, val name: String, val size: Long, val changed: Long?, val isFolder: Boolean = false)

/**
 * Files, wherever they lie: in a folder of the phone, or with another app. An address is a path or what Android calls a content
 * address. All of it may throw an [IOException], because the other app decides.
 */
interface Storage {
    /** Null if it is gone, or if this app may not see it any more. */
    fun about(address: String): About?

    /** True only if it is really not there, and not just hidden from this app. */
    fun isGone(address: String): Boolean

    /** Where it lies on the phone, whatever way led to it. Null if nobody knows. */
    fun place(address: String): String?

    fun read(address: String): InputStream

    /** For readers that have to jump around in the file. */
    fun descriptor(address: String): ParcelFileDescriptor

    fun write(address: String): OutputStream

    /** Makes a new empty file and returns its address. Throws if the name is taken: an old file is never touched. */
    fun create(folder: String, name: String): String

    /** Makes an empty file where one was that is gone now. Null if that is not possible. */
    fun again(address: String, name: String): String?

    /** The folder with this name in the target. Null if there is none and none should be made. */
    fun folder(target: String, name: String, isMade: Boolean): String?

    fun list(folder: String): List<About>

    /** The address of the target itself. What the user picks with Android's folder picker is only the way to it. */
    fun home(target: String): String

    /** True if this app may take the file away. */
    fun mayDelete(address: String): Boolean

    fun delete(address: String): Boolean

    /** Gives a copy the time of its original, where that is possible: many files have no other day. */
    fun setTime(address: String, time: Long)

    /** Takes the folder away if nothing is left in it. */
    fun deleteIfEmpty(folder: String)

    /** How many bytes still fit there. Null if nobody knows. */
    fun room(target: String): Long?
}

/** The real files of this phone. */
class PhoneStorage(private val context: Context) : Storage {
    private val phone: ContentResolver = context.contentResolver

    private fun path(address: String) = if (address.startsWith("/")) File(address) else null

    override fun about(address: String): About? {
        path(address)?.let { file -> return if (file.exists()) about(file) else null }
        return try {
            look(Uri.parse(address), null).firstOrNull()
        } catch (_: IOException) {
            null
        }
    }

    override fun isGone(address: String): Boolean {
        val file = path(address) ?: return about(address) == null && context.checkCallingOrSelfUriPermission(Uri.parse(address), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        if (file.exists()) return false
        @Suppress("DEPRECATION") val isShared = file.startsWith(Environment.getExternalStorageDirectory()) || file.startsWith("/storage")
        return !isShared || maySeeAllFiles() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R && file.parentFile?.canRead() == true
    }

    override fun place(address: String): String? = try {
        path(address)?.canonicalPath ?: Uri.parse(address).takeIf { isDocument(it) && it.authority == PHONE_FOLDERS }?.let { uri ->
            val (disk, path) = DocumentsContract.getDocumentId(uri).split(':', limit = 2).takeIf { it.size == 2 } ?: return null
            @Suppress("DEPRECATION") File(if (disk == "primary") Environment.getExternalStorageDirectory() else File("/storage", disk), path).canonicalPath
        }
    } catch (_: IOException) {
        null
    }

    private fun about(file: File) = About(file.path, file.name, if (file.isDirectory) -1 else file.length(), file.lastModified().takeIf { it > 0 }, file.isDirectory)

    /** Every app has its own columns, so this takes what it gets. @param tree set if the rows are files in a folder */
    private fun look(uri: Uri, tree: Uri?): List<About> = asking {
        phone.query(uri, null, null, null, null)?.use { rows ->
            fun column(name: String) = rows.getColumnIndex(name).takeIf { it >= 0 && !rows.isNull(it) }
            buildList {
                while (rows.moveToNext()) {
                    val name = column(OpenableColumns.DISPLAY_NAME)?.let(rows::getString) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                    val changed = column(Document.COLUMN_LAST_MODIFIED)?.let(rows::getLong) ?: column("date_modified")?.let { rows.getLong(it) * 1_000 }
                    val address = if (tree == null) uri else DocumentsContract.buildDocumentUriUsingTree(tree, rows.getString(rows.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)))
                    add(About(address.toString(), name, column(OpenableColumns.SIZE)?.let(rows::getLong) ?: -1, changed?.takeIf { it > 0 }, column(Document.COLUMN_MIME_TYPE)?.let(rows::getString) == Document.MIME_TYPE_DIR))
                }
            }
        } ?: throw IOException("no answer")
    }

    override fun read(address: String): InputStream =
        path(address)?.inputStream() ?: asking { phone.openInputStream(Uri.parse(address)) ?: throw IOException("no answer") }

    override fun descriptor(address: String): ParcelFileDescriptor =
        path(address)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) } ?: asking { phone.openFileDescriptor(Uri.parse(address), "r") ?: throw IOException("no answer") }

    override fun write(address: String): OutputStream =
        path(address)?.let(::FileOutputStream) ?: asking { phone.openOutputStream(Uri.parse(address), "wt") ?: throw IOException("no answer") }

    override fun create(folder: String, name: String): String {
        path(folder)?.let { parent ->
            val file = File(parent, name)
            if (!file.createNewFile()) throw IOException("the name is taken")
            return file.path
        }
        // Android adds an ending of its own if the type does not fit the name.
        val new = asking { DocumentsContract.createDocument(phone, Uri.parse(folder), Catches.typeOf(name), name) ?: throw IOException("no new file") }.toString()
        // Android itself takes another name then. Other apps may hand over the old file.
        if ((about(new)?.size ?: 0) > 0) throw IOException("the name is taken")
        return new
    }

    override fun again(address: String, name: String): String? = try {
        val file = path(address)
        if (file != null) {
            val parent = file.parentFile
            if (parent != null && (parent.isDirectory || parent.mkdirs())) create(parent.path, freeName(name, parent.list()?.toList().orEmpty())) else null
        } else {
            inDownloads(Uri.parse(address), name)
        }
    } catch (_: IOException) {
        null
    }

    /** Without access to all files, an app may still put new files into Downloads, and that is where most of them came from. */
    private fun inDownloads(old: Uri, name: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || old.authority != PHONE_FOLDERS) return null
        val folder = DocumentsContract.getDocumentId(old).substringBeforeLast('/').removePrefix("primary:")
        if (folder != Environment.DIRECTORY_DOWNLOADS && !folder.startsWith("${Environment.DIRECTORY_DOWNLOADS}/")) return null
        val about = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, Catches.typeOf(name))
            put(MediaStore.Downloads.RELATIVE_PATH, folder)
        }
        return asking { phone.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, about) }?.toString()
    }

    override fun folder(target: String, name: String, isMade: Boolean): String? {
        path(target)?.let { parent ->
            val folder = File(parent, name)
            if (folder.isDirectory || isMade && folder.mkdirs()) return folder.path
            return if (isMade) throw IOException("no new folder") else null
        }
        val root = home(target)
        list(root).find { it.isFolder && it.name == name }?.let { return it.address }
        if (!isMade) return null
        return asking { DocumentsContract.createDocument(phone, Uri.parse(root), Document.MIME_TYPE_DIR, name) ?: throw IOException("no new folder") }.toString()
    }

    override fun home(target: String): String {
        if (target.startsWith("/")) return target
        val uri = Uri.parse(target)
        return asking { if (isDocument(uri)) target else DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)).toString() }
    }

    override fun list(folder: String): List<About> {
        path(folder)?.let { return it.listFiles()?.map(::about).orEmpty() }
        val uri = Uri.parse(home(folder))
        return look(DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri)), uri)
    }

    override fun mayDelete(address: String): Boolean {
        path(address)?.let { return it.parentFile?.canWrite() == true }
        val uri = Uri.parse(address)
        if (!isDocument(uri)) return false
        return try {
            asking {
                phone.query(uri, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { it.moveToFirst() && it.getInt(0) and Document.FLAG_SUPPORTS_DELETE != 0 } == true &&
                    context.checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
            }
        } catch (_: IOException) {
            false
        }
    }

    override fun delete(address: String): Boolean {
        path(address)?.let { return it.delete() }
        return try {
            asking { DocumentsContract.deleteDocument(phone, Uri.parse(address)) }
        } catch (_: IOException) {
            false
        }
    }

    override fun setTime(address: String, time: Long) {
        // Android has no way to tell another app the time of a file.
        path(address)?.setLastModified(time)
    }

    override fun deleteIfEmpty(folder: String) {
        val file = path(folder)
        // A folder on the phone only goes if it is empty. With other apps, all that is in it would go, too.
        if (file != null) file.delete() else if (list(folder).isEmpty()) delete(folder)
    }

    override fun room(target: String): Long? = try {
        val file = path(target) ?: folderOf(Uri.parse(target))
        generateSequence(file) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace?.takeIf { it > 0 }
    } catch (_: RuntimeException) {
        null
    }

    /** Where a picked folder lies, if it lies on this phone at all. */
    private fun folderOf(tree: Uri): File? {
        if (tree.authority != PHONE_FOLDERS) return null
        val disk = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
        @Suppress("DEPRECATION")
        return if (disk == "primary") Environment.getExternalStorageDirectory() else File("/storage/$disk")
    }

    /** Other apps have their own ways to say no. */
    private inline fun <T> asking(question: () -> T): T = try {
        question()
    } catch (e: RuntimeException) {
        throw IOException("the other app refuses", e)
    }

    companion object {
        /** Android's own app behind the folders of the phone and of memory cards. */
        private const val PHONE_FOLDERS = "com.android.externalstorage.documents"

        /**
         * True if it has the form of an address of a document. Android's own question for it also looks for the other app, which newer
         * versions may hide from this one.
         */
        private fun isDocument(uri: Uri) = uri.scheme == ContentResolver.SCHEME_CONTENT && uri.pathSegments.let { it.size == 2 && it[0] == "document" || it.size == 4 && it[0] == "tree" && it[2] == "document" }

        /**
         * The path of a file that came out of Android's picker, if this app may see all files. Then the folder tells more about the
         * file, and it can be put back to where it was.
         */
        fun addressOf(uri: Uri): String {
            val isPhone = maySeeAllFiles() && isDocument(uri)
            val id = if (isPhone) DocumentsContract.getDocumentId(uri) else return uri.toString()
            @Suppress("DEPRECATION") val phone = Environment.getExternalStorageDirectory()
            val file = when {
                uri.authority == PHONE_FOLDERS && id.startsWith("primary:") -> File(phone, id.removePrefix("primary:"))
                uri.authority == "com.android.providers.downloads.documents" && id.startsWith("raw:") -> File(id.removePrefix("raw:"))
                else -> return uri.toString()
            }
            return if (file.isFile && file.canonicalPath.startsWith(phone.canonicalPath)) file.path else uri.toString()
        }
    }
}

/** True if the user has switched on access to all files. Android has that switch since version 11. */
internal fun maySeeAllFiles(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && try {
    Environment.isExternalStorageManager()
} catch (_: RuntimeException) {
    false // Android's own code breaks down while there is no storage.
}

/** The name, with a number if it is taken: "letter.pdf", "letter (2).pdf". Capitals make no difference, because on most phones they don't. */
internal fun freeName(name: String, taken: Collection<String>): String {
    val known = taken.mapTo(HashSet()) { it.lowercase() }
    if (name.lowercase() !in known) return name
    val ending = extensionOf(name).let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(2) { it + 1 }.map { "${name.removeSuffix(ending)} ($it)$ending" }.first { it.lowercase() !in known }
}

/** A name that every phone and every drive takes. */
internal fun tidyName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimStart('.').let { clean ->
        val ending = extensionOf(clean).let { if (it.isEmpty()) "" else ".$it" }
        clean.removeSuffix(ending).take(120).trim() + ending
    }.ifBlank { "file" }
