package com.example.dictionary

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import com.example.debug.Door
import java.io.File
import java.io.FileNotFoundException
import org.robolectric.shadows.ShadowContentResolver

/** A folder that the user has picked and that another app syncs. It can be a difficult one. */
class SyncedFolder(name: String) : DocumentsProvider() {
  val root: File = File.createTempFile("synced", null).run {
    delete()
    File(this, name).apply { mkdirs() }
  }
  private val authority = "com.example.synced.$name"
  val uri: Uri = DocumentsContract.buildTreeDocumentUri(authority, root.path)
  val file = File(root, BookFormat.FILE)

  /** False for apps that only let others write into files that are there. */
  var canRename = true
  var isBroken = false

  /** What happens in the folder right after the file was read for the first time. */
  var meanwhile: (() -> Unit)? = null

  /** What was done to it, in order. */
  val done = mutableListOf<String>()

  override fun onCreate() = true

  override fun queryRoots(columns: Array<String>?) = MatrixCursor(emptyArray())

  override fun queryDocument(id: String, columns: Array<String>?) = list(listOf(File(id)))

  override fun queryChildDocuments(id: String, columns: Array<String>?, order: String?) = list(File(id).listFiles()!!.toList())

  private fun list(files: List<File>): MatrixCursor {
    if (isBroken) throw IllegalStateException("The cloud is down.")
    val flags = Document.FLAG_SUPPORTS_WRITE or if (canRename) Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_DELETE else 0
    return MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS)).apply {
      for (file in files) addRow(arrayOf(file.path, file.name, if (file.isDirectory) Document.MIME_TYPE_DIR else "application/json", flags))
    }
  }

  override fun isChildDocument(parent: String, id: String) = id.startsWith(parent)

  override fun createDocument(parent: String, type: String, name: String): String {
    done += "create $name"
    return File(parent, name).apply { createNewFile() }.path
  }

  override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
    val file = File(id)
    if (!file.exists()) throw FileNotFoundException()
    if ("w" in mode) done += "write ${file.name}"
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode)).also {
      if ("w" !in mode) meanwhile?.let { act ->
        meanwhile = null
        // The reader has the old file open and does not see the new one.
        val new = File(root, "from the computer")
        act()
        if (new.exists()) new.renameTo(this.file)
      }
    }
  }

  override fun deleteDocument(id: String) {
    done += "delete ${File(id).name}"
    if (!canRename || !File(id).delete()) throw UnsupportedOperationException()
  }

  override fun renameDocument(id: String, name: String): String {
    done += "rename to $name"
    if (!canRename) throw UnsupportedOperationException()
    return File(File(id).parentFile, name).also { File(id).renameTo(it) }.path
  }

  /** The computer puts a new version in its place at the same moment in which the phone reads the old one. */
  fun writeMeanwhile(text: String) {
    meanwhile = { File(root, "from the computer").writeText(text) }
  }

  companion object {
    fun add(context: Context, name: String): SyncedFolder = SyncedFolder(name).also {
      val info = ProviderInfo().apply {
        authority = it.authority
        exported = true
        grantUriPermissions = true
        readPermission = "android.permission.MANAGE_DOCUMENTS"
        writePermission = "android.permission.MANAGE_DOCUMENTS"
      }
      it.attachInfo(context, info)
      ShadowContentResolver.registerProviderInternal(it.authority, Door(it).apply { attachInfo(context, ProviderInfo().apply { authority = it.authority }) })
    }
  }
}
