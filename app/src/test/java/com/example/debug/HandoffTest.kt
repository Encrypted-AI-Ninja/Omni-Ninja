package com.example.debug

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Pathways
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HandoffTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private lateinit var drop: DebugDrop.Drop

  @Before
  fun chop() {
    forgetSharedFolders()
    PhoneFiles.add(context)
    drop = runBlocking { DebugDrop(context) { emptyList() }.chop() }
  }

  // --- Sharing ---

  @Test
  fun `Claude gets the five pieces and a question`() {
    install(Handoff.Claude)
    assertTrue(Handoff.Claude.isInstalled(context))

    val intent = Handoff.Claude.share(context, drop)

    assertEquals("com.anthropic.claude", intent.`package`)
    assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
    assertEquals(drop.files.map { it.name }, intent.files().map { it.lastPathSegment })
    assertTrue("what went wrong" in intent.getStringExtra(Intent.EXTRA_TEXT)!!)
    // Android only lets Claude read what stands in here.
    assertEquals(intent.files(), List(5) { intent.clipData!!.getItemAt(it).uri })
    assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals(drop.files[0].readText(), context.contentResolver.openInputStream(intent.files()[0])!!.reader().readText())
  }

  @Test
  fun `a drive gets the zip as well`() {
    install(Handoff.ProtonDrive)
    val intent = Handoff.ProtonDrive.share(context, drop)

    assertEquals("me.proton.android.drive", intent.`package`)
    assertEquals(6, intent.files().size)
    assertEquals("OmniNinja_Debug_Drop.zip", intent.files().last().lastPathSegment)
    assertNull(intent.getStringExtra(Intent.EXTRA_TEXT))
  }

  @Test
  fun `where the app is missing, Android shows the others`() {
    assertFalse(Handoff.GoogleDrive.isInstalled(context))

    val chooser = Handoff.GoogleDrive.share(context, drop)

    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    val inside = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
    assertNull(inside.`package`)
    assertEquals(6, inside.files().size)
    assertTrue(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  @Test
  fun `a question goes over without files`() {
    install(Handoff.Claude)
    val intent = Handoff.Claude.ask(context, "What is next?")

    assertEquals("com.anthropic.claude", intent.`package`)
    assertEquals(Intent.ACTION_SEND, intent.action)
    assertEquals("What is next?", intent.getStringExtra(Intent.EXTRA_TEXT))
  }

  @Test
  fun `other apps can read the drop and nothing else of this app`() {
    val all = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS).providers!!
    val provider = all.single { it.authority == "${context.packageName}.debugdrop" }

    assertFalse(provider.exported)
    assertTrue(provider.grantUriPermissions)
    assertThrows(IllegalArgumentException::class.java) {
      FileProvider.getUriForFile(context, provider.authority, File(context.cacheDir, "something else"))
    }
  }

  // --- Folders ---

  @Test
  fun `a picked folder gets each drop, in the inbox with the right name`() {
    val folder = PickedFolder.add(context, "Synced")
    DropFolders(context).pick(Handoff.ProtonDrive, folder.uri)

    assertEquals(emptyList<Handoff>(), DropFolders(context).fill(drop.files + drop.zip))

    val inbox = File(folder.root, "08_OmniNinja_Proton_Bridge")
    assertEquals(listOf("08_OmniNinja_Proton_Bridge"), folder.root.list()!!.toList())
    assertEquals((drop.files + drop.zip).map { it.name }, inbox.list()!!.sorted())
    assertEquals(drop.files[0].readText(), File(inbox, drop.files[0].name).readText())
    assertTrue(context.contentResolver.persistedUriPermissions.single().run { uri == folder.uri && isWritePermission })
  }

  @Test
  fun `the inbox itself can be picked, and a second drop replaces the first`() {
    val folder = PickedFolder.add(context, "OmniNinja_Debug_Inbox")
    DropFolders(context).pick(Handoff.GoogleDrive, folder.uri)

    repeat(2) { assertEquals(emptyList<Handoff>(), DropFolders(context).fill(drop.files + drop.zip)) }

    assertEquals(6, folder.root.list()!!.size)
    assertTrue(folder.root.listFiles()!!.all { it.isFile })
  }

  @Test
  fun `a folder that is gone is reported, and the others still get theirs`() {
    val folder = PickedFolder.add(context, "Synced")
    DropFolders(context).pick(Handoff.ProtonDrive, Uri.parse("content://com.example.nobody/tree/gone"))
    DropFolders(context).pick(Handoff.GoogleDrive, folder.uri)

    assertEquals(listOf(Handoff.ProtonDrive), DropFolders(context).fill(drop.files))
    assertEquals(5, File(folder.root, "OmniNinja_Debug_Inbox").list()!!.size)
  }

  @Test
  fun `a forgotten folder gets nothing more`() {
    val folder = PickedFolder.add(context, "Synced")
    DropFolders(context).pick(Handoff.ProtonDrive, folder.uri)
    DropFolders(context).forget(Handoff.ProtonDrive)

    assertEquals(emptyList<Handoff>(), DropFolders(context).fill(drop.files))
    assertFalse(DropFolders(context).isPicked(Handoff.ProtonDrive))
    assertEquals(0, folder.root.list()!!.size)
    assertEquals(0, context.contentResolver.persistedUriPermissions.size)
  }

  @Test
  fun `each new drop goes into the picked folders by itself`() = runBlocking {
    val folder = PickedFolder.add(context, "Synced")
    DropFolders(context).pick(Handoff.ProtonDrive, folder.uri)

    val drop = DebugDrop(context) { emptyList() }.chop()

    assertEquals(emptyList<Handoff>(), drop.missed)
    assertEquals(6, File(folder.root, "08_OmniNinja_Proton_Bridge").list()!!.size)
  }

  @Test
  fun `while pathway B is off, the folders get nothing`() = runBlocking {
    val folder = PickedFolder.add(context, "Synced")
    DropFolders(context).pick(Handoff.ProtonDrive, folder.uri)
    Pathways(context).handoff.isOn = false

    DebugDrop(context) { emptyList() }.chop()

    assertEquals(0, folder.root.list()!!.size)
  }

  private fun Intent.files(): List<Uri> = IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java)!!

  private fun install(handoff: Handoff) {
    val app = ComponentName(handoff.app, "Main")
    shadowOf(context.packageManager).run {
      addActivityIfNotPresent(app)
      addIntentFilterForActivity(app, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
      for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
        addIntentFilterForActivity(
          app,
          IntentFilter(action).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataType("*/*")
          },
        )
      }
    }
  }
}
