package com.example.files

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [AllFiles::class])
class RadarTest {

  @get:Rule val allFiles = AllFilesSwitch(isAllowed = true)
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val downloads by lazy { android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() } }
  private val radar by lazy { Radar(context) }
  private val jobs get() = context.getSystemService(JobScheduler::class.java).allPendingJobs
  private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

  @Before
  fun allow() {
    shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
  }

  private fun fill(count: Int) = repeat(count) { File(downloads, "$it.pdf").writeText("x") }

  private fun look() = runBlocking { RadarWatcher.look(context) }

  @Test
  fun `only files that lie around are counted`() = runBlocking {
    fill(3)
    File(downloads, "folder").mkdirs()
    for (name in listOf(".hidden", "movie.mp4.crdownload", "half.part")) File(downloads, name).writeText("x")
    assertEquals(3, radar.look()!!.size)
  }

  @Test
  fun `without the permission it is blind, and that is not the same as tidy`() = runBlocking {
    fill(3)
    AllFiles.isAllowed = false
    assertNull(radar.look())
    AllFiles.isAllowed = true
    AllFiles.isBroken = true
    assertNull("nor does it crash while a memory card is taken out", radar.look())
  }

  @Test
  fun `it says nothing until the user switches it on, and only from the limit on`() = runBlocking {
    fill(30)
    assertNull(radar.pile())
    radar.watches.isOn = true
    assertEquals(30, radar.pile())
    radar.limit.value = 31
    assertNull(radar.pile())
  }

  @Test
  fun `the watch follows the switch, and is planned only once`() {
    RadarWatcher.follow(context)
    assertEquals(0, jobs.size)

    radar.watches.isOn = true
    RadarWatcher.follow(context)
    context.onCreate()
    assertEquals(1, jobs.size)
    assertTrue(jobs.single().isPeriodic)

    radar.watches.isOn = false
    RadarWatcher.follow(context)
    assertEquals(0, jobs.size)
  }

  @Test
  fun `a pile is told once, without a sound, and again only when it has grown a lot or is a new one`() {
    radar.watches.isOn = true
    fill(30)
    look()
    assertEquals("30 files wait in Downloads", notifications.single().extras.getString(Notification.EXTRA_TITLE))
    val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel("downloads_radar")
    assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)

    val manager = context.getSystemService(NotificationManager::class.java)
    manager.cancelAll()
    fill(35)
    look()
    assertEquals("five more are no news", 0, notifications.size)
    fill(40)
    look()
    assertEquals(1, notifications.size)

    downloads.listFiles()!!.forEach { it.delete() }
    look()
    assertEquals("the news goes when it is tidy", 0, notifications.size)
    fill(26)
    look()
    assertEquals(1, notifications.size)
  }

  @Test
  fun `a tap on it opens the organizer with the downloads`() {
    radar.watches.isOn = true
    fill(30)
    look()
    val intent = shadowOf(notifications.single().contentIntent).savedIntent
    assertEquals(Wish.Downloads, Wish.of(intent, context.packageName))
    assertFalse(intent.component == null)
  }
}
