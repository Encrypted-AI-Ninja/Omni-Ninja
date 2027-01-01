package com.example.debug

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import android.provider.MediaStore.MediaColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.util.ReflectionHelpers

/** The library remembers the app's folder for good. In tests, each test has another one. */
fun forgetSharedFolders() = ReflectionHelpers.getStaticField<MutableMap<*, *>>(FileProvider::class.java, "sCache").clear()

/** The phone's list of files, which gives an app its own ones and no others. */
class PhoneFiles : ContentProvider() {
  class Entry(val values: ContentValues, val file: File)

  val entries = mutableMapOf<Long, Entry>()

  fun find(name: String) = entries.values.filter { it.values.getAsString(MediaColumns.DISPLAY_NAME) == name }

  override fun onCreate() = true

  override fun insert(uri: Uri, values: ContentValues?): Uri {
    val id = (entries.keys.maxOrNull() ?: 0) + 1
    entries[id] = Entry(ContentValues(values), File.createTempFile("media", null))
    return ContentUris.withAppendedId(uri, id)
  }

  override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?): Cursor =
    MatrixCursor(arrayOf(MediaColumns._ID)).apply { for (id in idsOf(where!!, values!!)) addRow(arrayOf(id)) }

  private fun idsOf(where: String, values: Array<String>): Set<Long> {
    val names = where.split(" AND ").map { it.removeSuffix("=?") }
    return entries.filterValues { entry -> names.map { entry.values.getAsString(it) } == values.toList() }.keys.toSet()
  }

  override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int {
    entries.getValue(ContentUris.parseId(uri)).values.putAll(values)
    return 1
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val file = entries.getValue(ContentUris.parseId(uri)).file
    if (!file.exists()) throw FileNotFoundException()
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
  }

  override fun delete(uri: Uri, where: String?, args: Array<String>?): Int =
    (if (where != null) idsOf(where, args!!) else setOf(ContentUris.parseId(uri))).count { entries.remove(it) != null }

  override fun getType(uri: Uri): String? = null

  companion object {
    fun add(context: Context) =
      PhoneFiles().also {
        it.attachInfo(context, ProviderInfo().apply { authority = "media" })
        ShadowContentResolver.registerProviderInternal("media", it)
      }
  }
}

/** Asks a folder in the way of Android 8 and newer. Robolectric only knows the old one, which folders refuse. */
internal class Door(private val folder: DocumentsProvider) : ContentProvider() {
  override fun onCreate() = true

  override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?): Cursor =
    folder.query(uri, columns, Bundle.EMPTY, null)!!

  override fun call(method: String, arg: String?, extras: Bundle?) = folder.call(method, arg, extras)

  override fun openFile(uri: Uri, mode: String) = folder.openFile(uri, mode)

  override fun getType(uri: Uri) = folder.getType(uri)

  override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()

  override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = throw UnsupportedOperationException()

  override fun delete(uri: Uri, where: String?, args: Array<String>?) = throw UnsupportedOperationException()
}

/** A folder that the user picked with Android's folder picker. It is a real one. */
class PickedFolder(name: String) : DocumentsProvider() {
  val root: File = File.createTempFile("picked", null).run {
    delete()
    File(this, name).apply { mkdirs() }
  }
  val uri: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, root.path)

  override fun onCreate() = true

  override fun queryRoots(columns: Array<String>?) = MatrixCursor(emptyArray())

  override fun queryDocument(id: String, columns: Array<String>?) = list(listOf(File(id)))

  override fun queryChildDocuments(id: String, columns: Array<String>?, order: String?) = list(File(id).listFiles()!!.toList())

  private fun list(files: List<File>) =
    MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)).apply {
      for (file in files) addRow(arrayOf(file.path, file.name, if (file.isDirectory) Document.MIME_TYPE_DIR else "text/plain"))
    }

  override fun isChildDocument(parent: String, id: String) = id.startsWith(parent)

  override fun createDocument(parent: String, type: String, name: String): String {
    val file = File(parent, name)
    if (type == Document.MIME_TYPE_DIR) file.mkdir() else file.createNewFile()
    return file.path
  }

  override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
    ParcelFileDescriptor.open(File(id), ParcelFileDescriptor.parseMode(mode))

  companion object {
    private const val AUTHORITY = "com.example.folders"

    fun add(context: Context, name: String): PickedFolder {
      val info = ProviderInfo().apply {
        authority = AUTHORITY
        exported = true
        grantUriPermissions = true
        readPermission = "android.permission.MANAGE_DOCUMENTS"
        writePermission = "android.permission.MANAGE_DOCUMENTS"
      }
      return PickedFolder(name).also {
        it.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(
          AUTHORITY,
          Door(it).apply { attachInfo(context, ProviderInfo().apply { authority = AUTHORITY }) },
        )
      }
    }
  }
}
