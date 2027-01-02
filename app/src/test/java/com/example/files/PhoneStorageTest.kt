package com.example.files

import android.app.Application
import android.content.ContentProvider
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
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.debug.PhoneFiles
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [AllFiles::class])
class PhoneStorageTest {

  @get:Rule(order = 3) val allFiles = AllFilesSwitch(isAllowed = false)
  @get:Rule(order = 0) val keyStore = PhoneKeyStore()
  @get:Rule(order = 1) val disk = TemporaryFolder()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val storage = PhoneStorage(context)

  private fun cloud() = Cloud.add(context, disk.newFolder("cloud"))

  private fun write(address: String, text: String) = storage.write(address).use { it.write(text.toByteArray()) }

  private fun read(address: String) = storage.read(address).use { it.readBytes().decodeToString() }

  @Test
  fun `a folder of another app works like one on the phone`() {
    val cloud = cloud()

    val folder = storage.folder(cloud.tree, "2027-01-02_Dinosaur_Videos", isMade = true)!!
    val file = storage.create(folder, "clip.mp4")
    write(file, "roar")

    assertEquals("roar", File(cloud.root, "2027-01-02_Dinosaur_Videos/clip.mp4").readText())
    assertEquals("roar", read(file))
    assertEquals(4L, storage.about(file)!!.size)
    assertEquals("the same folder again", folder, storage.folder(cloud.tree, "2027-01-02_Dinosaur_Videos", isMade = true))
    assertEquals(listOf("clip.mp4"), storage.list(folder).map { it.name })
    assertEquals(listOf(true), storage.list(cloud.tree).map { it.isFolder })
    assertNull(storage.folder(cloud.tree, "other", isMade = false))
  }

  /** Some apps hand over the old file when a new one of the same name is asked for. */
  @Test
  fun `an app that hands over an old file instead of a new one can't make us overwrite it`() {
    val cloud = cloud().apply { handsOverOldFiles = true }
    File(cloud.root, "a.txt").writeText("old")

    assertThrows(IOException::class.java) { storage.create(storage.folder(cloud.tree, ".", isMade = false) ?: cloud.rootAddress, "a.txt") }

    assertEquals("old", File(cloud.root, "a.txt").readText())
  }

  @Test
  fun `a folder of another app only goes when it is empty`() {
    val cloud = cloud()
    val folder = storage.folder(cloud.tree, "full", isMade = true)!!
    val file = storage.create(folder, "a.txt")

    storage.deleteIfEmpty(folder)
    assertTrue(File(cloud.root, "full/a.txt").exists())

    assertTrue(storage.delete(file))
    storage.deleteIfEmpty(folder)
    assertFalse(File(cloud.root, "full").exists())
  }

  @Test
  fun `a whole sorting works there, too`() = runBlocking {
    val cloud = cloud()
    val file = disk.newFile("a.png").apply { writeText("picture") }
    val sorter = Sorter(storage, Journal(context), Quarantine(context, storage), context.filesDir.path)
    val run = Run(cloud.tree, isMove = true, 1, listOf(Errand(file.path, "a.png", 7, "2027-01-02_Dinosaur_Photos", "a.png")))

    val end = sorter.sort(run)

    assertEquals("picture", File(cloud.root, "2027-01-02_Dinosaur_Photos/a.png").readText())
    assertFalse(file.exists())
    sorter.undo(end.run)
    assertEquals("picture", file.readText())
    assertEquals(0, cloud.root.list()!!.size)
  }

  @Test
  fun `another app that breaks down is an ordinary problem`() {
    val cloud = cloud().apply { isBroken = true }
    assertNull(storage.about(cloud.rootAddress))
    assertThrows(IOException::class.java) { storage.list(cloud.tree) }
    assertThrows(IOException::class.java) { storage.folder(cloud.tree, "a", isMade = true) }
    assertFalse(storage.delete(cloud.rootAddress))
    assertFalse(storage.mayDelete(cloud.rootAddress))
    assertNull(storage.about("content://nobody.is.here/1"))
  }

  @Test
  fun `what another app only shares can't be deleted`() {
    assertFalse(storage.mayDelete("content://media/picker/0/com.example/media/12"))
    assertTrue(storage.mayDelete(disk.newFile("a").path))
  }

