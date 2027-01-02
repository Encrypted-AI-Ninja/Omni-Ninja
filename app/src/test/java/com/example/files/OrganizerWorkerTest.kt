package com.example.files

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Environment
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.Vault
import com.example.onPhone
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [AllFiles::class])
class OrganizerWorkerTest {

  @get:Rule val allFiles = AllFilesSwitch(isAllowed = true)
  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val desk = Desk(context)
  private val downloads = File(Environment.getExternalStorageDirectory(), "Download")
  private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java))

  @Before
  fun setUp() {
    Desk.use(desk)
    downloads.mkdirs()
    shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
  }

  @After
  fun cleanUp() = Desk.use(null)

  /** What Android does with the intent that the app sends. */
  private fun begin(files: List<String> = emptyList(), work: suspend (Desk) -> Unit): ServiceController<ForensicOrganizerWorker> {
    assertTrue(ForensicOrganizerWorker.start(context, files, work))
    return Robolectric.buildService(ForensicOrganizerWorker::class.java, shadowOf(context).nextStartedService).create().startCommand(0, 1)
  }

  private fun waitUntil(what: String, isTrue: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000
    while (!isTrue()) {
      assertTrue(what, System.currentTimeMillis() < end)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
      Thread.sleep(2)
    }
  }

  private fun title(notification: Notification) = notification.extras.getString(Notification.EXTRA_TITLE)

  private fun file(name: String) = File(downloads, name).apply { writeText("about a dinosaur") }.path

  @Test
  fun `the work goes on in the foreground without any screen, tells how far it is, and ends by itself`() {
    val gate = CompletableDeferred<Unit>()
    val files = List(3) { file("$it.txt") }

    val service = begin(files) { it.read(files); gate.await(); it.sort(isMove = false) }

    val shadow = shadowOf(service.get())
    assertNotNull(shadow.lastForegroundNotification)
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, service.get().foregroundServiceType)
    assertEquals("STOP", shadow.lastForegroundNotification.actions.single().title)
    assertTrue("the phone stays awake", ShadowPowerManager.getLatestWakeLock().isHeld)
    waitUntil("no plan") { desk.stage.value is Stage.Ready }
    assertFalse(shadow.isStoppedBySelf)

    gate.complete(Unit)
    waitUntil("never done") { shadow.isStoppedBySelf }

    assertEquals(3, File(Environment.getExternalStorageDirectory(), "Documents/Omni Ninja").walk().count { it.isFile })
    assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    assertTrue(shadow.isForegroundStopped)
    val end = notifications.allNotifications.single { title(it) == "Your files are sorted" }
    assertEquals("3 files copied.", end.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
  }

  @Test
  fun `the button in the notification stops it`() {
    val service = begin { it.read(emptyList()); CompletableDeferred<Unit>().await() }
    val stop = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent

    service.withIntent(stop).startCommand(0, 2)

    waitUntil("it goes on") { shadowOf(service.get()).isStoppedBySelf }
  }

  /** Android 15 takes the service away after six hours. What is done is done, and the rest can wait. */
  @Test
  fun `when Android's time is over, it stops at once, and the rest can go on later`() {
    val files = List(3) { file("$it.txt") }
    var service: ServiceController<ForensicOrganizerWorker>? = null
    service = begin(files) {
      it.read(files)
      CompletableDeferred<Unit>().await()
    }
    waitUntil("no plan") { desk.stage.value is Stage.Ready }

    service.get().onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    assertTrue(shadowOf(service.get()).isStoppedBySelf)
  }

  @Test
  fun `code red stops the work and leaves nothing behind`() {
    val secret = File(downloads, "key.txt").apply { writeText("pst_abcdefgh12345") }.path
    val inVault = File(context.filesDir, "vault_files")
    val service = begin(listOf(secret)) { it.read(listOf(secret)); it.sort(isMove = false); CompletableDeferred<Unit>().await() }
    waitUntil("nothing was locked up") { desk.stage.value is Stage.Done }
    assertEquals("the locked file and the journal", 2, inVault.list()!!.size)

    onPhone { Vault(context).eraseAll(); ForensicOrganizerWorker.wipe(context) }

    assertEquals(0, inVault.list().orEmpty().size)
    assertEquals(Stage.Empty to null, desk.stage.value to desk.last.value)
    waitUntil("it goes on") { shadowOf(service.get()).isStoppedBySelf }
    assertEquals(0, notifications.size())
  }

  @Test
  fun `a restart by Android without any work ends at once`() {
    val service = Robolectric.buildService(ForensicOrganizerWorker::class.java, Intent()).create().startCommand(0, 1)
    assertTrue(shadowOf(service.get()).isStoppedBySelf)
  }

  @Test
  fun `a second work does not push the first one aside`() {
    val service = begin { CompletableDeferred<Unit>().await() }
    var isSecondRun = false
    ForensicOrganizerWorker.start(context) { isSecondRun = true }
    service.withIntent(shadowOf(context).nextStartedService).startCommand(0, 2)
    shadowOf(Looper.getMainLooper()).idle()
    assertFalse(isSecondRun)
    assertFalse(shadowOf(service.get()).isStoppedBySelf)
  }

  /** What another app shares belongs to the screen that got it. The service has to ask for it, or it is gone with the screen. */
  @Test
  fun `the right to read shared files goes along`() {
    for (i in 1..2) context.grantUriPermission(context.packageName, Uri.parse("content://com.example.chat/$i"), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ForensicOrganizerWorker.start(context, listOf("content://com.example.chat/1", "/storage/emulated/0/Download/a.pdf", "content://com.example.chat/2")) {}
    val intent = shadowOf(context).nextStartedService
    assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals(listOf("content://com.example.chat/1", "content://com.example.chat/2"), List(intent.clipData!!.itemCount) { intent.clipData!!.getItemAt(it).uri.toString() })
  }

  // --- What the screen is asked for ---

  private fun wish(intent: Intent) = Wish.of(intent, context.packageName)

  @Test
  fun `the screen knows what it was opened for`() {
    assertEquals(Wish.Pick, wish(OrganizerActivity.intent(context, picksNow = true)))
    assertNull(wish(OrganizerActivity.intent(context, picksNow = false)))
    assertEquals(Wish.Downloads, wish(OrganizerActivity.forDownloads(context)))
    val (one, two) = Uri.parse("content://com.example.chat/1") to Uri.parse("content://0@com.example.chat/2")
    assertEquals(Wish.Take(listOf(one)), wish(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, one)))
    assertEquals(Wish.Take(listOf(one, two)), wish(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(one, two))))
    assertEquals(Wish.Take(emptyList()), wish(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "only words")))
  }

  /** Otherwise any app could have our own files copied into a folder that it can read. */
  @Test
  fun `another app can't hand us our own files`() {
    for (uri in listOf("file:///data/data/${context.packageName}/shared_prefs/vault.xml", "content://${context.packageName}.debugdrop/catches/a", "content://0@${context.packageName}.debugdrop/catches/a")) {
      assertEquals(uri, Wish.Take(emptyList()), wish(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))))
    }
  }

  @Test
  fun `it stands in the share menu for one file and for many`() {
    for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) for (type in listOf("image/png", "video/mp4", "application/pdf", "*/*")) {
      val found = context.packageManager.queryIntentActivities(Intent(action).setType(type), 0).filter { it.activityInfo.name == OrganizerActivity::class.java.name }
      assertEquals("$action $type", 1, found.size)
    }
  }
}