  @Test
  fun `a file from Downloads goes back there without access to all files`() {
    val phone = PhoneFiles.add(context)

    val back = storage.again("content://com.android.externalstorage.documents/document/primary%3ADownload%2Fpapers%2Fa.pdf", "a.pdf")!!
    write(back, "letter")

    val entry = phone.find("a.pdf").single()
    assertEquals("Download/papers", entry.values.getAsString(MediaColumns.RELATIVE_PATH))
    assertEquals("letter", entry.file.readText())
    assertNull("elsewhere that is not allowed", storage.again("content://com.android.externalstorage.documents/document/primary%3ADCIM%2Fa.jpg", "a.jpg"))
    assertNull(storage.again("content://media/picker/0/com.example/media/12", "a.jpg"))
  }

  @Test
  fun `with access to all files, a picked file is known by its path`() {
    val phone = android.os.Environment.getExternalStorageDirectory()
    val file = File(phone, "Download/a.pdf").apply { parentFile!!.mkdirs(); writeText("x") }
    val picked = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2Fa.pdf")
    val sneaky = Uri.parse("content://com.android.externalstorage.documents/document/primary%3A..%2F..%2Fsecret")
    AllFiles.isAllowed = false
    assertEquals(picked.toString(), PhoneStorage.addressOf(picked))
    AllFiles.isAllowed = true
    assertEquals(file.path, PhoneStorage.addressOf(picked))
    assertEquals("no way out of the phone's storage", sneaky.toString(), PhoneStorage.addressOf(sneaky))
  }

  @Test
  fun `nobody knows how much room there is in a cloud`() {
    assertNull(storage.room(cloud().tree))
    assertNotEquals(null, storage.room(File(disk.root, "not/there/yet").path))
  }

  /** An app that offers its folders, such as one that syncs them. */
  class Cloud(val root: File) : DocumentsProvider() {
    var handsOverOldFiles = false
    var isBroken = false
    val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, root.path).toString()
    val rootAddress = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), root.path).toString()

    override fun onCreate() = true

    override fun queryRoots(columns: Array<String>?) = MatrixCursor(emptyArray())

    override fun queryDocument(id: String, columns: Array<String>?) = list(listOf(File(id)).filter { it.exists() })

    override fun queryChildDocuments(id: String, columns: Array<String>?, order: String?) = list(File(id).listFiles()!!.toList())

    private fun list(files: List<File>): Cursor {
      check(!isBroken) { "broken" }
      return MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)).apply {
        for (file in files) addRow(arrayOf(file.path, file.name, if (file.isDirectory) Document.MIME_TYPE_DIR else "text/plain", if (file.isDirectory) null else file.length(), file.lastModified(), Document.FLAG_SUPPORTS_DELETE))
      }
    }

    override fun isChildDocument(parent: String, id: String) = id.startsWith(parent)

    override fun createDocument(parent: String, type: String, name: String): String {
      val file = File(parent, name)
      if (type == Document.MIME_TYPE_DIR) file.mkdir() else if (!file.createNewFile() && !handsOverOldFiles) throw IllegalStateException("taken")
      return file.path
    }

    override fun deleteDocument(id: String) {
      check(!isBroken && File(id).deleteRecursively())
    }

    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor = ParcelFileDescriptor.open(File(id), ParcelFileDescriptor.parseMode(mode))

    companion object {
      const val AUTHORITY = "com.example.cloud"

      fun add(context: Context, root: File): Cloud {
        val info = ProviderInfo().apply {
          authority = AUTHORITY
          exported = true
          grantUriPermissions = true
          readPermission = "android.permission.MANAGE_DOCUMENTS"
          writePermission = "android.permission.MANAGE_DOCUMENTS"
        }
        return Cloud(root).also {
          it.attachInfo(context, info)
          ShadowContentResolver.registerProviderInternal(AUTHORITY, Door(it).apply { attachInfo(context, ProviderInfo().apply { authority = AUTHORITY }) })
        }
      }
    }
  }

  /** Asks in the way of Android 8 and newer, which Robolectric does not know. */
  private class Door(private val cloud: DocumentsProvider) : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?): Cursor = cloud.query(uri, columns, Bundle.EMPTY, null)!!

    override fun call(method: String, arg: String?, extras: Bundle?) = cloud.call(method, arg, extras)

    override fun openFile(uri: Uri, mode: String) = cloud.openFile(uri, mode)

    override fun getType(uri: Uri) = cloud.getType(uri)

    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = throw UnsupportedOperationException()

    override fun delete(uri: Uri, where: String?, args: Array<String>?) = throw UnsupportedOperationException()
  }
}
